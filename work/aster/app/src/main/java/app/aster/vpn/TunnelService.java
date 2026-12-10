package app.aster.vpn;

import android.app.*;
import android.app.Notification;
import android.content.*;
import android.net.*;
import android.os.*;
import android.system.OsConstants;
import go.Seq;
import io.nekohasekai.libbox.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class TunnelService extends VpnService implements PlatformInterface {
    public static volatile String state="Отключено", error="", activeName="",activeProfileId="";
    public static volatile boolean running=false, busy=false;
    public static volatile long connectedAt=0;
    public static long elapsedSeconds(){long start=connectedAt;return running&&start>0?Math.max(0,(SystemClock.elapsedRealtime()-start)/1000):0;}
    private static final List<String> events=new ArrayList<>();
    private static final List<Long> eventTimes=new ArrayList<>();
    private static String logging="events";private static long retention=3600000;
    private AppSettings activeSettings;
    private static volatile String activeDnsRoute = "";

    static String dnsRouteStatus() {
        return running && !busy ? activeDnsRoute : "";
    }
    private boolean directDnsHintShown;
    private PowerManager.WakeLock wakeLock;private long previousRx,previousTx,previousTrafficAt;
    public static volatile long downloadRate=0,uploadRate=0;
    public static synchronized void configureLogging(AppSettings settings){logging=settings.logLevel;retention=settings.logHours*3600000L;pruneLogs();}
    private static void pruneLogs(){long cutoff=System.currentTimeMillis()-retention;while(!eventTimes.isEmpty()&&(eventTimes.get(0)<cutoff||eventTimes.size()>500)){eventTimes.remove(0);events.remove(0);}}
    public static synchronized void clearLogs(){events.clear();eventTimes.clear();}
    // Native state and socket paths are shared by successive service instances.
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger generation=new AtomicInteger();
    private CommandServer commandServer;
    private CoreLog coreLog;
    private ParcelFileDescriptor tun;
    private Sidecar sidecar;
    private ConnectivityManager connectivity;
    private volatile NetworkMonitor networkMonitor;
    private final java.util.concurrent.ConcurrentHashMap<Integer,String[]> ownerPackages=new java.util.concurrent.ConcurrentHashMap<>();
    private Profile activeProfile;
    private boolean recoverAfterStop;
    private volatile boolean destroying;private final java.util.concurrent.atomic.AtomicBoolean stopping=new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler handler=new Handler(Looper.getMainLooper());
    public static synchronized void log(String s) {
        if(s==null||logging.equals("none")||(logging.equals("errors")&&!s.startsWith("Ошибка")&&!s.startsWith("Предупреждение")&&!s.contains("завершилось")))return;pruneLogs();
        String time=new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date());
        events.add(time+"  "+CoreLog.safe(null,s));eventTimes.add(System.currentTimeMillis());pruneLogs();
    }
    public static synchronized String logs() {pruneLogs(); return String.join("\n",events); }
    private static volatile TunnelService current;
    static boolean runningTun(){TunnelService service=current;return running&&service!=null&&service.tun!=null;}
    private static final long[] RECOVERY_DELAYS_MS = {1000, 2000, 5000, 15000, 30000};
    private volatile boolean systemStarted;
    private int recoveryAttempts;
    private LockDisconnect lockDisconnect;

    private boolean systemManaged() {
        // Android may report false between TUN interfaces, even while policy is active.
        return systemStarted || (Build.VERSION.SDK_INT >= 29 && isAlwaysOn());
    }

    static boolean managedByAndroid() {
        TunnelService service = current;
        return service != null && service.systemManaged();
    }

    private String recoveryStatus() {
        if (Build.VERSION.SDK_INT >= 29 && isLockdownEnabled()) {
            return "Трафик без VPN заблокирован. Переподключаемся…";
        }
        return "Переподключаем VPN…";
    }
    private final Runnable lockCheck=this::evaluateLock;
    private void evaluateLock(){if(lockDisconnect==null)return;if(!running||destroying||systemManaged()||!AppSettings.load(this).disconnectOnLock||!LockDisconnect.locked(this)){lockDisconnect.cancel(true);return;}if(lockDisconnect.arm()){log("Блокировка: прошло 5 минут, завершаем VPN и процессы ClickHide");requestStop(true);}}
    static void checkLockTimeout(){TunnelService service=current;if(service!=null)service.handler.post(service.lockCheck);}
    private final BroadcastReceiver screenLock=new BroadcastReceiver(){public void onReceive(Context context,Intent intent){if(Intent.ACTION_USER_PRESENT.equals(intent.getAction())){if(lockDisconnect!=null)lockDisconnect.cancel(true);}else handler.post(lockCheck);if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())&&AppSettings.load(context).batterySaver){ProviderPings.cancel();HttpProbeClient.cancelAll();}scheduleMonitor();}};
    @Override public void onCreate() {
        super.onCreate();current=this;lockDisconnect=new LockDisconnect(this,handler,lockCheck);connectivity=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        worker.execute(this::deleteStaleConfigs);
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel("vpn","VPN-подключение",NotificationManager.IMPORTANCE_LOW));
        IntentFilter lockEvents=new IntentFilter(Intent.ACTION_SCREEN_OFF);lockEvents.addAction(Intent.ACTION_SCREEN_ON);lockEvents.addAction(Intent.ACTION_USER_PRESENT);if(Build.VERSION.SDK_INT>=33)registerReceiver(screenLock,lockEvents,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenLock,lockEvents);
    }
    private void deleteStaleConfigs() {
        new File(getNoBackupFilesDir(),"runtime-mieru.json").delete();
        new File(getNoBackupFilesDir(),"runtime-xray.json").delete();
        File[] staleConfigs = getNoBackupFilesDir().listFiles(
                (directory, name) -> name.matches("runtime-(xray|mieru)-[0-9]+\\.json"));
        if (staleConfigs != null) {
            for (File staleConfig : staleConfigs) staleConfig.delete();
        }
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (SettingsReset.inProgress) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (intent == null || SERVICE_INTERFACE.equals(intent.getAction())) {
            systemStarted = true;
        }
        boolean managed = systemManaged();
        int restartMode = managed ? START_STICKY : START_NOT_STICKY;
        if (intent != null && "stop".equals(intent.getAction())) {
            SubscriptionRecovery.cancel();
            if (!managed) requestStop();
            return restartMode;
        }
        if (!StoreConsent.allowed(this)) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (Distribution.PLAY && VpnService.prepare(this) != null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if(destroying)return START_NOT_STICKY;
        if (stopping.get()) return restartMode;
        IdleShutdown.resume(this);
        boolean recovery=intent!=null&&"recover".equals(intent.getAction())&&!managed;
        boolean switching = (intent != null && ("switch".equals(intent.getAction())||recovery))
                || (managed && running && activeSettings != null && activeSettings.tunnelMode.equals("proxy"));
        if (busy || (running && !switching)) {
            if (managed && running) showNotification(activeName);
            return restartMode;
        }
        if(!recovery)SubscriptionRecovery.cancel();
        beginStart(switching,recovery?intent.getStringExtra("subscriptionId"):null,recovery?intent.getStringExtra("config"):null);
        return restartMode;
    }

    private void beginStart(boolean switching,String subscriptionId,String configKey) {
        recoveryAttempts = 0;
        busy = true;
        error = "";
        state = switching ? "Переключаем сервер…" : "Запускаем VPN…";
        int token = generation.incrementAndGet();
        if (switching) clearSessionState(false);
        signalState();
        showNotification(switching?"Переключение сервера…":"Подключение…");
        worker.execute(() -> {
            if (token != generation.get()) return;
            if (switching) closeSession();
            if (token == generation.get()) startTunnel(token,subscriptionId,configKey);
        });
    }
    private void startTunnel(int token) {
        startTunnel(token,null,null);
    }

    private void startTunnel(int token,String subscriptionId,String configKey) {
        try {
            ownerPackages.clear();directDnsHintShown=false;activeSettings=AppSettings.load(this);activeSettings.validate();configureLogging(activeSettings);
            if (!activeSettings.tunnelMode.equals("proxy")) AppRouting.validateInstalled(this, activeSettings);
            if (systemManaged() && activeSettings.tunnelMode.equals("proxy")) {
                throw new IOException("Для постоянной VPN выберите TUN ONLY или TUN + PROXY");
            }
            ProfileStore store=new ProfileStore(this);
            activeProfile=configKey==null?store.active():SubscriptionRecovery.resolve(store.loadState(),subscriptionId,configKey);
            if(activeProfile==null) throw new IOException("Сначала выберите профиль");
            activeProfile.validate();
            if(configKey==null){
                Profile starting=activeProfile;
                handler.post(()->{if(token==generation.get()&&!systemManaged())SubscriptionRecovery.starting(this,starting);});
            }
            log("Подключение: "+activeProfile.description()+" · режим "+activeSettings.tunnelMode);
            log("DNS: "+DnsPresets.name(activeSettings)+" ("+activeSettings.dnsIp+") через VPN · IPv6 "+(activeSettings.ipv6?"включён":"выключен"));
            Seq.setContext(getApplicationContext());
            SetupOptions options=new SetupOptions();
            options.setBasePath(getFilesDir().getAbsolutePath()); options.setWorkingPath(getNoBackupFilesDir().getAbsolutePath()); options.setTempPath(getCacheDir().getAbsolutePath());
            options.setLogMaxLines(100); options.setFixAndroidStack(true); options.setAppVersion(AppInfo.VERSION);
            Libbox.setup(options);
            if(activeProfile.protocol.equals("mieru")||activeProfile.protocol.equals("xray")) {
                sidecar = new Sidecar(this);
                sidecar.onExit(() -> handleFailure(token, "Сетевое ядро завершилось. Подключитесь заново."));
                sidecar.start(activeProfile, activeSettings);
            }
            if (token != generation.get()) return;
            ProfileStore.ProxyIdentity proxyIdentity=activeSettings.tunnelMode.equals("tun")?null:new ProfileStore(this).proxyIdentity();
            RussianRules.Installed ruRules=activeSettings.ruDirect?RussianRules.prepare(this):null;
            String config=RussianRules.checkedConfig(activeProfile,sidecar==null?0:sidecar.port,sidecar==null?"":sidecar.username,sidecar==null?"":sidecar.password,activeSettings,proxyIdentity,ruRules,RussianRules::warning);
            org.json.JSONObject appliedConfig = new org.json.JSONObject(config);
            log("Маршрутизация: российские наборы "+(appliedConfig.getJSONObject("route").has("rule_set")?"применены, RU DNS напрямую":"не применены")+" · локальная сеть "+(activeSettings.bypassLan?"напрямую":"через VPN"));
            if (token != generation.get()) return;
            commandServer=new CommandServer(new CoreCommands(token),this); commandServer.start();
            OverrideOptions overrides=new OverrideOptions();
            if(!activeSettings.appMode.equals("include")){
                Set<String> excluded=new LinkedHashSet<>();
                excluded.add(getPackageName());
                if(activeSettings.appMode.equals("exclude"))excluded.addAll(activeSettings.packages);
                if(!activeSettings.tunnelMode.equals("proxy")&&(Build.VERSION.SDK_INT<29||!isLockdownEnabled()))
                    excluded.addAll(AppRouting.automaticDirect(this,activeSettings));
                overrides.setExcludePackage(strings(new ArrayList<>(excluded)));
            }
            commandServer.startOrReloadService(config,overrides);
            // The initial monitor callback can run before Android establishes the TUN.
            NetworkMonitor monitor = networkMonitor;
            if (tun != null && monitor != null && token == generation.get()) monitor.refresh(null);
            if(!activeSettings.logLevel.equals("none"))try{coreLog=new CoreLog(activeProfile,activeSettings.logLevel.equals("diagnostic"),this::coreMessage);coreLog.start();}catch(Exception unavailable){log("Предупреждение: подробный журнал ядра недоступен");}
            if (token != generation.get()) return;
            if(activeSettings.keepAwake){PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);wakeLock=power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"ClickHide:tunnel");wakeLock.acquire();}
            previousRx=TrafficStats.getUidRxBytes(android.os.Process.myUid());previousTx=TrafficStats.getUidTxBytes(android.os.Process.myUid());previousTrafficAt=SystemClock.elapsedRealtime();
            Profile profile = activeProfile;
            String dnsRoute = DnsRouteStatus.describe(appliedConfig);
            boolean proxy = activeSettings.tunnelMode.equals("proxy");
            handler.post(() -> publishConnected(token, profile, dnsRoute, proxy));
        } catch(Exception e) {
            if (token != generation.get()) return;
            String message = sanitize(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
            directDnsFailure(DirectDnsDiagnostics.causes(e),false);
            handleFailure(token, message);
        }
    }

    private void publishConnected(int token, Profile profile, String dnsRoute, boolean proxy) {
        if (token != generation.get() || destroying) return;
        error = "";
        activeName = profile.name;
        activeProfileId = profile.id;
        activeDnsRoute = dnsRoute;
        connectedAt = SystemClock.elapsedRealtime();
        state = proxy ? "Прокси включён" : "Туннель включён";
        running = true;
        busy = false;
        log("VPN запущен · " + profile.label());
        showNotification(activeName + " · " + profile.label());
        signalState();
        scheduleMonitor();
        handler.post(lockCheck);
        SubscriptionUpdater.requestSchedule(this);
        if(!systemManaged())SubscriptionRecovery.connected(profile);
    }

    private void handleFailure(int token, String message) {
        handler.post(() -> recoverOrStop(token, message));
    }

    /** Runs on the lifecycle thread. Android lockdown owns the block between TUN sessions. */
    private void recoverOrStop(int token, String message) {
        if (token != generation.get() || destroying) return;
        if (elapsedSeconds() >= 60) recoveryAttempts = 0;
        error = message;
        log("Ошибка: " + message);
        if (!systemManaged()) {
            recoverAfterStop=true;
            finishSession(false, "Не удалось подключиться");
            return;
        }

        systemStarted = true;
        int recoveryToken = generation.incrementAndGet();
        busy = true;
        state = recoveryStatus();
        clearSessionState(false);
        signalState();
        worker.execute(this::closeSession);
        if (recoveryAttempts >= RECOVERY_DELAYS_MS.length
                || (activeSettings != null && activeSettings.tunnelMode.equals("proxy"))) {
            state = "Не удалось подключиться";
            busy = false;
            showNotification(message);
            signalState();
            return;
        }

        long delay = RECOVERY_DELAYS_MS[recoveryAttempts++];
        log("Переподключение VPN, попытка " + recoveryAttempts);
        showNotification(state);
        handler.postDelayed(() -> {
            if (destroying || recoveryToken != generation.get()) return;
            if (systemManaged()) worker.execute(() -> {
                if (recoveryToken == generation.get()) startTunnel(recoveryToken);
            });
            else requestStop();
        }, delay);
    }

    private void coreMessage(String message){log(message);directDnsFailure(message,true);}
    private synchronized void directDnsFailure(String message,boolean targeted){
        if(activeSettings==null||!activeSettings.secureDirectDns||directDnsHintShown)return;
        if(targeted?!DirectDnsDiagnostics.bootstrapFailure(message,activeProfile==null?"":activeProfile.host):!DirectDnsDiagnostics.failure(message))return;
        directDnsHintShown=true;log("Предупреждение: "+DirectDnsDiagnostics.HINT);
    }
    private String sanitize(String text){String safe=CoreLog.safe(activeProfile,text);return safe.length()>500?safe.substring(0,500):safe;}
    private long lastMemoryCheck;
    private boolean enforceMemoryLimit() {
        return activeSettings.memoryLimitMB > 0 && !systemManaged();
    }
    private void scheduleMonitor(){handler.removeCallbacks(watchdog);if(!running||destroying||activeSettings==null)return;PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);boolean speed=activeSettings.speedNotification&&power!=null&&power.isInteractive();if(speed||enforceMemoryLimit())handler.postDelayed(watchdog,PowerPolicy.monitorDelay(activeSettings,speed,power!=null&&power.isInteractive()));}
    private final Runnable watchdog=new Runnable(){ public void run(){
        if(!running || busy) return;
        if(enforceMemoryLimit()&&SystemClock.elapsedRealtime()-lastMemoryCheck>=PowerPolicy.monitorDelay(activeSettings,false,((PowerManager)getSystemService(POWER_SERVICE)).isInteractive())){lastMemoryCheck=SystemClock.elapsedRealtime();AppMemory.Sample memory=AppMemory.read(TunnelService.this);if(memory.kb>activeSettings.memoryLimitMB*1024L){error="Достигнут выбранный порог памяти ClickHide. Увеличьте лимит или выберите «Без ограничений».";log("Ошибка: "+error);requestStop();return;}}
        PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);if(activeSettings.speedNotification&&power!=null&&power.isInteractive()){long now=SystemClock.elapsedRealtime(),rx=TrafficStats.getUidRxBytes(android.os.Process.myUid()),tx=TrafficStats.getUidTxBytes(android.os.Process.myUid()),elapsed=Math.max(1,now-previousTrafficAt);downloadRate=Math.max(0,rx-previousRx)*1000/elapsed;uploadRate=Math.max(0,tx-previousTx)*1000/elapsed;previousRx=rx;previousTx=tx;previousTrafficAt=now;showNotification(activeName+" · ↓ "+rate(downloadRate)+"  ↑ "+rate(uploadRate));}
        scheduleMonitor();
    }};
    private void signalState(){UiSignals.emit();VpnTileService.requestUpdate(this);}
    private void requestStop(){requestStop(false);}
    private void requestStop(boolean allProcesses){
        // VPN revocation and native callbacks can arrive off the lifecycle thread.
        if (Looper.myLooper() != handler.getLooper()) {
            handler.post(() -> requestStop(allProcesses));
            return;
        }
        if (destroying || stopping.get()) return;
        SubscriptionRecovery.cancel();
        finishSession(allProcesses, "Отключено");
    }
    private void finishSession(boolean allProcesses, String finalState) {
        stopping.set(true);
        if(allProcesses)IdleShutdown.begin(this);
        int token = generation.incrementAndGet();
        busy = true;
        state = finalState.equals("Отключено") ? "Отключаем…" : finalState;
        clearSessionState(true);
        signalState();
        worker.execute(() -> {
            try {
                closeSession();
            } finally {
                handler.post(() -> {
                    if (destroying || token != generation.get()) return;
                    state = finalState;
                    if (finalState.equals("Отключено")) log("VPN остановлен");
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                });
                if (allProcesses) IdleShutdown.finish(this);
            }
        });
    }
    private void clearSessionState(boolean resetLockTimer) {
        running=false;
        activeDnsRoute = "";
        connectedAt = 0;
        activeProfileId = "";
        downloadRate = 0;
        uploadRate = 0;
        handler.removeCallbacks(watchdog);
        if (lockDisconnect != null) lockDisconnect.cancel(resetLockTimer);
    }
    private void closeSession() {
        if(wakeLock!=null){if(wakeLock.isHeld())wakeLock.release();wakeLock=null;}
        if(coreLog!=null){coreLog.close();coreLog=null;}
        if(commandServer!=null) {
            try { commandServer.closeService(); } catch(Exception ignored) {}
            commandServer.close(); commandServer=null;
        }
        if(tun!=null) { try { tun.close(); } catch(Exception ignored) {} tun=null; }
        if(sidecar!=null) { sidecar.close(); sidecar=null; }
        stopNetworkMonitor();
    }
    @Override public void onRevoke() {
        handler.post(() -> {
            if (destroying) return;
            systemStarted = false;
            requestStop();
        });
    }
    @Override public void onDestroy() {
        destroying = true;
        generation.incrementAndGet();
        handler.removeCallbacksAndMessages(null);
        if (current == this) {
            current = null;
            clearSessionState(true);
            busy = false;
            if(recoverAfterStop)SubscriptionRecovery.connectionFailed();
            if (error.isEmpty()) state = "Отключено";
            signalState();
        }
        try{unregisterReceiver(screenLock);}catch(Exception ignored){}
        worker.execute(this::closeSession);
        super.onDestroy();
    }
    private void showNotification(String text) {
        Intent open=new Intent(this,MainActivity.class);
        PendingIntent pi=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,TunnelService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(this,"vpn").setSmallIcon(R.drawable.ic_aster).setContentTitle(AppInfo.DISPLAY_NAME).setContentText(text).setContentIntent(pi).setOngoing(true);
        if (!systemManaged()) builder.addAction(new Notification.Action.Builder(null,"Отключить",stop).build());
        if(running&&connectedAt>0)builder.setWhen(System.currentTimeMillis()-(SystemClock.elapsedRealtime()-connectedAt)).setUsesChronometer(true);
        if(Build.VERSION.SDK_INT>=34) startForeground(1,builder.build(),Distribution.PLAY
                ? android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
                : android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1,builder.build());
    }
    private static String rate(long value){return value>=1048576?String.format(Locale.getDefault(),"%.1f МБ/с",value/1048576.0):String.format(Locale.getDefault(),"%.0f КБ/с",value/1024.0);}
    @Override public boolean usePlatformAutoDetectInterfaceControl(){return activeSettings!=null&&!activeSettings.tunnelMode.equals("proxy");}
    @Override public void autoDetectInterfaceControl(int fd) throws Exception { if(!protect(fd)) throw new IOException("Не удалось защитить сетевой сокет"); }
    @Override public int openTun(TunOptions options) throws Exception {
        if(prepare(this)!=null) throw new IOException("Нет разрешения на VPN");
        Builder builder=new Builder().setSession(AppInfo.DISPLAY_NAME+" · "+activeProfile.name).setMtu(options.getMTU());
        Set<String> directApps=new LinkedHashSet<>();StringIterator excludedPackages=options.getExcludePackage();if(excludedPackages!=null)while(excludedPackages.hasNext()){String excluded=excludedPackages.next();if(!excluded.equals(getPackageName()))directApps.add(excluded);}
        if(activeSettings.appMode.equals("include")){int added=0;for(String pkg:activeSettings.packages){if(pkg.equals(getPackageName())||directApps.contains(pkg))continue;try{builder.addAllowedApplication(pkg);added++;}catch(android.content.pm.PackageManager.NameNotFoundException removed){}}if(added==0)throw new IOException("Не осталось установленных приложений для выбранного VPN-списка");}
        else{builder.addDisallowedApplication(getPackageName());if(activeSettings.appMode.equals("exclude"))for(String pkg:activeSettings.packages)if(!pkg.equals(getPackageName()))try{builder.addDisallowedApplication(pkg);}catch(android.content.pm.PackageManager.NameNotFoundException removed){}}
        if(!activeSettings.appMode.equals("include")){
            int directCount=0;
            for(String pkg:directApps){
                try{builder.addDisallowedApplication(pkg);directCount++;}
                catch(android.content.pm.PackageManager.NameNotFoundException removed){}
            }
            if(directCount>0)log("Приложения напрямую · "+directCount);
        }
        if(Build.VERSION.SDK_INT>=29) builder.setMetered(false);
        RoutePrefixIterator a4=options.getInet4Address(),a6=options.getInet6Address();
        while(a4.hasNext()){RoutePrefix p=a4.next();builder.addAddress(p.address(),p.prefix());}
        if (activeSettings.ipv6) {
            while (a6.hasNext()) {
                RoutePrefix prefix = a6.next();
                builder.addAddress(prefix.address(), prefix.prefix());
            }
        }
        builder.addRoute("0.0.0.0",0);if(activeSettings.ipv6)builder.addRoute("::",0);
        StringIterator dns = options.getDNSServerAddress();
        while (dns.hasNext()) {
            String address = dns.next();
            // Adding an IPv6 DNS server implicitly enables that family in Android.
            if (activeSettings.ipv6 || !address.contains(":")) {
                builder.addDnsServer(address);
            }
        }
        tun=builder.establish();if(tun==null)throw new IOException("Android отклонил создание VPN");return tun.getFd();
    }
    @Override public void startDefaultInterfaceMonitor(InterfaceUpdateListener l) {
        stopNetworkMonitor();
        NetworkMonitor monitor = new NetworkMonitor(l);
        networkMonitor = monitor;
        try {
            connectivity.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), monitor);
        } catch (RuntimeException failure) {
            networkMonitor = null;
            throw failure;
        }
        monitor.refresh(null);
    }
    private void stopNetworkMonitor() {
        NetworkMonitor old = networkMonitor;
        networkMonitor = null;
        if (old != null) {
            try { connectivity.unregisterNetworkCallback(old); } catch (IllegalArgumentException ignored) {}
        }
    }
    private final class NetworkMonitor extends ConnectivityManager.NetworkCallback {
        private final InterfaceUpdateListener listener;
        private String lastDescription = "";
        private Network lastNetwork, boundNetwork;
        private String lastInterface="";
        private int lastIndex=-1;
        private boolean lastMetered, reported;
        private ParcelFileDescriptor boundTun;

        NetworkMonitor(InterfaceUpdateListener listener) { this.listener = listener; }
        @Override public void onAvailable(Network network) { refresh(null); }
        @Override public void onLost(Network network) { refresh(network); }
        @Override public void onLinkPropertiesChanged(Network network, LinkProperties properties) { refresh(null); }
        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) { refresh(null); }
        boolean active() { return networkMonitor == this && !destroying; }
        synchronized void refresh(Network lost) { updateNetwork(this, lost); }
    }
    private void updateNetwork(NetworkMonitor monitor, Network lost) {
        if (!monitor.active()) return;
        try {
            Network preferred = connectivity.getActiveNetwork();
            Network chosen = null;
            NetworkCapabilities capabilities = null;
            java.net.NetworkInterface networkInterface = null;
            int best=-1;
            for (Network network : connectivity.getAllNetworks()) {
                if (network.equals(lost)) continue;
                NetworkCapabilities candidate = connectivity.getNetworkCapabilities(network);
                if (candidate == null || !candidate.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        || !candidate.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                int rank=(network.equals(preferred)?4:0)
                        +(candidate.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?2:0)
                        +(network.equals(monitor.lastNetwork)?1:0);
                if(rank<=best)continue;
                LinkProperties properties = connectivity.getLinkProperties(network);
                if (properties == null || properties.getInterfaceName() == null) continue;
                java.net.NetworkInterface device = java.net.NetworkInterface.getByName(properties.getInterfaceName());
                if (device == null || device.getIndex() <= 0) continue;
                chosen = network;
                capabilities = candidate;
                networkInterface = device;
                best=rank;
            }
            if (!monitor.active()) return;
            String name=networkInterface==null?"":networkInterface.getName();
            int index=networkInterface==null?-1:networkInterface.getIndex();
            boolean metered=capabilities!=null&&!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
            if(!monitor.reported||!Objects.equals(chosen,monitor.lastNetwork)||!name.equals(monitor.lastInterface)
                    ||index!=monitor.lastIndex||metered!=monitor.lastMetered){
                monitor.listener.updateDefaultInterface(name,index,metered,false);
                monitor.reported=true;
                monitor.lastNetwork=chosen;
                monitor.lastInterface=name;
                monitor.lastIndex=index;
                monitor.lastMetered=metered;
            }
            if (!monitor.active()) return;
            ParcelFileDescriptor device=tun;
            if(device!=null&&(monitor.boundTun!=device||!Objects.equals(chosen,monitor.boundNetwork))
                    &&setUnderlyingNetworks(chosen==null?new Network[0]:new Network[]{chosen})){
                monitor.boundTun=device;
                monitor.boundNetwork=chosen;
            }
            String description=chosen==null?"":(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    ?"Wi-Fi":"мобильная/другая сеть")+" · "+name;
            if (!description.equals(monitor.lastDescription)) {
                monitor.lastDescription = description;
                if(!description.isEmpty())log("Сеть: " + description);
            }
        } catch(Exception ignored) {}
    }
    @Override public void closeDefaultInterfaceMonitor(InterfaceUpdateListener l){stopNetworkMonitor();}
    static StringIterator strings(List<String> list){
        return new StringIterator(){int i=0;public boolean hasNext(){return i<list.size();}public int len(){return list.size();}public String next(){return list.get(i++);}};
    }
    @Override public NetworkInterfaceIterator getInterfaces() throws Exception {
        List<io.nekohasekai.libbox.NetworkInterface> list=new ArrayList<>();
        for(Network n:connectivity.getAllNetworks()){
            LinkProperties p=connectivity.getLinkProperties(n);NetworkCapabilities c=connectivity.getNetworkCapabilities(n);
            if(p==null||c==null||p.getInterfaceName()==null)continue;
            java.net.NetworkInterface ni=java.net.NetworkInterface.getByName(p.getInterfaceName());if(ni==null)continue;
            io.nekohasekai.libbox.NetworkInterface item=new io.nekohasekai.libbox.NetworkInterface();
            item.setName(p.getInterfaceName());item.setIndex(ni.getIndex());item.setMTU(ni.getMTU());item.setFlags(OsConstants.IFF_UP|OsConstants.IFF_RUNNING|OsConstants.IFF_MULTICAST);
            item.setType(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?Libbox.InterfaceTypeWIFI:c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?Libbox.InterfaceTypeCellular:Libbox.InterfaceTypeOther);
            item.setMetered(!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
            List<String> addresses=new ArrayList<>(),dns=new ArrayList<>(),gateway=new ArrayList<>();
            for(LinkAddress a:p.getLinkAddresses())addresses.add(a.toString());for(java.net.InetAddress a:p.getDnsServers())dns.add(a.getHostAddress());
            for(RouteInfo r:p.getRoutes())if(r.isDefaultRoute()&&r.getGateway()!=null)gateway.add(r.getGateway().getHostAddress());
            item.setAddresses(strings(addresses));item.setDNSServer(strings(dns));item.setGateway(strings(gateway));list.add(item);
        }
        return new NetworkInterfaceIterator(){int i=0;public boolean hasNext(){return i<list.size();}public io.nekohasekai.libbox.NetworkInterface next(){return list.get(i++);}};
    }
    @Override public ConnectionOwner findConnectionOwner(int protocol,String source,int sourcePort,String dest,int destPort)throws Exception{if(Build.VERSION.SDK_INT<29)throw new IOException("Определение владельца соединения требует Android 10");int uid=connectivity.getConnectionOwnerUid(protocol,new java.net.InetSocketAddress(java.net.InetAddress.getByName(source),sourcePort),new java.net.InetSocketAddress(java.net.InetAddress.getByName(dest),destPort));if(uid<0)throw new IOException("Владелец соединения не найден");ConnectionOwner owner=new ConnectionOwner();owner.setUserId(uid);String[] names=ownerPackages.get(uid);if(names==null){names=getPackageManager().getPackagesForUid(uid);if(names==null)names=new String[0];ownerPackages.put(uid,names);}owner.setAndroidPackageNames(strings(Arrays.asList(names)));return owner;}
    @Override public boolean includeAllNetworks(){return false;}
    @Override public boolean underNetworkExtension(){return false;}
    @Override public void clearDNSCache(){}
    @Override public LocalDNSTransport localDNSTransport(){return null;}
    @Override public WIFIState readWIFIState(){return null;}
    @Override public void registerMyInterface(String name){}
    @Override public void startNeighborMonitor(NeighborUpdateListener l){}
    @Override public void closeNeighborMonitor(NeighborUpdateListener l){}
    @Override public boolean usePlatformShell(){return false;}
    @Override public boolean usePlatformBridge(){return false;}
    @Override public void checkPlatformShell()throws Exception{throw new IOException("Shell недоступен");}
    @Override public ShellSession openShellSession(PlatformUser u,String cmd,StringIterator env,String term,int rows,int cols)throws Exception{throw new IOException("Shell недоступен");}
    @Override public PlatformUser lookupUser(String name)throws Exception{throw new IOException("Недоступно");}
    @Override public String lookupSFTPServer()throws Exception{throw new IOException("Недоступно");}
    @Override public String readSystemSSHHostKey()throws Exception{throw new IOException("Недоступно");}
    @Override public String tailscaleHostname(){return "aster";}
    @Override public BridgeSession createBridge(BridgeOptions options)throws Exception{throw new IOException("Недоступно");}
    @Override public void sendNotification(io.nekohasekai.libbox.Notification n){}
    @Override public void cancelNotification(String id,int type){}
    final class CoreCommands implements CommandServerHandler {
        private final int token;

        CoreCommands(int token) { this.token = token; }
        @Override public int connectSSHAgent(){return -1;}
        @Override public SystemProxyStatus getSystemProxyStatus(){return new SystemProxyStatus();}
        @Override public void setSystemProxyEnabled(boolean enabled){}
        @Override public void serviceReload() {
            handler.post(() -> {
                if (token == generation.get() && !destroying && !busy && running) beginStart(true,null,null);
            });
        }
        @Override public void serviceStop() {
            handler.post(() -> {
                if (token != generation.get() || destroying) return;
                if (systemManaged()) {
                    recoverOrStop(token, "Сетевое ядро остановилось.");
                } else {
                    requestStop();
                }
            });
        }
        @Override public void triggerNativeCrash()throws Exception{throw new IOException("Недоступно");}
        @Override public void writeDebugMessage(String message){}
    }
}
