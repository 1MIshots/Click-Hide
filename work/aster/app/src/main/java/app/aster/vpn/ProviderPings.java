package app.aster.vpn;

import android.content.Context;
import java.util.*;
import java.util.concurrent.*;

/** Optional startup/update checks use the existing probe engine and never select a server. */
final class ProviderPings {
    private static final ExecutorService worker=ResourceExecutors.fixed(1,"provider-pings");
    private static final Map<String,Long> results=new HashMap<>();
    private static final Set<String> queued=new HashSet<>();
    private static String signature="";private static long revision,generation;private static SocksHttp.Cancellation cancellation=new SocksHttp.Cancellation();
    static String key(AppSettings settings){return settings.pingMethod+"|"+settings.pingUrl+"|"+settings.pingTimeout+"|"+settings.proxyPingTimeout+"|"+settings.pingRounds;}
    static synchronized long revision(){return revision;}
    static synchronized Map<String,Long> snapshot(AppSettings settings){return signature.equals(key(settings))?new HashMap<>(results):Collections.emptyMap();}
    static void all(Context context){enqueue(context,"*");}
    static void subscription(Context context,String id){enqueue(context,id);}
    private static synchronized void enqueue(Context context,String subscription){
        if(!StoreConsent.allowed(context)||!PowerPolicy.allowAutomaticPing(context)||SettingsReset.inProgress||IdleShutdown.suspended(context)||!queued.add(subscription))return;long token=generation;Context app=context.getApplicationContext();
        worker.execute(()->{try{if(stopped(app,token))return;AppSettings settings=AppSettings.load(app);List<Profile> http=new ArrayList<>(),tcp=new ArrayList<>();
            for(Profile p:new ProfileStore(app).load())if(subscription.equals("*")||p.subscriptionId.equals(subscription)){if(LatencyProbe.usesHttp(p,settings))http.add(p);else tcp.add(p);}
            synchronized(ProviderPings.class){if(!signature.equals(key(settings))){signature=key(settings);results.clear();}}
            for(Profile p:tcp){if(stopped(app,token))return;long result=LatencyProbe.measure(p,settings,cancellation);record(p.id,result,token);}
            if(!http.isEmpty()&&!stopped(app,token))HttpProbeClient.measureMany(app,http,settings,(id,value)->record(id,value,token));
        }catch(Exception ignored){}finally{synchronized(ProviderPings.class){queued.remove(subscription);}UiSignals.emit();}});
    }
    private static synchronized boolean stopped(Context context,long token){return token!=generation||SettingsReset.inProgress||IdleShutdown.suspended(context);}
    private static synchronized void record(String id,long value,long token){if(token==generation){results.put(id,value);revision++;}}
    static synchronized void invalidate(Set<String> ids){cancel();}
    static synchronized void cancel(){generation++;cancellation.cancel();cancellation=new SocksHttp.Cancellation();results.clear();revision++;}
}
