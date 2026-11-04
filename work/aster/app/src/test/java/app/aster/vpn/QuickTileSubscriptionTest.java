package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Bitmap;
import android.net.VpnService;
import android.os.*;
import android.service.quicksettings.Tile;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Synthetic account fixtures plus real SystemUI tile clicks on the emulator. */
public final class QuickTileSubscriptionTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();private MainActivity main;private ProfileStore store;private Subscription a,b;
    public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);checks.add("PASS "+label);}
    private void idle(){waitForIdleSync();try{getUiAutomation().waitForIdle(100,1200);}catch(Exception ignored){}}
    private void shell(String command)throws Exception{try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand(command);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){in.readAllBytes();}}
    private void await(java.util.function.BooleanSupplier condition)throws Exception{long until=SystemClock.elapsedRealtime()+15000;while(!condition.getAsBoolean()&&SystemClock.elapsedRealtime()<until)Thread.sleep(80);check(condition.getAsBoolean(),"async state reached");idle();}
    private AccessibilityNodeInfo node(AccessibilityNodeInfo root,String value){if(root==null)return null;if(value.contentEquals(root.getText()==null?"":root.getText())||value.contentEquals(root.getContentDescription()==null?"":root.getContentDescription()))return root;for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo hit=node(root.getChild(i),value);if(hit!=null)return hit;}return null;}
    private AccessibilityNodeInfo find(String value){AccessibilityNodeInfo result=node(getUiAutomation().getRootInActiveWindow(),value);if(result!=null)return result;for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows()){result=node(window.getRoot(),value);if(result!=null)return result;}return null;}
    private void click(String label)throws Exception{AccessibilityNodeInfo target=find(label);if(target!=null){while(!target.isClickable()&&target.getParent()!=null)target=target.getParent();check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK),"click "+label);}else{boolean[] found={false};runOnMainSync(()->{View v=UiReleaseTest.desc(main.getWindow().getDecorView(),label);if(v==null)v=UiReleaseTest.text(main.getWindow().getDecorView(),label);if(v!=null){while(!v.hasOnClickListeners()&&v.getParent() instanceof View)v=(View)v.getParent();found[0]=v.performClick();}});check(found[0],"click "+label);}idle();}
    private void capture(String name)throws Exception{Thread.sleep(400);idle();Bitmap image=getUiAutomation().takeScreenshot();if(image==null)throw new Exception("No screenshot");File folder=getTargetContext().getExternalFilesDir("qa-01110");folder.mkdirs();try(OutputStream stream=new FileOutputStream(new File(folder,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();}
    private void open(){main=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();}
    private Subscription fixture(String id,String username)throws Exception{Subscription s=new Subscription();s.id=id;s.url="https://provider.example/sub/"+id;s.name="Click&Hide Ускоритель";s.refreshHours=0;s.followProvider=false;s.expires=System.currentTimeMillis()/1000+86400*30;s.accountUpdated=System.currentTimeMillis();s.account=new JSONObject().put("username",username).put("registration",id.equals("fixture-personal")?new JSONObject().put("kind","website").put("email","personal@example.net"):new JSONObject().put("kind","telegram").put("username","family_account")).put("deviceCount",2).put("deviceLimit",5).put("expiresAt",s.expires).toString();return s;}
    @Override public void onStart(){Bundle output=new Bundle();ProfileStore.State before=null;String selected="",accountSelection="";AppSettings old=AppSettings.load(getTargetContext());boolean wasPrepared=VpnService.prepare(getTargetContext())==null;int resultCode=0;
        try{
            android.accessibilityservice.AccessibilityServiceInfo automation=getUiAutomation().getServiceInfo();automation.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;getUiAutomation().setServiceInfo(automation);shell("cmd statusbar collapse");shell("wm dismiss-keyguard");store=new ProfileStore(getTargetContext());before=store.loadState();selected=store.selected();accountSelection=getTargetContext().getSharedPreferences("aster",0).getString("accountSelection","");
            AppSettings settings=new AppSettings();settings.updateAuto=false;settings.memoryMonitor=false;settings.disconnectOnLock=false;settings.speedNotification=false;settings.ruDirect=false;settings.theme="dark";settings.save(getTargetContext());
            a=fixture("fixture-personal","Alpha");b=fixture("fixture-family","Beta");Profile p=Profile.parse("anytls://fixture-password@127.0.0.1:9#Tile-fixture").get(0);p.subscriptionId=a.id;
            ProfileStore.State state=new ProfileStore.State();state.subscriptions.add(a);state.subscriptions.add(b);state.profiles.add(p);store.replaceState(state);store.select(p.id);getTargetContext().getSharedPreferences("aster",0).edit().remove("accountSelection").commit();
            check(!SubscriptionLabels.shortId(a).equals(SubscriptionLabels.shortId(b)),"Same provider labels have distinct stable IDs");check(SubscriptionLabels.shortId(a).equals(SubscriptionLabels.shortId(Subscription.read(a.json()))),"ID survives persistence");check(!SubscriptionLabels.detail(a).contains(a.url)&&!SubscriptionLabels.detail(a).contains(a.id),"Display hides full subscription URL and identifiers");check(!SubscriptionLabels.detail(a).contains(a.host()),"Subscription details hide provider domain");Subscription domain=Subscription.read(a.json());domain.name=domain.host();check(SubscriptionLabels.title(domain).equals("Подписка"),"Fallback title never displays provider host");domain.name="VPN "+domain.host();check(!SubscriptionLabels.title(domain).contains(domain.host()),"Provider host also removed from embedded titles");JSONObject identity=new JSONObject(a.account);identity.put("registration",new JSONObject().put("kind","website").put("email","person@example.net").put("username","hidden_tg"));domain.account=identity.toString();check(SubscriptionLabels.contact(domain).equals("Почта: person@example.net")&&!SubscriptionLabels.detail(domain).contains("hidden_tg"),"Website registration displays only email");identity.put("registration",new JSONObject().put("kind","telegram").put("username","actual_telegram").put("email","hidden@example.net"));domain.account=identity.toString();check(SubscriptionLabels.contact(domain).equals("Telegram: @actual_telegram")&&!SubscriptionLabels.detail(domain).contains("hidden@example.net"),"Bot registration displays only Telegram handle");identity.put("registration",new JSONObject().put("kind","telegram"));domain.account=identity.toString();check(SubscriptionLabels.contact(domain).contains("не задано"),"Missing Telegram handle is explicit");identity.put("registration",new JSONObject().put("kind","website").put("email","invalid"));domain.account=identity.toString();check(SubscriptionLabels.contact(domain).isEmpty(),"Invalid contact not rendered as a login");check(SubscriptionLabels.account(a).equals("Alpha"),"Account name is available");check(SubscriptionLabels.clean("Family\n\u202E test",80).equals("Family test"),"Labels remove multiline and directional control characters");
            Subscription transport=new Subscription();transport.url="https://provider.example/sub/"+AccountTests.ID;JSONObject metadata=AccountTests.metadata();metadata.getJSONObject("user").put("username","Provider Account");JSONObject got=SubscriptionAccountClient.fetch(transport,ClientIdentity.get(),new AccountTests.Queue(new AccountTests.Fake(SubscriptionClient.metadataApiUrl(transport.url),200,metadata.toString())));check(got.optString("username").equals("Provider Account"),"Metadata username survives account fallback");
            transport.webUrl="https://cabinet.example/auth/magic/fixture_portal_token_12345678";JSONObject nativeAccount=SubscriptionAccountClient.fetch(transport,ClientIdentity.get(),new AccountTests.Queue(new AccountTests.Fake(SubscriptionClient.metadataApiUrl(transport.url),200,metadata.toString()),new AccountTests.Fake("https://cabinet.example/api/clickhide/v1/account",200,AccountTests.account().toString())));check(nativeAccount.optString("username").equals("Provider Account"),"Native portal preserves provider username");
            PackageManager manager=getTargetContext().getPackageManager();ServiceInfo info=manager.getServiceInfo(new ComponentName(getTargetContext(),VpnTileService.class),PackageManager.GET_META_DATA);check(info.exported&&"android.permission.BIND_QUICK_SETTINGS_TILE".equals(info.permission)&&info.metaData.getBoolean("android.service.quicksettings.ACTIVE_TILE"),"Tile is system protected and uses active mode");ActivityInfo activity=manager.getActivityInfo(new ComponentName(getTargetContext(),VpnTileActivity.class),0);check(!activity.exported,"VPN consent bridge cannot be started by another app");
            TunnelService.running=false;TunnelService.busy=false;TunnelService.error="";check(VpnTileService.tileState()==Tile.STATE_INACTIVE,"Disconnected tile inactive");TunnelService.running=true;check(VpnTileService.tileState()==Tile.STATE_ACTIVE,"Connected tile active");TunnelService.busy=true;check(VpnTileService.tileState()==Tile.STATE_UNAVAILABLE,"Busy tile avoids repeated toggles");TunnelService.running=false;TunnelService.busy=false;TunnelService.error="fixture failure";check(VpnTileService.tileStatus().equals("Ошибка подключения"),"Tile reports failure without error details");TunnelService.error="";
            open();click("Подписка");click("Выбрать подписку");String alpha="Выбрать подписку: "+a.name+" · "+SubscriptionLabels.detail(a)+" · Выбрана",beta="Выбрать подписку: "+b.name+" · "+SubscriptionLabels.detail(b);check(node(getUiAutomation().getRootInActiveWindow(),alpha)!=null&&node(getUiAutomation().getRootInActiveWindow(),beta)!=null,"Picker has two identifiable accounts and a selected mark");capture("subscriptions-picker");click(beta);check(getTargetContext().getSharedPreferences("aster",0).getString("accountSelection","").equals(b.id)&&store.selected().equals(p.id),"Account choice persists without switching VPN server");capture("subscription-selected");
            click("Переименовать подписку");AccessibilityNodeInfo input=find("Личное название подписки");check(input!=null,"Rename input accessible");Bundle text=new Bundle();text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"");check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,text),"Set personal name field");idle();click("Сохранить название");check(store.subscription(b.id).name.equals(b.name),"Empty name rejected without changing stored data");input=find("Личное название подписки");check(input!=null,"Rename input remains available after validation");text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Семья");check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,text),"Set personal name field");idle();click("Сохранить название");check(store.subscription(b.id).name.equals("Семья")&&!store.subscription(b.id).providerName,"Custom name saved separately from provider naming");
            SubscriptionClient.Result refreshed=new SubscriptionClient.Result(Arrays.asList(Profile.parse("anytls://fixture-family@127.0.0.1:10#Family-fixture").get(0)));refreshed.title="Provider renamed";store.completeSubscription(b.id,b.requestKey(),refreshed,System.currentTimeMillis());check(store.subscription(b.id).name.equals("Семья"),"Server refresh does not overwrite personal name");
            runOnMainSync(main::finish);main=null;idle();open();click("Подписка");check(UiReleaseTest.text(main.getWindow().getDecorView(),"Семья  ⌄")!=null,"Account selection and custom label survive full Activity restart");capture("subscription-family");
            checks.addAll(AccountTests.run(getTargetContext()));
            shell("cmd appops set app.aster.vpn ACTIVATE_VPN allow");check(VpnService.prepare(getTargetContext())==null,"Emulator fixture has VPN permission");shell("cmd statusbar add-tile app.aster.vpn/.VpnTileService");Thread.sleep(800);shell("cmd statusbar expand-settings");Thread.sleep(600);shell("cmd statusbar click-tile app.aster.vpn/.VpnTileService");await(()->TunnelService.running&&!TunnelService.busy);check(TunnelService.activeProfileId.equals(p.id),"SystemUI tile starts the selected VPN");capture("tile-connected");shell("cmd statusbar click-tile app.aster.vpn/.VpnTileService");await(()->!TunnelService.running&&!TunnelService.busy);check(TunnelService.elapsedSeconds()==0,"SystemUI tile stops VPN and resets timer");
            shell("cmd statusbar collapse");click("Настройки");check(UiReleaseTest.desc(main.getWindow().getDecorView(),"Плитка в шторке")!=null,"Settings exposes tile installation");
            verifyTileHold();
            click("Настройки");click("Плитка в шторке");Thread.sleep(300);
            shell("cmd appops set app.aster.vpn ACTIVATE_VPN deny");ActivityMonitor consentMonitor=addMonitor(VpnTileActivity.class.getName(),null,false);shell("cmd statusbar expand-settings");Thread.sleep(500);shell("cmd statusbar click-tile app.aster.vpn/.VpnTileService");Activity consent=waitForMonitorWithTimeout(consentMonitor,5000);removeMonitor(consentMonitor);check(consent!=null&&!TunnelService.running&&VpnService.prepare(getTargetContext())!=null,"First tile use opens Android consent without starting a tunnel");capture("tile-consent");shell("input keyevent KEYCODE_BACK");await(()->consent.isFinishing()||consent.isDestroyed());check(!TunnelService.running&&!TunnelService.busy,"Cancelling system VPN consent leaves VPN off");
            store.replaceState(new ProfileStore.State());shell("cmd statusbar expand-settings");Thread.sleep(500);shell("cmd statusbar click-tile app.aster.vpn/.VpnTileService");Thread.sleep(700);idle();check(!TunnelService.running&&!TunnelService.busy,"Empty profile store cannot start VPN from tile");
            output.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" tile/subscription checks\n");resultCode=-1;
        }catch(Throwable failure){try{capture("failure");}catch(Exception ignored){}output.putString("stream",String.join("\n",checks)+"\nFAILED "+failure+"\n");}
        finally{try{shell("cmd statusbar collapse");shell("cmd statusbar remove-tile app.aster.vpn/.VpnTileService");shell("cmd appops set app.aster.vpn ACTIVATE_VPN "+(wasPrepared?"allow":"default"));}catch(Exception ignored){}getTargetContext().stopService(new Intent(getTargetContext(),TunnelService.class));if(main!=null)runOnMainSync(main::finish);try{if(before!=null)store.replaceState(before);store.select(selected);getTargetContext().getSharedPreferences("aster",0).edit().putString("accountSelection",accountSelection).commit();old.save(getTargetContext());}catch(Exception ignored){}}
        finish(resultCode,output);
    }
    private void verifyTileHold() throws Exception {
        shell("cmd statusbar expand-settings");
        Thread.sleep(650);
        android.util.DisplayMetrics metrics = getTargetContext().getResources().getDisplayMetrics();
        for (int page=0;page<4;page++) {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            AccessibilityNodeInfo tile = root != null && "com.android.systemui".contentEquals(root.getPackageName())
                    ? quickSettingsTile(root) : null;
            if (tile != null) {
                android.graphics.Rect bounds = new android.graphics.Rect();
                tile.getBoundsInScreen(bounds);
                int x=bounds.centerX(), y=bounds.centerY();
                shell("input swipe "+x+" "+y+" "+x+" "+y+" 800");
                await(()->{
                    AccessibilityNodeInfo screen=getUiAutomation().getRootInActiveWindow();
                    return screen!=null && getTargetContext().getPackageName().contentEquals(screen.getPackageName())
                            && node(screen,"ClickHide")!=null;
                });
                check(!TunnelService.running,"Holding the SystemUI tile opens ClickHide Home without toggling VPN");
                return;
            }
            int y = metrics.heightPixels / 3;
            shell("input swipe "+(metrics.widthPixels*8/10)+" "+y+" "+(metrics.widthPixels*2/10)+" "+y+" 350");
            Thread.sleep(500);
        }
        throw new Exception("ClickHide tile not found in expanded SystemUI");
    }
    private AccessibilityNodeInfo quickSettingsTile(AccessibilityNodeInfo root) {
        if (root == null) return null;
        CharSequence description = root.getContentDescription();
        if (description != null && description.toString().startsWith("ClickHide · ")) return root;
        if ("ClickHide".contentEquals(root.getText()==null?"":root.getText())) return root;
        for (int i=0;i<root.getChildCount();i++) {
            AccessibilityNodeInfo hit = quickSettingsTile(root.getChild(i));
            if (hit != null) return hit;
        }
        return null;
    }
}
