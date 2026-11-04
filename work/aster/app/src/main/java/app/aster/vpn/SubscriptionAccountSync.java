package app.aster.vpn;
import android.content.Context;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

final class SubscriptionAccountSync {
    interface Fetcher{JSONObject fetch(Subscription sub)throws Exception;}
    private static final Map<String,CompletableFuture<Boolean>> running=new HashMap<>();
    private static final ExecutorService worker=ResourceExecutors.fixed(1,"subscription-account");
    static synchronized boolean running(String id){for(String key:running.keySet())if(key.startsWith(id+"\n"))return true;return false;}
    static CompletableFuture<Boolean> start(Context context,Subscription sub,boolean force){if(SubscriptionPage.busy(sub.id))return CompletableFuture.completedFuture(false);return start(context,sub,force,SubscriptionAccountClient::fetch);}
    static synchronized CompletableFuture<Boolean> start(Context context,Subscription sub,boolean force,Fetcher fetcher){String id=sub.id, requestKey=sub.accountRequestKey();String key=id+"\n"+requestKey;CompletableFuture<Boolean> active=running.get(key);if(active!=null)return active;if(!force&&System.currentTimeMillis()-Math.max(sub.accountUpdated,sub.accountAttempt)<(sub.accountError.isEmpty()?300000:60000))return CompletableFuture.completedFuture(true);CompletableFuture<Boolean> result=new CompletableFuture<>();running.put(key,result);UiSignals.emit();Context app=context.getApplicationContext();worker.execute(()->{boolean ok=false;try{ProfileStore store=new ProfileStore(app);Subscription current=store.subscription(id);if(current!=null&&current.accountRequestKey().equals(requestKey)){JSONObject account=fetcher.fetch(current);ok=store.saveAccount(id,requestKey,account,"",System.currentTimeMillis());}}catch(Exception failure){try{new ProfileStore(app).saveAccount(id,requestKey,null,"Не удалось обновить данные. Попробуйте ещё раз.",System.currentTimeMillis());}catch(Exception ignored){}}finally{synchronized(SubscriptionAccountSync.class){running.remove(key);}result.complete(ok);UiSignals.emit();}});return result;}
}
