package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import io.nekohasekai.libbox.*;
import go.Seq;

public final class DualRulesTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();private Activity screen;private String stage;
    public void onCreate(Bundle args){super.onCreate(args);stage=args==null?"all":args.getString("stage","all");start();}
    void check(boolean ok,String text)throws Exception{if(!ok)throw new Exception(text);checks.add("PASS "+text);}
    void idle(){waitForIdleSync();try{getUiAutomation().waitForIdle(80,1000);}catch(Exception ignored){}}
    void await(java.util.function.BooleanSupplier ok,long ms)throws Exception{long end=SystemClock.elapsedRealtime()+ms;while(!ok.getAsBoolean()&&SystemClock.elapsedRealtime()<end){Thread.sleep(80);idle();}check(ok.getAsBoolean(),"Asynchronous operation completes");}
    String shell(String cmd)throws Exception{try(ParcelFileDescriptor p=getUiAutomation().executeShellCommand(cmd);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(p)){return new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}}
    void close(){if(screen!=null&&!screen.isDestroyed())runOnMainSync(screen::finish);screen=null;idle();}
    void capture(String label)throws Exception{Thread.sleep(180);Bitmap bitmap=getUiAutomation().takeScreenshot();File dir=getTargetContext().getExternalFilesDir("qa-01116");dir.mkdirs();try(OutputStream out=new FileOutputStream(new File(dir,stage+"-"+label+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    void click(String label)throws Exception{View view=UiReleaseTest.text(screen.getWindow().getDecorView(),label);if(view==null)view=UiReleaseTest.desc(screen.getWindow().getDecorView(),label);check(view!=null,"Action "+label+" exists");View target=view;runOnMainSync(target::performClick);idle();}
    AppSettings settings(){AppSettings s=new AppSettings();s.updateAuto=false;s.backgroundUpdates=false;s.updateOnLaunch=false;s.disconnectOnLock=false;s.ruDirect=false;s.pingMethod="tcp";return s;}
    @Override public void onStart(){Bundle out=new Bundle();Context context=getTargetContext();ProfileStore store=new ProfileStore(context);AppSettings old=AppSettings.load(context);ProfileStore.State before=null;String selected=store.selected();int code=0;
        try{before=store.loadState();Profile profile=Profile.parse("anytls://fixture@127.0.0.1:9#Dual-routes-fixture").get(0);ProfileStore.State data=new ProfileStore.State();data.profiles.add(profile);store.replaceState(data);store.select(profile.id);
            AppSettings s=settings();s.appMode="exclude";s.directPackages.add("ru.gosuslugi.gosuslugi");s.vpnPackages.add("ru.clickhide.qa.tunnel");s.save(context);
            check(AppSettings.load(context).directPackages.size()==1&&AppSettings.load(context).vpnPackages.size()==1,"Both independent app lists persist together");check(AppRouting.route(s,"ru.gosuslugi.gosuslugi").equals("direct")&&AppRouting.route(s,"ru.clickhide.qa.tunnel").equals("vpn"),"Each application has an unambiguous route");
            AppSettings legacy=settings();legacy.appMode="include";legacy.packages.add("ru.clickhide.qa.tunnel");JSONObject document=legacy.json().put("settingsVersion",8);AppSettings migrated=AppSettings.read(document);check(migrated.defaultAppRoute.equals("direct")&&migrated.vpnPackages.contains("ru.clickhide.qa.tunnel")&&migrated.directPackages.isEmpty(),"Existing tunnel-only selection migrates to its own list");document.put("appMode","exclude");migrated=AppSettings.read(document);check(migrated.defaultAppRoute.equals("vpn")&&migrated.directPackages.size()==1,"Existing bypass selection migrates without changing meaning");
            AppSettings invalid=settings();invalid.directPackages.add("com.example.app");invalid.vpnPackages.add("com.example.app");boolean rejected=false;try{invalid.validate();}catch(Exception e){rejected=true;}check(rejected,"Conflicting app assignments cannot be saved");
            Seq.setContext(context);SetupOptions options=new SetupOptions();options.setBasePath(context.getFilesDir().getAbsolutePath());options.setWorkingPath(context.getNoBackupFilesDir().getAbsolutePath());options.setTempPath(context.getCacheDir().getAbsolutePath());Libbox.setup(options);
            String config=ConfigBuilder.build(profile,0,"","",s);Libbox.checkConfig(config);check(new JSONObject(config).getJSONObject("route").getJSONArray("rules").toString().contains("package_name"),"Native core accepts explicit package rule");
            AppSettings large = settings();
            large.appMode = "exclude";
            List<String> packages = new ArrayList<>();
            for (int i = 0; i < 2000; i++) packages.add("com.fixture.app" + i);
            large.directPackages = AppRouting.parse(String.join("\n", packages));
            large.validate();
            AppSettings roundTrip = AppSettings.read(large.json());
            roundTrip.validate();
            check(roundTrip.packages.size() == 2000, "App list import and saved settings share the 2000 package limit");
            AppSettings proxyOnly = AppSettings.read(s.json());
            proxyOnly.tunnelMode = "proxy";
            for (String defaultRoute : new String[]{"vpn", "direct"}) {
                proxyOnly.defaultAppRoute = defaultRoute;
                String proxy = ConfigBuilder.build(profile, 0, "", "", proxyOnly, store.proxyIdentity());
                Libbox.checkConfig(proxy);
                check(!proxy.contains("tun-in") && !proxy.contains("package_name"),
                        "Local proxy ignores TUN app assignments with " + defaultRoute + " fallback");
            }
            char[] password="dual-fixture-password".toCharArray();BackupCodec.Restored copy=BackupCodec.inspect(BackupCodec.export(context,password),password);check(copy.settings.directPackages.equals(s.directPackages)&&copy.settings.vpnPackages.equals(s.vpnPackages),"Encrypted backup preserves separate route lists");
            screen=startActivitySync(new Intent(context,SettingsActivity.class).putExtra("page","app-proxy").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();EditText search=screen.findViewById(0x07001116);runOnMainSync(()->search.setText("ru."));await(()->UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую")!=null,6000);check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN")!=null,"Direct and VPN apps show different written badges at the same time");Spinner filters=screen.findViewById(0x07001121);
            CheckBox order=screen.findViewById(0x07001122);
            check(order.isChecked(),"Assigned applications sort first by default");
            runOnMainSync(()->filters.setSelection(2));idle();
            check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую")!=null
                    &&UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN")==null,
                    "Direct filter shows only direct route assignments");
            runOnMainSync(()->filters.setSelection(3));idle();
            check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN")!=null
                    &&UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую")==null,
                    "VPN filter shows only VPN route assignments");
            runOnMainSync(()->search.setText("   QA   TUNNEL  "));idle();
            check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN")!=null,
                    "Search ignores case and extra spaces across several words");
            runOnMainSync(()->search.setText("no-match-01130"));idle();
            check(UiReleaseTest.text(screen.getWindow().getDecorView(),"Нет приложений по выбранному фильтру.")!=null,
                    "No matching applications has a readable empty state");
            runOnMainSync(()->{search.setText("ru.");filters.setSelection(0);order.setChecked(false);});idle();
            check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN")!=null
                    &&UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую")!=null,
                    "Alphabetical display restores both lists without changing their assignments");
            runOnMainSync(()->{filters.setSelection(0);order.setChecked(true);});idle();
            View directBadge=UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую");
            View vpnBadge=UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.clickhide.qa.tunnel: Через VPN");
            check(directBadge.getGlobalVisibleRect(new android.graphics.Rect())||vpnBadge.getGlobalVisibleRect(new android.graphics.Rect()),"At least one app result is visible without scrolling");
            capture("app-routes");click("Настройки списков");click("Список через VPN");check(UiReleaseTest.desc(screen.getWindow().getDecorView(),"Маршрут ru.gosuslugi.gosuslugi: Напрямую")!=null,"Changing editing tab does not change another app route");click("Сохранить");screen=null;check(AppSettings.load(context).directPackages.size()==1&&AppSettings.load(context).vpnPackages.size()==1,"Saving either tab preserves both lists");close();
            screen=startActivitySync(new Intent(context,SettingsActivity.class).putExtra("page","power").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();check(UiReleaseTest.text(screen.getWindow().getDecorView(),"Экономить батарею")!=null,"Battery saving is visible and configurable");capture("battery");close();
            check(PowerPolicy.monitorDelay(s,true,true)==15000&&PowerPolicy.monitorDelay(s,false,false)==120000,"Economy policy slows notification and screen-off memory work");s.batterySaver=false;check(PowerPolicy.monitorDelay(s,true,true)==5000&&PowerPolicy.monitorDelay(s,false,false)==15000,"Disabling economy retains the previous update rates");s.batterySaver=true;
            Subscription sub=new Subscription();sub.refreshHours=1;sub.lastAttempt=1000;check(!SubscriptionUpdater.due(sub,s,1000+3600000)&&SubscriptionUpdater.due(sub,s,1000+3*3600000),"Screen-off scheduled refreshes are batched to at least three hours");sub.refreshHours=6;check(!SubscriptionUpdater.due(sub,s,1000+3*3600000),"Longer provider intervals remain respected");
            if(!stage.equals("layout"))nativeRules(profile,s);
            out.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" dual routing and power checks\n");code=-1;
        }catch(Throwable e){StringWriter text=new StringWriter();e.printStackTrace(new PrintWriter(text));out.putString("stream",String.join("\n",checks)+"\nFAILED "+text);}
        finally{try{context.startService(new Intent(context,TunnelService.class).setAction("stop"));Thread.sleep(400);close();if(before!=null)store.replaceState(before);store.select(selected);old.save(context);shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard");}catch(Exception ignored){}}
        finish(code,out);
    }
    void nativeRules(Profile profile,AppSettings s)throws Exception{
        Context context=getTargetContext();int port=Integer.parseInt(Files.readString(new File(context.getExternalFilesDir(null),"qa/gov-server-port.txt").toPath()).trim());shell("cmd appops set app.aster.vpn ACTIVATE_VPN allow");
        screen=startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));idle();
        for(String fallback:new String[]{"vpn","direct"}){
            s.defaultAppRoute=fallback;s.appMode=fallback.equals("vpn")?"exclude":"include";s.packages.clear();s.bypassLan=true;s.save(context);
            context.startForegroundService(new Intent(context,TunnelService.class));await(()->TunnelService.running||!TunnelService.error.isEmpty(),15000);check(TunnelService.running,"Real tunnel starts with both lists and "+fallback+" fallback: "+TunnelService.error);
            String direct=shell("am instrument -w -e expectedDirect true -e port "+port+" ru.gosuslugi.gosuslugi/.NetworkCheck");check(direct.contains("PASS QA_GOV_NETWORK")&&direct.contains("vpnFlag=false"),"Explicit direct app bypasses the VPN and its network flag");
            String vpn=shell("am instrument -w -e expectedDirect false -e port "+port+" ru.clickhide.qa.tunnel/.NetworkCheck");check(vpn.contains("PASS QA_GOV_NETWORK")&&vpn.contains("vpnFlag=true"),"Explicit VPN app overrides local-network bypass at the same time");
            context.startService(new Intent(context,TunnelService.class).setAction("stop"));await(()->!TunnelService.running&&!TunnelService.busy,10000);
        }
        for(boolean economy:new boolean[]{false,true}){
            s.batterySaver=economy;s.memoryLimitMB=500;s.speedNotification=false;s.keepAwake=false;s.save(context);context.startForegroundService(new Intent(context,TunnelService.class));await(()->TunnelService.running,12000);
            shell("input keyevent KEYCODE_SLEEP");Thread.sleep(500);long start=android.os.Process.getElapsedCpuTime(),at=SystemClock.elapsedRealtime();Thread.sleep(19000);long cpu=android.os.Process.getElapsedCpuTime()-start;
            java.lang.reflect.Field current=TunnelService.class.getDeclaredField("current");current.setAccessible(true);Object service=current.get(null);java.lang.reflect.Field checkAt=TunnelService.class.getDeclaredField("lastMemoryCheck");checkAt.setAccessible(true);long checked=checkAt.getLong(service);check(TunnelService.running,"Economy does not terminate an active VPN");check(economy?checked<at:checked>=at,"Memory sampling respects screen-off "+(economy?"economy":"legacy")+" cadence");checks.add("MEASURE idle economy="+economy+" mainAndLibboxCpuMs="+cpu+" windowMs="+(SystemClock.elapsedRealtime()-at));
            shell("input keyevent KEYCODE_WAKEUP");shell("wm dismiss-keyguard");context.startService(new Intent(context,TunnelService.class).setAction("stop"));await(()->!TunnelService.running&&!TunnelService.busy,10000);
        }close();
    }
}
