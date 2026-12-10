package app.aster.vpn;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/** Keeps one foreground recovery request alive across Activity recreation. */
final class SubscriptionRecovery {
    private static final long[] PAUSES={30000,60000,120000,300000};
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService probes=ResourceExecutors.fixed(1,"subscription-recovery");
    private static final Set<String> tried=new HashSet<>();
    private static MainActivity foreground;
    private static Context app;
    private static Profile original;
    private static Future<?> checking;
    private static Network network;
    private static boolean fetching,failed,awaitingStart,workingFallback;
    private static int generation,step;
    private static long nextCheck;
    private static String status="";
    private static Profile lastActive;
    private static final Runnable retry=()->refresh(true);
    private static final Runnable health=()->{if(foreground!=null&&TunnelService.running&&lastActive!=null)check(lastActive,true);};
    private static final ConnectivityManager.NetworkCallback networks=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network available){main.post(()->{
            if(foreground==null)return;
            boolean changed=network!=null&&!network.equals(available);
            network=available;
            if(changed&&failed&&!fetching&&!awaitingStart&&original!=null){
                tried.clear();
                main.removeCallbacks(retry);
                refresh(true);
            }
        });}
    };

    static void visible(MainActivity activity,boolean visible){
        ConnectivityManager manager=activity.getSystemService(ConnectivityManager.class);
        if(visible){
            if(foreground==null&&manager!=null)try{
                network=manager.getActiveNetwork();
                manager.registerDefaultNetworkCallback(networks);
            }catch(RuntimeException ignored){}
            foreground=activity;
            if(failed)schedule();
            if(lastActive!=null&&TunnelService.running&&checking==null)scheduleHealth();
        }else if(foreground==activity){
            foreground=null;
            main.removeCallbacks(retry);
            main.removeCallbacks(health);
            if(manager!=null)try{manager.unregisterNetworkCallback(networks);}catch(RuntimeException ignored){}
        }
    }

    static String status(){return status;}
    static boolean pending(){return failed&&original!=null;}
    static boolean usable(Subscription sub){return sub.expires<=0||sub.expires>System.currentTimeMillis()/1000;}
    static void cancel(){
        generation++;
        if(checking!=null)checking.cancel(true);
        checking=null;
        main.removeCallbacks(retry);
        main.removeCallbacks(health);
        original=null;lastActive=null;tried.clear();step=0;fetching=false;failed=false;awaitingStart=false;workingFallback=false;nextCheck=0;
        show("");
    }

    static void starting(Context context,Profile profile){
        app=context.getApplicationContext();
        if(original!=null)return;
        if(profile==null||profile.subscriptionId.isEmpty())return;
        original=profile;
        tagTried(profile);
        refresh(false);
    }

    static void connected(Profile profile){
        if(original==null||!original.subscriptionId.equals(profile.subscriptionId))return;
        awaitingStart=false;
        lastActive=profile;
        check(profile,true);
    }

    static void connectionFailed(){
        awaitingStart=false;
        lastActive=null;
        workingFallback=false;
        if(original!=null)recover();
    }

    private static void recover(){
        if(original==null)return;
        workingFallback=false;
        if(!failed){
            failed=true;
            nextCheck=System.currentTimeMillis();
            show("Связь недоступна · проверяем подписку");
            refresh(true);
        }
        checkNext();
        schedule();
    }

    private static void refresh(boolean emergency){
        if(original==null||foreground==null||fetching||awaitingStart||!StoreConsent.allowed(app))return;
        try{
            ProfileStore.State state=new ProfileStore(app).loadState();
            Subscription sub=subscription(state,original.subscriptionId);
            AppSettings settings=AppSettings.load(app);
            if(sub==null){cancel();return;}
            if(!settings.backgroundUpdates||sub.refreshHours<=0){
                if(emergency)show("Связь недоступна · обновите подписку вручную");
                return;
            }
            if(!emergency&&(!settings.updateOnLaunch||System.currentTimeMillis()-sub.lastAttempt<60000))return;
            fetching=true;
            int token=generation;
            SubscriptionRefresh.start(app,sub,(url,agent)->SubscriptionClient.fetchRecovery(app,url,agent)).thenAccept(outcome->main.post(()->{
                if(token!=generation)return;
                fetching=false;
                if(outcome.denied){cancel();show("Проверьте доступ к подписке");return;}
                if(!failed)return;
                checkNext();
                long delay=step<PAUSES.length?PAUSES[step++]:sub.refreshHours*3600000L;
                nextCheck=System.currentTimeMillis()+delay;
                show(workingFallback?"Подключено по сохранённому ключу · подписка проверяется":"Связь недоступна · повторим проверку подписки");
                schedule();
            }));
        }catch(Exception unavailable){show("Связь недоступна · проверьте подписку");}
    }

    private static void schedule(){
        main.removeCallbacks(retry);
        if(original!=null&&foreground!=null&&failed&&!fetching&&!awaitingStart&&nextCheck>0)
            main.postDelayed(retry,Math.max(1000,nextCheck-System.currentTimeMillis()));
    }

    private static void scheduleHealth(){
        main.removeCallbacks(health);
        if(foreground!=null)main.postDelayed(health,90000);
    }

    private static Subscription subscription(ProfileStore.State state,String id){
        for(Subscription sub:state.subscriptions)if(sub.id.equals(id))return sub;
        return null;
    }

    static Profile candidate(ProfileStore.State state,Profile original,Set<String> tried)throws Exception{
        Subscription sub=subscription(state,original.subscriptionId);
        if(sub==null||!sub.url.equals(original.source)||!usable(sub))return null;
        Profile first=null;
        for(Profile profile:state.profiles){
            if(!profile.subscriptionId.equals(sub.id)||!sub.url.equals(profile.source))continue;
            if(profile.id.equals(original.id)||profile.name.equals(original.name)){first=profile;break;}
            if(first==null)first=profile;
        }
        if(first!=null&&!tried.contains(SubscriptionSync.identity(first)))return first;
        Profile fallback=state.lastWorking.get(sub.id);
        if(fallback!=null&&!tried.contains(SubscriptionSync.identity(fallback)))return fallback;
        return null;
    }

    private static void tagTried(Profile profile){
        try{tried.add(SubscriptionSync.identity(profile));}catch(Exception ignored){}
    }

    private static void checkNext(){
        if(original==null||foreground==null||!failed||checking!=null||awaitingStart||workingFallback)return;
        try{
            Profile profile=candidate(new ProfileStore(app).loadState(),original,tried);
            if(profile!=null)check(profile,false);
        }catch(Exception ignored){}
    }

    private static void check(Profile profile,boolean active){
        if(checking!=null)checking.cancel(true);
        tagTried(profile);
        int token=generation;
        checking=probes.submit(()->{
            boolean works=false;
            try{
                AppSettings settings=AppSettings.load(app);
                settings.pingMethod="head";
                settings.pingRounds=1;
                settings.proxyPingTimeout=5000;
                works=HttpProbeClient.measure(app,profile,settings,12000)>0;
            }catch(Exception ignored){}
            boolean reachable=works;
            main.post(()->{
                if(token!=generation)return;
                checking=null;
                if(!reachable){
                    if(active)recover();
                    else schedule();
                    return;
                }
                if(active){
                    try{
                        ProfileStore store=new ProfileStore(app);
                        store.rememberWorking(profile);
                        if(failed)workingFallback=store.load().stream().noneMatch(p->p.id.equals(profile.id));
                    }catch(Exception ignored){}
                    if(workingFallback){
                        show("Подключено по сохранённому ключу · подписка проверяется");
                        schedule();
                    }else{
                        failed=false;step=0;nextCheck=0;
                        main.removeCallbacks(retry);
                        show("");
                    }
                    scheduleHealth();
                }else if(foreground!=null){
                    awaitingStart=true;
                    try{
                        Intent start=new Intent(app,TunnelService.class).setAction("recover").putExtra("subscriptionId",profile.subscriptionId).putExtra("config",SubscriptionSync.identity(profile));
                        foreground.startForegroundService(start);
                    }catch(Exception unavailable){connectionFailed();}
                }
            });
        });
    }

    static Profile resolve(ProfileStore.State state,String id,String config)throws Exception{
        Subscription sub=subscription(state,id);
        if(sub==null||!usable(sub))return null;
        for(Profile p:state.profiles)if(id.equals(p.subscriptionId)&&sub.url.equals(p.source)&&config.equals(SubscriptionSync.identity(p)))return p;
        Profile p=state.lastWorking.get(id);
        return p!=null&&config.equals(SubscriptionSync.identity(p))?p:null;
    }

    private static void show(String message){
        if(!status.equals(message)){status=message;UiSignals.emit();}
    }
}
