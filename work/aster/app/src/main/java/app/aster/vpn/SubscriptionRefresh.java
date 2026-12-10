package app.aster.vpn;
import android.content.Context;
import java.util.*;
import java.util.concurrent.*;

/** Shared by activities and Android jobs; an activity rotation does not restart a download. */
final class SubscriptionRefresh {
    interface Fetcher{SubscriptionClient.Result fetch(String url,String agent)throws Exception;}
    static final class Outcome {final boolean success,denied;final String error;Outcome(boolean ok,String text){this(ok,text,false);}Outcome(boolean ok,String text,boolean denied){success=ok;error=text;this.denied=denied;}}
    private static final Map<String,Work> active=new HashMap<>();private static final ExecutorService downloads=ResourceExecutors.fixed(2,"subscription-download");
    private static long revision;
    static synchronized long revision(){return revision;}
    private static final class Work {final String key,token=UUID.randomUUID().toString();final CompletableFuture<Outcome> future=new CompletableFuture<>();Work(String key){this.key=key;}}
    static synchronized boolean running(String id){return active.containsKey(id);}
    static synchronized boolean hasActiveWork(){return !active.isEmpty();}
    private static synchronized boolean current(String id, Work work) { return active.get(id) == work; }
    static CompletableFuture<Outcome> start(Context context,Subscription sub){return start(context,sub,SubscriptionClient::fetchResult);}
    static synchronized CompletableFuture<Outcome> start(Context context,Subscription sub,Fetcher fetcher){
        if(!StoreConsent.allowed(context))return CompletableFuture.completedFuture(
                new Outcome(false,"Сначала подтвердите согласие на обработку данных VPN"));
        String id = sub.id, url = sub.url, key = sub.requestKey();
        Work previous=active.get(id);if(previous!=null&&previous.key.equals(key))return previous.future;Context app=context.getApplicationContext();Work work=new Work(key);active.put(id,work);revision++;UiSignals.emit();
        downloads.execute(()->{Outcome outcome;try{ProfileStore store=new ProfileStore(app);if(!current(id,work)||!store.beginRefresh(id,work.key,work.token,System.currentTimeMillis()))throw new SubscriptionClient.DownloadProblem("Подписка уже удалена или изменена");SubscriptionClient.Result result=fetcher.fetch(url,"");boolean applied=current(id,work)&&store.completeRefresh(id,work.key,work.token,result,System.currentTimeMillis());outcome=new Outcome(applied,applied?"":"Адрес подписки изменён или подписка удалена");}
            catch(Exception failure){boolean denied=failure instanceof Profile.SubscriptionAccessException;String message=failure instanceof SubscriptionClient.DownloadProblem||failure instanceof Profile.SubscriptionNotice||failure instanceof Profile.SubscriptionDataException||denied?failure.getMessage():"Не удалось загрузить подписку. Проверьте сеть и повторите попытку.";try{new ProfileStore(app).failRefresh(id,work.key,work.token,message,System.currentTimeMillis(),denied);}catch(Exception ignored){}outcome=new Outcome(false,message,denied);}
            synchronized(SubscriptionRefresh.class){if(active.get(id)==work){active.remove(id);revision++;}}UiSignals.emit();work.future.complete(outcome);if(outcome.success){ProviderNotifications.updated(app,id);if(AppSettings.load(app).pingOnUpdate)ProviderPings.subscription(app,id);}
        });return work.future;
    }
}
