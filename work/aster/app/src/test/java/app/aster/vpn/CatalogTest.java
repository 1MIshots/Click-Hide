package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.content.pm.ApplicationInfo;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Real encrypted storage, refresh/backup boundaries and search focus regression. */
public final class CatalogTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();private Activity screen;private String stage="normal";
    public void onCreate(Bundle args){super.onCreate(args);if(args!=null)stage=args.getString("stage","normal");start();}
    private void check(boolean ok,String title)throws Exception{if(!ok)throw new Exception(title);checks.add("PASS "+title);}
    private void idle(){waitForIdleSync();try{getUiAutomation().waitForIdle(60,800);}catch(Exception ignored){}}
    private void click(String label)throws Exception{View found=UiReleaseTest.desc(screen.getWindow().getDecorView(),label);if(found==null)found=UiReleaseTest.text(screen.getWindow().getDecorView(),label);check(found!=null,"Action exists: "+label);View target=found;runOnMainSync(target::performClick);idle();}
    private void close(){if(screen!=null&&!screen.isDestroyed())runOnMainSync(screen::finish);screen=null;idle();}
    private void capture(String name)throws Exception{idle();Thread.sleep(180);Bitmap bitmap=getUiAutomation().takeScreenshot();File dir=getTargetContext().getExternalFilesDir("qa-01119");dir.mkdirs();try(OutputStream out=new FileOutputStream(new File(dir,stage+"-"+name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
    private Profile node(String name,String protocol,int port)throws Exception{return Profile.parse(protocol+"://fixture@127.0.0.1:"+port+"#"+android.net.Uri.encode(name)).get(0);}
    private View desc(String name){return UiReleaseTest.desc(screen.getWindow().getDecorView(),name);}
    private TextView text(String name){return UiReleaseTest.text(screen.getWindow().getDecorView(),name);}
    private SwipePingRow swipe(String name,boolean right)throws Exception{
        Thread.sleep(220);View row=desc("Выбрать сервер: "+name);check(row!=null,"Swipe row exists: "+name);ScrollView scroll=findScroll(screen.getWindow().getDecorView());runOnMainSync(()->{android.graphics.Rect bounds=new android.graphics.Rect(0,0,row.getWidth(),row.getHeight());row.requestRectangleOnScreen(bounds,true);});idle();int[] position=new int[2];runOnMainSync(()->row.getLocationOnScreen(position));float startX=position[0]+row.getWidth()*.50f,endX=startX+(right?1:-1)*Ui.dp(screen,110),y=position[1]+row.getHeight()*.5f;long down=SystemClock.uptimeMillis();for(int i=0;i<=12;i++){MotionEvent event=MotionEvent.obtain(down,down+i*16,i==0?MotionEvent.ACTION_DOWN:i==12?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,startX+(endX-startX)*i/12,y,0);sendPointerSync(event);event.recycle();}idle();Thread.sleep(220);return (SwipePingRow)row.getParent();
    }
    private android.view.accessibility.AccessibilityNodeInfo dialogText(String label){android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();if(root==null)return null;for(android.view.accessibility.AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label))if(label.equalsIgnoreCase(node.getText()==null?"":node.getText().toString()))return node;return null;}
    private boolean menuContains(android.view.accessibility.AccessibilityNodeInfo node,String value){if(node.getText()!=null&&node.getText().toString().contains(value)||node.getContentDescription()!=null&&node.getContentDescription().toString().contains(value))return true;for(int i=0;i<node.getChildCount();i++){android.view.accessibility.AccessibilityNodeInfo child=node.getChild(i);if(child!=null&&menuContains(child,value))return true;}return false;}
    private void tapDialogButton(String label)throws Exception{android.view.accessibility.AccessibilityNodeInfo node=dialogText(label);check(node!=null,"Dialog action exists: "+label);node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);idle();}
    private static ScrollView findScroll(View view){if(view instanceof ScrollView)return (ScrollView)view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){ScrollView found=findScroll(((ViewGroup)view).getChildAt(i));if(found!=null)return found;}return null;}
    private void cachedConnect(Context context, Subscription sub, Profile selected) throws Exception {
        ConnectivityManager network=context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities active=network.getNetworkCapabilities(network.getActiveNetwork());
        boolean wifi=stage.equals("cached-connect-wifi");
        check(active!=null&&(wifi?active.hasTransport(NetworkCapabilities.TRANSPORT_WIFI):active.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
                &&SubscriptionUpdater.canAutoRefresh(context)==wifi,"Fixture selected the intended Wi-Fi or cellular network");
        check(!SubscriptionUpdater.eligible(sub,Collections.singletonList(selected),false)
                &&SubscriptionUpdater.eligible(sub,Collections.singletonList(selected),true)
                &&SubscriptionUpdater.eligible(sub,Collections.emptyList(),false),
                "Only an uncached subscription is eligible for automatic refresh before connection");
        ProfileStore store=new ProfileStore(context);
        AppSettings settings=AppSettings.load(context);
        settings.tunnelMode="tun";
        settings.updateOnLaunch=true;
        settings.backgroundUpdates=true;
        settings.save(context);
        sub.refreshHours=1;
        store.putSubscription(sub);
        screen=startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        idle();
        check(store.subscription(sub.id).lastAttempt==0&&!SubscriptionRefresh.running(sub.id),
                "Opening the app with a cached key does not start an overdue subscription download");

        CountDownLatch requested=new CountDownLatch(1),release=new CountDownLatch(1);
        CompletableFuture<SubscriptionRefresh.Outcome> stalled=SubscriptionRefresh.start(context,sub,(url,agent)->{
            requested.countDown();
            release.await(15,TimeUnit.SECONDS);
            throw new SubscriptionClient.DownloadProblem("Synthetic subscription timeout");
        });
        try {
            check(requested.await(3,TimeUnit.SECONDS),"Subscription transport is waiting for a response");
            click("Включить VPN");
            long limit=SystemClock.elapsedRealtime()+4000;
            while(!TunnelService.running&&SystemClock.elapsedRealtime()<limit)Thread.sleep(40);
            check(TunnelService.running&&selected.id.equals(TunnelService.activeProfileId)&&!stalled.isDone(),
                    "Connect starts VPN with the selected cached key before the subscription request completes");
        } finally {
            release.countDown();
            stalled.get(5,TimeUnit.SECONDS);
            if(TunnelService.running||TunnelService.busy)context.startService(new Intent(context,TunnelService.class).setAction("stop"));
            long limit=SystemClock.elapsedRealtime()+4000;
            while((TunnelService.running||TunnelService.busy)&&SystemClock.elapsedRealtime()<limit)Thread.sleep(40);
        }
    }
    @Override public void onStart(){Context context=getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.State before=null;AppSettings old=AppSettings.load(context);String selected=store.selected();android.content.SharedPreferences prefs=context.getSharedPreferences("aster",0);String oldSort=prefs.getString("catalogSort","default");boolean oldFilter=prefs.getBoolean("catalogFavorites",false);Bundle output=new Bundle();int code=0;
        try{before=store.loadState();AppSettings settings=new AppSettings();settings.updateAuto=false;settings.backgroundUpdates=false;settings.updateOnLaunch=false;settings.subscriptionReminders=false;settings.disconnectOnLock=false;settings.memoryMonitor=false;settings.appMode="off";settings.connectionPosition="bottom";settings.save(context);prefs.edit().putString("catalogSort","default").putBoolean("catalogFavorites",true).commit();
            Subscription sub=new Subscription();sub.name="Северный провайдер";sub.url="https://example.invalid/sub/catalog";sub.webUrl="https://www.click-hide.ru/auth/magic/synthetic-personal-token-1?from=app";sub.refreshHours=0;sub.followProvider=false;sub.accountAttempt=System.currentTimeMillis();sub.providerName=false;Profile alpha=node("Латвия / Основной","anytls",9),beta=node("[LTE] Германия / Резерв","trojan",10),gamma=node("Финляндия / Игры","anytls",11),delta=node("Нидерланды / Видео","trojan",12);List<Profile> nodes=Arrays.asList(alpha,beta,gamma,delta);ProfileStore.State state=new ProfileStore.State();state.subscriptions.add(sub);for(Profile p:nodes){p.subscriptionId=sub.id;state.profiles.add(p);}store.replaceState(state);store.select(beta.id);
            {
        ApplicationInfo max=new ApplicationInfo();max.packageName="ru.oneme.app";max.uid=2001;
        ApplicationInfo custom=new ApplicationInfo();custom.packageName="test.manual";custom.uid=2001;
        ApplicationInfo maps=new ApplicationInfo();maps.packageName="ru.yandex.yandexmaps";maps.uid=2002;
        List<ApplicationInfo> installed=Arrays.asList(max,custom,maps);
        check(AppRouting.automaticDirect(installed,Collections.emptySet()).equals(new HashSet<>(Arrays.asList(max.packageName,maps.packageName)))
                &&AppRouting.automaticDirect(installed,Collections.singleton(custom.packageName)).equals(Collections.singleton(maps.packageName)),
                "Automatic direct applies only to installed known apps and yields to a manual VPN UID");

        List<ApplicationInfo> added=new ArrayList<>();
        String[] packages={"ru.beru.android","ru.foodfox.client","ru.sbcs.store","ru.pyaterochka.app.browser",
                "ru.tander.magnit","com.icemobile.lenta.prod","com.apegroup.mcdonaldsrussia","com.vk.vkvideo",
                "com.uma.musicvk","ru.rutube.app","ru.ok.android","ru.zen.android","ru.kinopoisk",
                "ru.ivi.client","ru.more.play","com.sdkit.search.app","ru.mts.mymts","ru.megafon.mlk",
                "ru.beeline.services","ru.tele2.mytele2","com.dartit.RTcabinet","ru.yota.android",
                "ru.filit.motiv.app","ru.sber.telecom","ru.megamarket.marketplace","ru.goods.marketplace",
                "com.logistic.sdek","ru.vkusvill","ru.myauchan.droid","ru.perekrestok.app",
                "ru.burgerking","ru.dodopizza.app","ru.gosuslugi.goskey"};
        for(int i=0;i<packages.length;i++){
            ApplicationInfo app=new ApplicationInfo();app.packageName=packages[i];app.uid=3000+i;added.add(app);
        }
        ApplicationInfo unrelated=new ApplicationInfo();unrelated.packageName="test.not.automatic";unrelated.uid=5000;
        added.add(unrelated);
        check(AppRouting.automaticDirect(added,Collections.emptySet()).equals(new HashSet<>(Arrays.asList(packages))),
                "All requested installed applications use the direct default while unrelated apps stay unchanged");
        Set<String> manual=Collections.singleton("ru.gosuslugi.goskey");
        Set<String> routed=AppRouting.automaticDirect(added,manual);
        check(!routed.contains("ru.gosuslugi.goskey")&&routed.size()==packages.length-1,
                "Explicit VPN choice overrides the extended direct defaults");
        check(AppRouting.automaticDirect(Collections.emptyList(),Collections.emptySet()).isEmpty(),
                "Absent applications are never added to the effective route");
            }
            if(stage.equals("recovery")){
                Profile first=node("Основной","anytls",31),second=node("Основной","anytls",32),third=node("Основной","anytls",33);
                store.completeSubscription(sub.id,sub.requestKey(),new SubscriptionClient.Result(Arrays.asList(first)),10);
                Profile original=store.load().get(0);
                Set<String> tried=new HashSet<>();
                tried.add(SubscriptionSync.identity(first));
                store.completeSubscription(sub.id,sub.requestKey(),new SubscriptionClient.Result(Arrays.asList(second)),20);
                Profile candidate=SubscriptionRecovery.candidate(store.loadState(),original,tried);
                check(SubscriptionSync.identity(candidate).equals(SubscriptionSync.identity(second)),"A changed second config is eligible after the first fails");
                tried.add(SubscriptionSync.identity(second));
                check(SubscriptionRecovery.candidate(store.loadState(),original,tried)==null,"Unchanged failing config is not tried again");
                store.completeSubscription(sub.id,sub.requestKey(),new SubscriptionClient.Result(Arrays.asList(third)),30);
                check(SubscriptionSync.identity(SubscriptionRecovery.candidate(store.loadState(),original,tried)).equals(SubscriptionSync.identity(third)),"Two failed versions allow a later working config");
                store.rememberWorking(original);
                check(store.loadState().lastWorking.get(sub.id).id.equals(original.id),"Verified old key survives encryption and refresh");
                tried.clear();tried.add(SubscriptionSync.identity(third));
                check(SubscriptionRecovery.candidate(store.loadState(),original,tried).id.equals(original.id),"Failed replacement falls back to the last verified config");
                store.completeSubscription(sub.id,sub.requestKey(),new SubscriptionClient.Result(Arrays.asList(second)),40);
                check(SubscriptionSync.identity(SubscriptionRecovery.candidate(store.loadState(),original,tried)).equals(SubscriptionSync.identity(second)),"Fallback preserves eligibility of a newer config");
                String refreshToken="denied";
                store.beginRefresh(sub.id,sub.requestKey(),refreshToken,41);
                store.failRefresh(sub.id,sub.requestKey(),refreshToken,"denied",42,true);
                check(!store.loadState().lastWorking.containsKey(sub.id),"Definitive authorization failure clears the recovery key");
            }else if(stage.equals("cached-connect")||stage.equals("cached-connect-wifi"))cachedConnect(context,sub,beta);
            else {
            Profile renamed=node("Латвия / Основной сервер подписки","anytls",9);List<Profile> refreshed=SubscriptionSync.merge(store.load(),sub,Arrays.asList(gamma,renamed,beta,delta));Profile kept=refreshed.stream().filter(p->p.id.equals(alpha.id)).findFirst().orElse(null);check(kept!=null&&kept.name.equals(renamed.name),"Provider reorder and rename preserve stable identity");
            Profile changed=node("Латвия / Новый адрес","anytls",90);List<Profile> changedMerge=SubscriptionSync.merge(store.load(),sub,Arrays.asList(changed));check(!changedMerge.get(0).id.equals(alpha.id),"Changed endpoint receives a new identity");
            SubscriptionClient.Result catalogResult=new SubscriptionClient.Result(Arrays.asList(gamma,renamed,beta,delta));
            catalogResult.webUrl=sub.webUrl;
            store.completeSubscription(sub.id,sub.requestKey(),catalogResult,1);store.failSubscription(sub.id,sub.requestKey(),"Synthetic refresh failure",2);check(store.load().stream().anyMatch(p->p.id.equals(alpha.id)),"Failed refresh keeps cached servers");
            Profile custom=node("Свой сервер","anytls",14);store.addCustom(Arrays.asList(custom));Profile edit=node("Свой изменённый","anytls",15);edit.id=custom.id;java.lang.reflect.Field generation=ProviderPings.class.getDeclaredField("generation");generation.setAccessible(true);long obsoleteToken=generation.getLong(null);java.lang.reflect.Method record=ProviderPings.class.getDeclaredMethod("record",String.class,long.class,long.class);record.setAccessible(true);store.editCustom(custom.id,edit);record.invoke(null,custom.id,1L,obsoleteToken);check(!ProviderPings.snapshot(settings).containsKey(custom.id),"An obsolete automatic probe cannot repopulate latency after a custom profile edit");check(store.load().stream().anyMatch(p->p.id.equals(custom.id)&&p.name.equals(edit.name)),"Manual editing retains the same server identity");store.removeProfile(custom.id);
            char[] password="catalog-test-password".toCharArray();BackupCodec.Restored restored=BackupCodec.inspect(BackupCodec.export(context,password),password);check(restored.state.profiles.stream().anyMatch(p->p.id.equals(alpha.id)),"Encrypted portable backup includes cached servers");BackupCodec.Restored settingsOnly=BackupCodec.inspect(BackupCodec.export(context,password,false,true),password);check(!settingsOnly.restoreState&&settingsOnly.state.profiles.isEmpty(),"Settings-only backups carry no servers");Arrays.fill(password,'\0');
            List<Profile> stored=store.load();Map<String,Long> values=new HashMap<>();values.put(alpha.id,21L);values.put(beta.id,-1L);values.put(gamma.id,5L);values.put(delta.id,-2L);List<Profile> sorted=ServerCatalog.select(stored,Arrays.asList(sub),"","latency",values);check(sorted.get(0).id.equals(gamma.id)&&sorted.get(1).id.equals(alpha.id),"Latency order ranks successful measurements first");check(sorted.get(2).id.equals(beta.id)&&sorted.get(3).id.equals(delta.id),"Unavailable and pending measurements retain provider order after successes");values.put(alpha.id,5L);check(ServerCatalog.select(stored,Arrays.asList(sub),"","latency",values).get(0).id.equals(gamma.id),"Equal latency values retain stable provider order");
            check(ServerCatalog.select(stored,Arrays.asList(sub),"СЕВЕРНЫЙ anytls латвия","default",values).size()==1,"Search matches all words across name, protocol and provider without case sensitivity");check(ServerCatalog.select(stored,Arrays.asList(sub),"does-not-exist","default",values).isEmpty(),"Unknown query returns no result");check(ServerCatalog.select(stored,Arrays.asList(sub),"","default",values).get(0).id.equals(gamma.id),"Default order matches provider order");check(stored.get(0).id.equals(gamma.id),"Sorting leaves stored provider order untouched");
            settings.ruDirect=false;check(ServerCatalog.overview(settings).contains("по умолчанию: VPN"),"Connection overview describes default routing without promising every flow uses VPN");settings.tunnelMode="proxy";check(ServerCatalog.overview(settings).contains("приложения настраиваются отдельно"),"Proxy-only overview does not imply a system-wide VPN");
            store.completeSubscription(sub.id,sub.requestKey(),catalogResult,System.currentTimeMillis());
            screen=startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));idle();check(desc("Группа: Все серверы  ▾")==null&&text(beta.name)!=null,"LTE label remains text in the flat server list");check(desc("Поиск серверов")==null&&screen.findViewById(0x07001117)==null,"Home has no search field");check(desc("Настройки подключения: "+ServerCatalog.overview(settings))==null,"Home has no connection settings summary");check(desc("Избранные серверы")==null&&desc("В избранное: "+renamed.name)==null&&desc("Выбрать сервер: "+beta.name)!=null,"An older saved Favorites filter cannot hide any servers");check(desc("Сортировка серверов")==null&&text("Серверы")==null,"Home has no servers heading or sort button, so the list starts higher");check(text("Отключено")!=null&&text("Отключено").getLayout()!=null&&text("Отключено").getLayout().getEllipsisCount(0)==0,"Connection state stays fully readable at the current width and text scale");capture("home");
            click("Действия с подпиской "+SubscriptionLabels.title(sub));check(dialogText("Обновить серверы")!=null&&dialogText("Удалить подписку")!=null,"Home menu retains refresh and local subscription removal");check(dialogText("Настройки подписки")==null,"Home menu cannot open the existing subscription URL editor");
            android.view.accessibility.AccessibilityNodeInfo menuRoot=getUiAutomation().getRootInActiveWindow();check(menuRoot!=null&&!menuContains(menuRoot,"example.invalid")&&!menuContains(menuRoot,sub.url),"Home menu accessibility exposes neither subscription host nor URL");capture("subscription-menu");
            tapDialogButton("Удалить подписку");check(dialogText("Удалить подписку?")!=null&&dialogText("Настройки подписки")==null,"Second menu item opens deletion confirmation, never a URL editor");
            getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);idle();check(store.loadState().subscriptions.size()==1&&store.load().size()==4,"Cancel from the subscription menu preserves the subscription and its keys");

            TextView keyName=text(renamed.name);check(keyName!=null&&keyName.getAutoSizeTextType()==TextView.AUTO_SIZE_TEXT_TYPE_NONE&&keyName.getMaxLines()==2,"Key names keep their readable font and may wrap to two lines");
            check(keyName.getWidth()>Ui.dp(screen,140),"Key names use the space formerly reserved for the side ping column");
            check(keyName.getLayout()!=null&&keyName.getLayout().getEllipsisCount(keyName.getLineCount()-1)==0,"Long subscription key name remains fully readable at the current font scale");
            View firstRow=desc("Выбрать сервер: "+gamma.name);int[] rowAt=new int[2],dockAt=new int[2];firstRow.getLocationOnScreen(rowAt);desc("Включить VPN").getLocationOnScreen(dockAt);check(rowAt[1]+firstRow.getHeight()<dockAt[1],"At least the first full key is visible above the fixed connection control without scrolling");


            SwipePingRow swiped=swipe(gamma.name,true);check(desc("Пинг сервера: "+gamma.name).getVisibility()==View.VISIBLE&&desc("Удалить сервер: "+gamma.name).getVisibility()!=View.VISIBLE,"A real right swipe reveals only ping");check(store.selected().equals(beta.id),"Horizontal swipe does not select its row");capture("swipe-ping");runOnMainSync(()->swiped.reveal(false));idle();Thread.sleep(220);swipe(gamma.name,false);check(desc("Удалить сервер: "+gamma.name).getVisibility()==View.VISIBLE&&desc("Пинг сервера: "+gamma.name).getVisibility()!=View.VISIBLE,"A real left swipe reveals only local deletion");capture("swipe-delete");click("Удалить сервер: "+gamma.name);check(dialogText("Удалить с этого устройства?")!=null,"Deletion always opens a local confirmation");getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);idle();check(store.load().size()==4&&store.selected().equals(beta.id),"Cancelling deletion leaves cached keys and selection intact");swipe(gamma.name,false);click("Удалить сервер: "+gamma.name);tapDialogButton("Удалить");check(store.load().size()==3&&store.loadState().subscriptions.size()==1&&store.selected().equals(beta.id),"Confirmed swipe deletes only that cached key, keeps subscription and another selected key");

            click("Выбрать сервер: "+renamed.name);check(store.selected().equals(alpha.id),"A single row tap selects its subscription key");click("Выбрать сервер: "+beta.name);check(store.selected().equals(beta.id),"A single tap switches back without opening extra UI");
            ActivityMonitor monitor=addMonitor(MainActivity.class.getName(),null,false);runOnMainSync(screen::recreate);screen=waitForMonitorWithTimeout(monitor,7000);removeMonitor(monitor);idle();check(screen!=null&&desc("Поиск серверов")==null&&desc("Выбрать сервер: "+beta.name)!=null,"Activity recreation keeps keys accessible without restoring obsolete search");
            check(desc("Подписка")==null&&desc("Главная")!=null&&desc("Настройки")!=null,"Navigation has only Home and Settings");
            check(text(AppInfo.DISPLAY_NAME)!=null&&text("Бот")!=null&&text("Поддержка")!=null&&text("Сайт")!=null,"Direct home displays Click and the three service links");
            for(String label:Arrays.asList("Бот","Поддержка","Сайт")){
                TextView control=(TextView)desc(label);
                check(control.getLayout()!=null&&control.getLayout().getLineWidth(0)
                                <=control.getWidth()-control.getCompoundPaddingLeft()-control.getCompoundPaddingRight()+1,
                        "Button label is fully visible: "+label);
            }
            final String[] opened={null};
            ActivityMonitor websiteMonitor=new ActivityMonitor(){
                @Override public ActivityResult onStartActivity(Intent intent){
                    if(Intent.ACTION_VIEW.equals(intent.getAction())){
                        opened[0]=intent.getDataString();
                        return new ActivityResult(Activity.RESULT_CANCELED,null);
                    }
                    return null;
                }
            };
            addMonitor(websiteMonitor);
            try{
                click("Сайт");
                check(sub.webUrl.equals(opened[0]),"Website opens the exact subscription HTTPS URL with its magic token and query");
                View website=desc("Сайт");
                View subscriptionBox=screen.getWindow().getDecorView().findViewWithTag("home-subscription:"+sub.id);
                View ancestor=website;
                while(ancestor!=null&&ancestor!=subscriptionBox)ancestor=ancestor.getParent() instanceof View?(View)ancestor.getParent():null;
                check(ancestor==subscriptionBox&&website.getHeight()<=Ui.dp(screen,40)&&website.isClickable(),
                        "Compact site action belongs to its subscription card");
            }finally{removeMonitor(websiteMonitor);}
            close();TunnelService.busy=true;boolean blocked=false;try{store.removeLocalProfile(beta.id);}catch(Exception expected){blocked=true;}finally{TunnelService.busy=false;}check(blocked&&store.load().size()==3,"Local deletion refuses a busy VPN transition without touching keys");store.removeLocalProfile(beta.id);check(!store.selected().equals(beta.id)&&store.load().stream().anyMatch(p->p.id.equals(store.selected())),"Deleting the selected disconnected key chooses an existing fallback");store.deleteSubscription(sub.id);check(store.load().isEmpty(),"Deleting a subscription removes its cached servers");
            }
            output.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" catalog checks\n");code=-1;
        }catch(Throwable failure){StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));try{capture("failure");}catch(Exception ignored){}output.putString("stream",String.join("\n",checks)+"\nFAILED "+trace);}
        finally{close();try{if(before!=null)store.replaceState(before);store.select(selected);old.save(context);prefs.edit().putString("catalogSort",oldSort).putBoolean("catalogFavorites",oldFilter).commit();}catch(Exception ignored){}}
        finish(code,output);
    }
}
