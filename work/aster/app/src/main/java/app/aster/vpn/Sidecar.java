package app.aster.vpn;

import android.content.Context;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Run packaged PIE executables from Android's read-only native library directory. */
public final class Sidecar implements Closeable {
    // Linux ties the death signal to the creating thread. Keep it alive for
    // the process lifetime, including when a probe or service worker exits.
    private static final Executor NATIVE_LAUNCHER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "clickhide-native-launcher");
        thread.setDaemon(true);
        return thread;
    });

    private final Context context;
    private volatile Process process;private Process explaining;
    private volatile boolean closing;private Runnable exitListener;
    void onExit(Runnable listener){exitListener=listener;}
    private File configFile;
    private final File runtimeDir;
    public int port;
    public String username, password;
    public Sidecar(Context c){this(c,c.getNoBackupFilesDir());}
    Sidecar(Context c,File directory){context=c;runtimeDir=directory;}
    public void start(Profile profile) throws Exception {
        start(profile,AppSettings.load(context));
    }
    public void start(Profile profile, AppSettings settings) throws Exception {
        start(profile, settings, Sidecar::freePort);
    }

    @FunctionalInterface
    interface PortSelector {
        int select() throws IOException;
    }

    void start(Profile profile, AppSettings settings, PortSelector ports) throws Exception {
        boolean started = false;
        try {
            for (int attempt = 1; ; attempt++) {
                checkStarting();
                port = ports.select();
                username = UUID.randomUUID().toString();
                password = UUID.randomUUID().toString();
                try {
                    startNative(profile, settings);
                    started = true;
                    return;
                } catch (BindException conflict) {
                    if (attempt == 3) throw new IOException("Не удалось открыть свободный локальный порт SOCKS", conflict);
                    synchronized (this) {
                        stopCore();
                    }
                }
            }
        } finally {
            if (!started) close();
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private void checkStarting() throws InterruptedException {
        if (closing || Thread.currentThread().isInterrupted()) throw new InterruptedException("Native start cancelled");
    }

    private void startNative(Profile profile, AppSettings settings) throws Exception {
        String binary=new File(context.getApplicationInfo().nativeLibraryDir,profile.protocol.equals("mieru")?"libmieru.so":"libxray.so").getAbsolutePath();
        if(!new File(binary).exists()) throw new IOException("Для этого протокола нужна ARM64-сборка приложения");
        JSONObject config=new JSONObject(profile.config.toString());
        List<String> command=new ArrayList<>(); command.add(binary);
        if(profile.protocol.equals("mieru")) {
            if(config.has("importLink")) config=explain(binary,config.getString("importLink"));
            if(!config.has("activeProfile")||config.optString("activeProfile").isEmpty()) config.put("activeProfile",config.getJSONArray("profiles").getJSONObject(0).getString("profileName"));
            config.put("rpcPort",0).put("socks5Port",port).put("socks5ListenLAN",false).put("loggingLevel",settings.logLevel.equals("diagnostic")?"DEBUG":"ERROR");
            config.remove("httpProxyPort"); config.remove("httpProxyListenLAN");
            config.put("socks5Authentication",new JSONArray().put(new JSONObject().put("user",username).put("password",password)));
            command.add("run");
        } else {
            config=xrayConfig(profile,settings,port,username,password);
            command.add("run");
        }
        File file = writeConfig(profile.protocol, config);
        if (!profile.protocol.equals("mieru")) {
            command.add("-config");
            command.add(file.getAbsolutePath());
        }
        ProcessBuilder builder=new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("MIERU_CONFIG_JSON_FILE",file.getAbsolutePath());
        builder.environment().put("HOME",context.getNoBackupFilesDir().getAbsolutePath());
        final Process launched=launch(builder,false);
        checkStarting();
        AtomicBoolean ready = new AtomicBoolean();
        Thread drain = new Thread(() -> {
            try (InputStream in = launched.getInputStream()) {
                CoreLog.drain(in, line -> {
                    if (!AsterApplication.probeProcess && !settings.logLevel.equals("none")) {
                        String message = CoreLog.nativeLine(profile, line, settings.logLevel.equals("diagnostic"));
                        if (message != null) TunnelService.log(message);
                    }
                });
            } catch (IOException ignored) {}
            try {
                launched.waitFor();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } finally {
                AppMemory.unregister(launched);
                file.delete();
            }
            Runnable listener = exitListener;
            if (ready.get() && !closing && listener != null) listener.run();
        }, "aster-native-log");
        drain.setDaemon(true);
        drain.start();
        awaitReady(launched, profile);
        ready.set(true);
        checkStarting();
        if (!launched.isAlive()) throw coreExited(launched, profile);
    }

    private void awaitReady(Process launched, Profile profile) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 12000;
        String invalidUser = UUID.randomUUID().toString();
        while (SystemClock.elapsedRealtime() < deadline) {
            checkStarting();
            if (!launched.isAlive()) throw coreExited(launched, profile);
            try (Socket socket = new Socket()) {
                try {
                    socket.connect(new InetSocketAddress("127.0.0.1", port), 150);
                } catch (IOException unavailable) {
                    Thread.sleep(80);
                    continue;
                }
                // Reject open proxies before sending the one-use local credentials.
                if (authenticate(socket, invalidUser, invalidUser)) throw new BindException("SOCKS accepted invalid credentials");
                try (Socket verified = new Socket()) {
                    verified.connect(new InetSocketAddress("127.0.0.1", port), 150);
                    if (!authenticate(verified, username, password)) throw new BindException("SOCKS rejected local credentials");
                }
            } catch (BindException conflict) {
                throw conflict;
            } catch (IOException unexpected) {
                BindException conflict = new BindException("Unexpected listener on local SOCKS port");
                conflict.initCause(unexpected);
                throw conflict;
            }
            if (!launched.isAlive()) throw coreExited(launched, profile);
            return;
        }
        throw new IOException("Ядро не открыло локальный порт за 12 секунд");
    }

    private static boolean authenticate(Socket socket, String user, String secret) throws IOException {
        socket.setSoTimeout(200);
        return SocksHttp.authenticate(new DataInputStream(socket.getInputStream()), socket.getOutputStream(), user, secret);
    }

    private IOException coreExited(Process launched, Profile profile) throws IOException {
        try (ServerSocket socket = new ServerSocket()) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress("127.0.0.1", port));
        } catch (BindException conflict) {
            return conflict;
        }
        return new IOException(profile.label() + ": ядро отклонило конфигурацию (код " + launched.exitValue() + ")");
    }

    private synchronized File writeConfig(String protocol, JSONObject config) throws Exception {
        if (closing || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Native start cancelled");
        }
        configFile = File.createTempFile("runtime-" + protocol + "-", ".json", runtimeDir);
        android.system.Os.chmod(configFile.getAbsolutePath(), 0600);
        Files.write(configFile.toPath(), config.toString().getBytes(StandardCharsets.UTF_8));
        return configFile;
    }

    static JSONObject xrayConfig(Profile profile,AppSettings settings,int port,String user,String password)throws Exception{
        JSONObject outbound=new JSONObject(profile.config.toString()).put("tag","proxy");applyXraySettings(outbound,settings);JSONArray outbounds=new JSONArray().put(outbound);
        JSONObject stream=outbound.getJSONObject("streamSettings");String network=stream.optString("network");
        if(settings.noiseEnabled&&!network.equals("kcp"))throw new Exception("Шумы Xray требуют UDP-транспорта mKCP. Для TCP, gRPC и XHTTP выключите шумы. HY2/TUIC используют другое ядро.");
        if(settings.fragmentEnabled&&network.equals("kcp"))throw new Exception("TCP-фрагментация не применяется к UDP-транспорту mKCP");
        if(settings.fragmentEnabled||settings.noiseEnabled){JSONObject sockopt=stream.optJSONObject("sockopt");if(sockopt==null){sockopt=new JSONObject();stream.put("sockopt",sockopt);}sockopt.put("dialerProxy","fragment");JSONObject options=new JSONObject();if(settings.fragmentEnabled)options.put("fragment",new JSONObject().put("packets",settings.fragmentPackets).put("maxSplit",settings.fragmentSplitMin+"-"+settings.fragmentSplitMax).put("length",settings.fragmentMin+"-"+settings.fragmentMax).put("interval",settings.fragmentDelayMin+"-"+settings.fragmentDelayMax));if(settings.noiseEnabled)options.put("noises",new JSONArray().put(new JSONObject().put("type",settings.noiseType).put("packet",settings.noisePacket).put("delay",settings.noiseDelayMin+"-"+settings.noiseDelayMax).put("applyTo","ip")));outbounds.put(new JSONObject().put("tag","fragment").put("protocol","freedom").put("settings",options));}
        JSONObject inbound=new JSONObject().put("listen","127.0.0.1").put("port",port).put("protocol","socks").put("settings",new JSONObject().put("auth","password").put("udp",true).put("accounts",new JSONArray().put(new JSONObject().put("user",user).put("pass",password))));
        if(settings.sniff)inbound.put("sniffing",new JSONObject().put("enabled",true).put("destOverride",new JSONArray().put("http").put("tls").put("quic")).put("routeOnly",settings.routeOnly));
        JSONObject level=new JSONObject().put("connIdle",settings.xrayIdle);if(settings.xrayBufferKB>0)level.put("bufferSize",settings.xrayBufferKB);
        return new JSONObject().put("log",new JSONObject().put("access",settings.logLevel.equals("diagnostic")?"":"none").put("loglevel",settings.logLevel.equals("none")?"none":settings.logLevel.equals("diagnostic")?"debug":"error")).put("inbounds",new JSONArray().put(inbound)).put("outbounds",outbounds).put("policy",new JSONObject().put("levels",new JSONObject().put("0",level)));
    }
    static void applyXraySettings(JSONObject outbound,AppSettings preferences)throws Exception{
        JSONObject stream=outbound.optJSONObject("streamSettings");if(stream==null)return;String security=stream.optString("security");if(!preferences.fingerprint.isEmpty()&&(security.equals("reality")||security.equals("tls"))){String key=security.equals("reality")?"realitySettings":"tlsSettings";JSONObject tls=stream.optJSONObject(key);if(tls==null){tls=new JSONObject();stream.put(key,tls);}tls.put("fingerprint",preferences.fingerprint);}
        if(preferences.tcpFastOpen){JSONObject sockopt=stream.optJSONObject("sockopt");if(sockopt==null){sockopt=new JSONObject();stream.put("sockopt",sockopt);}sockopt.put("tcpFastOpen",true);}
        if(preferences.muxEnabled){String network=stream.optString("network");JSONObject settings=outbound.optJSONObject("settings");JSONArray peers=settings==null?null:settings.optJSONArray("vnext");String flow="";if(peers!=null&&peers.length()>0)flow=peers.getJSONObject(0).getJSONArray("users").getJSONObject(0).optString("flow");if(network.equals("xhttp")||!flow.isEmpty())throw new Exception("Mux не применяется к XHTTP и профилям с XTLS Flow. Выключите Mux для этого сервера.");outbound.put("mux",new JSONObject().put("enabled",true).put("concurrency",preferences.muxTcp).put("xudpConcurrency",preferences.muxUdp).put("xudpProxyUDP443",preferences.muxQuic));}
    }
    private JSONObject explain(String binary,String link) throws Exception {
        Process p=launch(new ProcessBuilder(binary,"explain","config",link).redirectErrorStream(true),true);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        Thread reader=new Thread(()->{try(InputStream in=p.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))>=0){ if(bytes.size()<2*1024*1024) bytes.write(b,0,n); }}catch(Exception ignored){}});
        reader.start();
        try{
        if(!p.waitFor(8,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Mieru: превышено время разбора ссылки");}
        reader.join(1000);
        if(p.exitValue()!=0) throw new IOException("Mieru: некорректная ссылка");
        String text=new String(bytes.toByteArray(),StandardCharsets.UTF_8); int from=text.indexOf('{'),to=text.lastIndexOf('}');
        if(from<0||to<from) throw new IOException("Mieru: не удалось прочитать конфигурацию");
        return new JSONObject(text.substring(from,to+1));
        }finally{if(p.isAlive())p.destroyForcibly();AppMemory.unregister(p);reader.interrupt();synchronized(this){if(explaining==p)explaining=null;}}
    }
    private synchronized Process launch(ProcessBuilder builder, boolean temporary) throws IOException {
        if (closing || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Native start cancelled");
        }
        File launcher = new File(context.getApplicationInfo().nativeLibraryDir, "libsidecar_launcher.so");
        List<String> command = new ArrayList<>();
        command.add(launcher.getAbsolutePath());
        command.add(Integer.toString(android.os.Process.myPid()));
        command.addAll(builder.command());
        builder.command(command);

        Process started;
        try {
            // Join even if interrupted so the caller always gets a child it can close.
            started = CompletableFuture.supplyAsync(() -> {
                try {
                    return builder.start();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, NATIVE_LAUNCHER).join();
        } catch (CompletionException failure) {
            if (failure.getCause() instanceof UncheckedIOException) {
                throw ((UncheckedIOException) failure.getCause()).getCause();
            }
            throw failure;
        }

        try {
            ByteArrayOutputStream header = new ByteArrayOutputStream();
            int value;
            while ((value = started.getInputStream().read()) != -1 && value != '\n') {
                if (header.size() >= 16) throw new IOException("Native PID header");
                header.write(value);
            }
            int pid = Integer.parseInt(header.toString("US-ASCII").trim());
            if (value == -1 || pid <= 1) throw new IOException("Native PID");
            AppMemory.register(context, started, pid);
        } catch (Exception failure) {
            started.destroyForcibly();
            throw new IOException("Native launcher unavailable", failure);
        }
        if (temporary) explaining = started;
        else process = started;
        return started;
    }
    public boolean alive() { Process active=process;return active!=null&&active.isAlive(); }
    /** Cancellation must not wait for native shutdown before the isolated probe process can exit. */
    synchronized void abort(){closing=true;if(explaining!=null){AppMemory.unregister(explaining);explaining.destroyForcibly();explaining=null;}if(process!=null){AppMemory.unregister(process);process.destroyForcibly();process=null;}if(configFile!=null)configFile.delete();}
    @Override public synchronized void close() {
        closing=true;
        if(explaining!=null){AppMemory.unregister(explaining);explaining.destroyForcibly();explaining=null;}
        stopCore();
    }

    private void stopCore() {
        if(process!=null) {
            AppMemory.unregister(process);
            process.destroy();
            try { if(!process.waitFor(2,TimeUnit.SECONDS)) process.destroyForcibly(); } catch(InterruptedException e) { process.destroyForcibly(); Thread.currentThread().interrupt(); }
            process=null;
        }
        if(configFile!=null) configFile.delete();
    }
}
