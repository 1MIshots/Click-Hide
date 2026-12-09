package app.aster.vpn;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.net.VpnService;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;

/** Synthetic fixtures exercise persisted behavior, native per-app VPN and the actual screens. */
public final class RequestedFeaturesTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();private Activity screen;private String stage="normal";private Profile first,second;private Subscription sub;
    public void onCreate(Bundle args){super.onCreate(args);if(args!=null)stage=args.getString("stage","normal");start();}
    private void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);checks.add("PASS "+label);}
    interface Attempt{void run()throws Exception;}
    private void rejects(Attempt action,String label)throws Exception{boolean rejected=false;try{action.run();}catch(Exception expected){rejected=true;}check(rejected,label);}
    private void idle(){waitForIdleSync();try{getUiAutomation().waitForIdle(80,1200);}catch(Exception ignored){}}
    private void await(java.util.function.BooleanSupplier ready,long timeout)throws Exception{long end=SystemClock.elapsedRealtime()+timeout;while(!ready.getAsBoolean()&&SystemClock.elapsedRealtime()<end){Thread.sleep(70);idle();}check(ready.getAsBoolean(),"Asynchronous operation completes");}
    private String shell(String command)throws Exception{try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand(command);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){return new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}}
    private void open(String page){screen=startActivitySync(new Intent(getTargetContext(),SettingsActivity.class).putExtra("page",page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();}
    private View root(){return screen.getWindow().getDecorView();}
    private void close(){if(screen!=null&&!screen.isDestroyed())runOnMainSync(screen::finish);screen=null;idle();}
    private void click(String label)throws Exception{View view=UiReleaseTest.text(root(),label);if(view==null)view=UiReleaseTest.desc(root(),label);if(view==null)throw new Exception("Missing action "+label);View target=view;runOnMainSync(()->{target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight()),true);target.performClick();});idle();}
    private void chooseDialogOption(String label)throws Exception{
        android.view.accessibility.AccessibilityNodeInfo window=getUiAutomation().getRootInActiveWindow();
        if(window!=null)for(android.view.accessibility.AccessibilityNodeInfo item:window.findAccessibilityNodeInfosByText(label)){
            if(!label.contentEquals(item.getText()==null?"":item.getText()))continue;
            for(android.view.accessibility.AccessibilityNodeInfo target=item;target!=null;target=target.getParent()){
                if(target.isClickable()&&target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)){idle();return;}
            }
        }
        throw new Exception("Missing dialog option "+label);
    }
    private int id(String title){return 0x05000000|(title.hashCode()&0x00ffffff);}
    private void capture(String name)throws Exception{idle();Thread.sleep(160);Bitmap image=getUiAutomation().takeScreenshot();File folder=getTargetContext().getExternalFilesDir("qa-01115");folder.mkdirs();try(OutputStream out=new FileOutputStream(new File(folder,stage+"-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();}
    private Object field(Object owner,String name)throws Exception{java.lang.reflect.Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
    private <T> T firstView(View view,Class<T> type){if(type.isInstance(view))return type.cast(view);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){T result=firstView(((ViewGroup)view).getChildAt(i),type);if(result!=null)return result;}return null;}
    private String qrText(Bitmap bitmap)throws Exception{int[] pixels=new int[bitmap.getWidth()*bitmap.getHeight()];bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,bitmap.getWidth(),bitmap.getHeight());return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(bitmap.getWidth(),bitmap.getHeight(),pixels)))).getText();}
    private void seed()throws Exception{
        ProfileStore store=new ProfileStore(getTargetContext());ProfileStore.State state=new ProfileStore.State();sub=new Subscription();sub.id="feature-fixture";sub.url="https://provider.example/sub/feature-fixture";sub.name="Тестовая подписка";sub.followProvider=false;sub.refreshHours=0;sub.expires=System.currentTimeMillis()/1000+30*86400;state.subscriptions.add(sub);
        first=Profile.parse("anytls://fixture@127.0.0.1:9#"+UriEncode("[WI-FI] Тестовый сервер")).get(0);first.subscriptionId=sub.id;second=Profile.parse("anytls://fixture@127.0.0.1:10#"+UriEncode("[LTE] Второй сервер")).get(0);second.subscriptionId=sub.id;state.profiles.add(first);state.profiles.add(second);store.replaceState(state);store.select(second.id);
        AppSettings settings=new AppSettings();settings.updateAuto=false;settings.backgroundUpdates=false;settings.updateOnLaunch=false;settings.pingMethod="tcp";settings.disconnectOnLock=false;settings.save(getTargetContext());
    }
    private String UriEncode(String value)throws Exception{return java.net.URLEncoder.encode(value,"UTF-8").replace("+","%20");}
    @Override public void onStart(){Bundle out=new Bundle();Context context=getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.State before=null;String selected=store.selected();AppSettings old=AppSettings.load(context);boolean prepared=VpnService.prepare(context)==null;int code=0;
        try{before=store.loadState();ClientIdentity.initialize(context);seed();if(stage.equals("backup"))backups();else{if(!stage.equals("layout")){logic();notifications();backups();}screens();if(!stage.equals("layout")){swipe();nativeRouting();}}
            out.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" requested feature checks\n");code=-1;
        }catch(Throwable failed){StringWriter trace=new StringWriter();failed.printStackTrace(new PrintWriter(trace));out.putString("stream",String.join("\n",checks)+"\nFAILED "+trace);}
        finally{try{ProviderPings.cancel();context.startService(new Intent(context,TunnelService.class).setAction("stop"));Thread.sleep(450);close();if(before!=null)store.replaceState(before);store.select(selected);old.save(context);shell("cmd appops set app.aster.vpn ACTIVATE_VPN "+(prepared?"allow":"default"));}catch(Exception ignored){}}
        finish(code,out);
    }
    private void logic()throws Exception{
        AppSettings defaults=new AppSettings();check(defaults.subscriptionReminders&&!defaults.notifyProviderUpdates&&!defaults.pingOnLaunch&&!defaults.pingOnUpdate,"Reminder defaults on; optional provider notifications and pings off");
        AppSettings settings=new AppSettings();settings.appMode="exclude";settings.appProxyMode="exclude";settings.packages.add("ru.gosuslugi.gosuslugi");settings.updateAuto=false;settings.backgroundUpdates=false;settings.updateOnLaunch=false;settings.save(getTargetContext());
        check(AppSettings.load(getTargetContext()).appMode.equals("exclude")&&AppSettings.load(getTargetContext()).packages.contains("ru.gosuslugi.gosuslugi"),"Per-app bypass survives real persistence");
        JSONObject legacy=settings.json();legacy.put("settingsVersion",7);check(AppSettings.read(legacy).appMode.equals("off"),"Dormant old per-app settings are not silently enabled by upgrade");
        check(AppRouting.parse("ru.rostel\ncom.example.one;com.example.one android").size()==3,"Package-list import accepts lines, deduplicates and supports Android system package");
        rejects(()->AppRouting.parse("com.example; /system/bin/sh"),"Package-list import rejects paths");
        rejects(()->AppRouting.parse("com.example.$(command)"),"Package-list import rejects executable syntax");
        check(AppRouting.export(new LinkedHashSet<>(Arrays.asList("z.app","a.app"))).equals("a.app\nz.app"),"Package-list export is stable");
        Subscription followed=Subscription.read(sub.json());followed.id="followed";followed.url="https://provider.example/sub/followed";followed.followProvider=true;followed.providerRefreshHours=6;followed.refreshHours=1;new ProfileStore(getTargetContext()).putSubscription(followed);
        settings=AppSettings.load(getTargetContext());settings.defaultRefreshHours=3;settings.providerSettings=true;settings.save(getTargetContext());check(new ProfileStore(getTargetContext()).subscription("followed").refreshHours==6,"Provider interval applies to existing following subscriptions");
        settings.providerSettings=false;settings.save(getTargetContext());check(new ProfileStore(getTargetContext()).subscription("followed").refreshHours==3,"Global interval applies immediately to existing following subscriptions");
        check(new ProfileStore(getTargetContext()).subscription(sub.id).refreshHours==0,"Manual per-subscription disabled interval is preserved");
        new ProfileStore(getTargetContext()).deleteSubscription("followed");
        long now=System.currentTimeMillis(),seconds=now/1000;Subscription exp=Subscription.read(sub.json());exp.expires=seconds+3*86400;
        check(SubscriptionReminders.due(exp,now,0),"Reminder is due at three-day boundary");check(!SubscriptionReminders.due(exp,now,exp.expires),"Same subscription expiry is not notified twice");exp.expires++;check(!SubscriptionReminders.due(exp,now,0),"Reminder waits until inside three-day window");
        exp.expires=seconds;check(!SubscriptionReminders.due(exp,now,0),"Expired subscription does not produce a pre-expiry reminder");exp.expires=0;check(!SubscriptionReminders.due(exp,now,0),"Unknown or unlimited expiry is ignored");
        settings.appMode="off";settings.packages.clear();settings.save(getTargetContext());
    }
    private StatusBarNotification notification(String tag)throws Exception{for(StatusBarNotification n:((NotificationManager)getTargetContext().getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications())if(tag.equals(n.getTag()))return n;return null;}
    private void notifications()throws Exception{
        Context context=getTargetContext();ProfileStore store=new ProfileStore(context);AppSettings settings=AppSettings.load(context);settings.subscriptionReminders=true;settings.save(context);context.getSharedPreferences("clickhide.reminders",0).edit().clear().commit();
        ProfileStore.State state=store.loadState();state.subscriptions.get(0).expires=System.currentTimeMillis()/1000+2*86400;Subscription other=Subscription.read(state.subscriptions.get(0).json());other.id="other-reminder";other.url="https://provider.example/sub/other";state.subscriptions.add(other);store.replaceState(state);
        SubscriptionReminders.refresh(context);String tag=ProviderNotifications.tag(ProviderNotifications.REMINDERS,sub.id);StatusBarNotification notice=notification(tag);check(notice!=null&&notification(ProviderNotifications.tag(ProviderNotifications.REMINDERS,other.id))!=null,"Real notifications are separate for two subscriptions");long posted=notice.getPostTime();Thread.sleep(100);SubscriptionReminders.refresh(context);check(notification(tag).getPostTime()==posted,"Repeated checks do not repost an already-delivered reminder");
        state=store.loadState();state.subscriptions.get(0).expires=System.currentTimeMillis()/1000+30*86400;store.replaceState(state);SubscriptionReminders.refresh(context);check(notification(tag)==null,"Renewal cancels the old visible reminder");
        check(((JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getPendingJob(SubscriptionReminders.JOB_ID)!=null,"Future reminder is scheduled without requiring network");
        state=store.loadState();state.subscriptions.get(0).expires=System.currentTimeMillis()/1000+86400;store.replaceState(state);SubscriptionReminders.refresh(context);check(notification(tag)!=null,"A new expiry can produce a new reminder");
        settings.subscriptionReminders=false;settings.save(context);SubscriptionReminders.refresh(context);await(()->{try{return notification(tag)==null;}catch(Exception ignored){return false;}},4000);check(((JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getPendingJob(SubscriptionReminders.JOB_ID)==null,"Disabling reminders cancels notifications and scheduled work");
        settings.notifyProviderUpdates=true;settings.save(context);ProviderNotifications.updated(context,sub.id);check(notification(ProviderNotifications.tag(ProviderNotifications.UPDATES,sub.id))!=null,"Successful-update notifications can be enabled");
        ((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll();settings.notifyProviderUpdates=false;settings.save(context);ProviderNotifications.updated(context,sub.id);check(notification(ProviderNotifications.tag(ProviderNotifications.UPDATES,sub.id))==null,"Successful-update notifications stay quiet when disabled");seed();
    }
    private void backups()throws Exception{
        Context context=getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.ProxyIdentity identity=store.proxyIdentity();char[] password="feature-fixture-password".toCharArray();String hwid=ClientIdentity.get().hwid;
        ProfileStore.State fixture = store.loadState();
        Subscription account = fixture.subscriptions.get(0);
        account.account = "{\"accessToken\":\"fixture-local-token\",\"paymentUrl\":\"https://payment.example/order\"}";
        account.webUrl = "https://provider.example/auth/magic/fixture-local-token";
        account.refreshToken = "fixture-in-flight";
        account.lastAttempt = 1000;
        store.replaceState(fixture);
        byte[] packed=BackupCodec.export(context,password);JSONObject doc=BackupCodec.decrypt(packed,password);check(packed[5]==2&&doc.getJSONObject("state").getJSONArray("profiles").length()==2,"Compressed encrypted backup contains all cached servers");
        check(!doc.getJSONObject("state").has("proxyUser")&&!doc.getJSONObject("state").has("proxyPassword")&&!doc.toString().contains(identity.password),"New backups omit local proxy credentials");
        byte[] old=BackupCodec.encrypt(BackupCodec.document(store.loadState(),AppSettings.load(context),store.selected()),password);check(BackupCodec.inspect(old,password).state.profiles.size()==2,"Previous encrypted backup format remains readable");
        check(!doc.toString().contains("fixture-local-token")&&!doc.toString().contains("fixture-in-flight")
                && store.subscription(account.id).account.equals(account.account), "Export omits session credentials without modifying live data");
        Subscription imported = BackupCodec.inspect(old,password).state.subscriptions.get(0);
        check(imported.account.isEmpty() && imported.webUrl.isEmpty() && imported.refreshToken.isEmpty()
                && imported.lastAttempt == 0, "Legacy backup drops account credentials and interrupted refresh state");
        rejects(()->BackupCodec.inspect(packed,"wrong-password".toCharArray()),"Wrong password cannot decrypt a backup");byte[] corrupt=packed.clone();corrupt[corrupt.length-1]^=1;rejects(()->BackupCodec.inspect(corrupt,password),"Tampered backup fails authenticated decryption");
        String link=BackupLink.encode(packed);check(Arrays.equals(packed,BackupLink.decode(link)),"Encrypted backup link round-trips without network");rejects(()->BackupLink.decode("https://example.com/backup"),"Backup importer refuses arbitrary web links");
        Bitmap qr=SubscriptionShareActivity.qr(link);check(qrText(qr).equals(link),"Actual generated QR decodes to the exact encrypted link");qr.recycle();
        byte[] large=new byte[9000];new java.security.SecureRandom().nextBytes(large);List<String> frames=BackupLink.frames(large);check(frames.size()>1,"Large backup is split into bounded QR frames");BackupLink.Collector collector=new BackupLink.Collector();String assembled=null;
        for(int i=frames.size()-1;i>=0;i--){assembled=collector.accept(frames.get(i));if(i==frames.size()-1){collector.accept(frames.get(i));check(collector.received()==1,"Duplicate QR frame does not advance progress");}}
        check(Arrays.equals(large,BackupLink.decode(assembled)),"QR frames can be scanned out of order and reassembled exactly");
        BackupLink.Collector mixed=new BackupLink.Collector();mixed.accept(frames.get(0));byte[] unrelated=new byte[9000];new java.security.SecureRandom().nextBytes(unrelated);String different=BackupLink.frames(unrelated).get(1);rejects(()->mixed.accept(different),"QR collector rejects mixed backup sessions");
        rejects(()->new BackupLink.Collector().accept("clickhide://backup-part?id=000000000000000000000000&i=0&n=999999#AAA"),"QR collector caps attacker-controlled frame allocation");
        rejects(()->new BackupLink.Collector().accept("clickhide://backup-part?id=000000000000000000000000&i=0&n=2#AAA"),"QR collector rejects truncated intermediate frames");
        BackupLink.Collector damaged = new BackupLink.Collector();
        String frame = frames.get(0);
        damaged.accept(frame.substring(0,frame.length()-1)+(frame.endsWith("A")?"B":"A"));
        for(int i=1;i<frames.size()-1;i++)damaged.accept(frames.get(i));
        rejects(()->damaged.accept(frames.get(frames.size()-1)),"QR collector rejects a corrupted completed set");
        check(damaged.received()==0 && damaged.accept(frames.get(0))==null && damaged.received()==1,
                "A failed checksum allows rescanning from the first frame");
        byte[] onlySettings=BackupCodec.export(context,password,false,true);BackupCodec.Restored restored=BackupCodec.inspect(onlySettings,password);check(!restored.restoreState&&restored.restoreSettings,"Selective settings backup records its restoration scope");BackupCodec.restore(context,restored);check(store.load().size()==2&&store.selected().equals(second.id),"Settings-only restore preserves servers and selected key");
        JSONObject settingsOnly = BackupCodec.decrypt(onlySettings,password);
        settingsOnly.remove("state");
        check(BackupCodec.inspect(BackupCodec.encrypt(settingsOnly,password),password).state.profiles.isEmpty(),
                "Settings-only backup does not require an unselected state section");
        byte[] onlyServers=BackupCodec.export(context,password,true,false);AppSettings settings=AppSettings.load(context);settings.pingTimeout=3500;settings.save(context);BackupCodec.restore(context,BackupCodec.inspect(onlyServers,password));check(AppSettings.load(context).pingTimeout==3500,"Servers-only restore preserves current settings");
        BackupCodec.restore(context,BackupCodec.inspect(packed,password));check(ClientIdentity.get().hwid.equals(hwid),"Restore preserves this device identity");check(store.proxyIdentity().password.equals(identity.password),"Restore keeps existing local proxy credentials on this device");
        BackupCodec.Restored broken = BackupCodec.inspect(packed,password);
        broken.state = new ProfileStore.State();
        broken.settings.mtu = 1;
        rejects(()->BackupCodec.restore(context,broken),"Restore failure is reported after a partial write");
        check(store.load().size()==2 && store.selected().equals(second.id)
                && AppSettings.load(context).mtu != 1 && ClientIdentity.get().hwid.equals(hwid),
                "Restore failure rolls back profiles, selection, settings and identity");
        Thread.currentThread().interrupt();
        try { rejects(()->SettingsReset.erase(context),"Interrupted reset stops before deleting profile storage"); }
        finally { Thread.interrupted(); }
        check(!SettingsReset.inProgress && store.load().size()==2 && store.selected().equals(second.id),
                "Interrupted reset leaves the encrypted profile store usable");
        check(BackupCodec.inspect(old,password).state.proxyPassword.isEmpty(),"Legacy incoming local proxy credentials are not copied");
        rejects(()->BackupCodec.export(context,password,false,false),"Empty backup selection is rejected");Arrays.fill(password,'\0');seed();
    }
    private void screens()throws Exception{
        open("providers");for(String label:new String[]{"Автообновление","Интервал обновления","Уведомлять об обновлениях","Обновлять при запуске","Пинг при запуске","Пинг при обновлении","Напомнить за 3 дня"})check(UiReleaseTest.text(root(),label)!=null,"Provider page exposes "+label);capture("providers");
        Switch launch=screen.findViewById(id("Пинг при запуске")),update=screen.findViewById(id("Пинг при обновлении"));runOnMainSync(()->{launch.setChecked(true);update.setChecked(true);});click("Сохранить");screen=null;check(AppSettings.load(getTargetContext()).pingOnLaunch&&AppSettings.load(getTargetContext()).pingOnUpdate,"Provider switches save through Done");
        String fixturePackage="ru.gosuslugi.gosuslugi";
        AppSettings settings=AppSettings.load(getTargetContext());settings.pingOnLaunch=false;settings.pingOnUpdate=false;settings.appMode="exclude";settings.automaticDirectApps=false;settings.directPackages.add(fixturePackage);settings.save(getTargetContext());
        open("app-proxy");click("Настройки списков");
        check(UiReleaseTest.desc(root(),"Список напрямую")!=null&&UiReleaseTest.desc(root(),"Список через VPN")!=null,"Application selector exposes both route lists");
        EditText search=screen.findViewById(0x07001116);runOnMainSync(()->search.setText("gosuslugi"));
        await(()->UiReleaseTest.text(root(),fixturePackage)!=null,10000);
        TextView directBadge=(TextView)UiReleaseTest.desc(root(),"Маршрут "+fixturePackage+": Напрямую");
        check(directBadge!=null&&directBadge.getCompoundDrawablesRelative()[0] instanceof Ui.Glyph,"Application search retains the route and shows its drawn icon");capture("app-proxy");
        click("Изменить");chooseDialogOption("Через VPN");
        TextView vpnBadge=(TextView)UiReleaseTest.desc(root(),"Маршрут "+fixturePackage+": Через VPN");
        check(vpnBadge!=null&&vpnBadge.getCompoundDrawablesRelative()[0] instanceof Ui.Glyph,"Selecting VPN updates the route and its icon");
        click("Сохранить");screen=null;
        AppSettings savedRoutes=AppSettings.load(getTargetContext());
        check(savedRoutes.vpnPackages.contains(fixturePackage)&&!savedRoutes.directPackages.contains(fixturePackage),"VPN route replaces the direct route when saved");
        open("backup");for(String label:new String[]{"Создать резервную копию","Показать QR","Копировать ссылку","Восстановить","Выбрать файл"})check(UiReleaseTest.text(root(),label)!=null,"Backup screen exposes "+label);capture("backup");
        click("Дополнительные параметры");check(screen.findViewById(0x07001131).isShown()&&screen.findViewById(0x07001132).isShown(),"Advanced backup contents can be expanded");capture("backup-options");close();
        settings.appMode="off";settings.packages.clear();settings.save(getTargetContext());
    }
    private void swipe()throws Exception{
        AtomicInteger connections=new AtomicInteger();try(ServerSocket endpoint=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"))){Thread accept=new Thread(()->{try{while(!endpoint.isClosed()){try(Socket socket=endpoint.accept()){connections.incrementAndGet();}}}catch(Exception ignored){}});accept.setDaemon(true);accept.start();
            ProfileStore store=new ProfileStore(getTargetContext());ProfileStore.State state=store.loadState();Profile pinged=state.profiles.get(0);pinged.config.put("server_port",endpoint.getLocalPort());store.replaceState(state);store.select(second.id);
            screen=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();SwipePingRow row=firstView(root(),SwipePingRow.class);check(row!=null,"Home rows provide horizontal swipe reveal");
            int[] at=new int[2];runOnMainSync(()->{row.requestRectangleOnScreen(new android.graphics.Rect(0,0,row.getWidth(),row.getHeight()),true);row.getLocationOnScreen(at);});idle();long down=SystemClock.uptimeMillis();float x=at[0]+row.getWidth()*.25f,y=at[1]+row.getHeight()/2f;
            sendPointerSync(MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,x,y,0));for(int i=1;i<=8;i++)sendPointerSync(MotionEvent.obtain(down,down+i*20,MotionEvent.ACTION_MOVE,x+i*Ui.dp(screen,12),y,0));sendPointerSync(MotionEvent.obtain(down,down+180,MotionEvent.ACTION_UP,x+Ui.dp(screen,96),y,0));idle();Thread.sleep(200);
            check(row.getChildAt(1).getTranslationX()>Ui.dp(screen,60),"Real horizontal gesture reveals the ping action");capture("swipe-ping");
            check(((ViewGroup)row.getChildAt(0)).getChildCount()==1,"Swipe tray contains exactly one icon and no share/delete actions");
            View ping=UiReleaseTest.desc(row,"Пинг сервера: "+pinged.name);runOnMainSync(ping::performClick);
            await(()->connections.get()>0,6000);Thread.sleep(350);Map<String,Long> values=(Map<String,Long>)field(screen,"latencies");check(values.get(pinged.id)!=null&&values.get(pinged.id)>0,"Single swipe ping returns a real TCP result");
            check(connections.get()==1&&!values.containsKey(second.id),"Single ping tests exactly one key");check(store.selected().equals(second.id),"Single ping does not change the selected server");close();
        }
    }
    private void nativeRouting()throws Exception{
        Context context=getTargetContext();ApplicationInfo fixture=context.getPackageManager().getApplicationInfo("ru.gosuslugi.gosuslugi",PackageManager.GET_META_DATA);check(fixture.metaData!=null&&fixture.metaData.getBoolean("clickhide.qa.fixture"),"Per-app network test uses a dedicated synthetic package");
        File portFile=new File(context.getExternalFilesDir(null),"qa/gov-server-port.txt");int port=Integer.parseInt(java.nio.file.Files.readString(portFile.toPath()).trim());shell("cmd appops set app.aster.vpn ACTIVATE_VPN allow");
        screen=startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();
        for(String mode:new String[]{"exclude","off","include","include-other"}){
            AppSettings settings=AppSettings.load(context);settings.appMode=mode.equals("include-other")?"include":mode;settings.packages.clear();if(!mode.equals("off"))settings.packages.add(mode.equals("include-other")?"com.android.settings":"ru.gosuslugi.gosuslugi");settings.ruDirect=false;settings.tunnelMode="tun";settings.disconnectOnLock=false;settings.save(context);
            context.startForegroundService(new Intent(context,TunnelService.class));await(()->TunnelService.running||!TunnelService.error.isEmpty(),15000);check(TunnelService.running,"Real VPN starts in "+mode+": "+TunnelService.error);
            boolean direct=mode.equals("exclude")||mode.equals("include-other");String output=shell("am instrument -w -e expectedDirect "+direct+" -e port "+port+" ru.gosuslugi.gosuslugi/.NetworkCheck");
            check(output.contains("PASS QA_GOV_NETWORK")&&output.contains("vpnFlag="+(!direct)),"Kernel routing and VPN visibility match "+mode);
            context.startService(new Intent(context,TunnelService.class).setAction("stop"));await(()->!TunnelService.running&&!TunnelService.busy,10000);Thread.sleep(250);
        }close();
    }
}
