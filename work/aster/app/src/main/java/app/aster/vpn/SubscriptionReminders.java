package app.aster.vpn;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import java.util.*;
import java.util.concurrent.*;

/** One reminder per subscription expiry. Delivery is best effort under Android power limits. */
final class SubscriptionReminders {
    static final int JOB_ID=41003;
    static final long BEFORE_SECONDS=3*86400L;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService worker=ResourceExecutors.fixed(1,"subscription-reminders");
    private static Context app;
    private static final Runnable pending=()->{Context context=app;worker.execute(()->refresh(context));};
    static void requestCheck(Context context){if(SettingsReset.inProgress)return;app=context.getApplicationContext();main.removeCallbacks(pending);main.postDelayed(pending,150);}
    static boolean due(Subscription sub,long nowMillis,long remindedExpiry){
        long seconds=nowMillis/1000;return sub.expires>seconds&&sub.expires<=seconds+BEFORE_SECONDS&&sub.expires!=remindedExpiry;
    }
    static void runJob(Context context,Runnable finished){worker.execute(()->{try{refresh(context,false);}finally{main.post(finished);}});}
    static void refresh(Context context){refresh(context,true);}
    private static synchronized void refresh(Context context,boolean plan){
        if(context==null||SettingsReset.inProgress||IdleShutdown.suspended(context))return;
        try{ProfileStore.State state=new ProfileStore(context).loadState();long now=System.currentTimeMillis();
            SharedPreferences prefs=context.getSharedPreferences("clickhide.reminders",0);
            NotificationManager notifications=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            boolean enabled=AppSettings.load(context).subscriptionReminders;
            Set<String> current=new HashSet<>();
            for(Subscription sub:state.subscriptions)current.add(ProviderNotifications.tag(ProviderNotifications.REMINDERS,sub.id));
            if(notifications!=null)for(StatusBarNotification n:notifications.getActiveNotifications())if(n.getId()==JOB_ID){
                String tag=n.getTag();Subscription owner=null;for(Subscription sub:state.subscriptions)if(ProviderNotifications.tag(ProviderNotifications.REMINDERS,sub.id).equals(tag))owner=sub;
                if(!enabled||!current.contains(tag)||owner==null||!due(owner,now,0)||n.getNotification().extras.getLong("clickhide.expiry")!=owner.expires)notifications.cancel(tag,JOB_ID);
            }
            long next=Long.MAX_VALUE;
            if(enabled&&ProviderNotifications.allowed(context,ProviderNotifications.REMINDERS))for(Subscription sub:state.subscriptions){
                long reminded=prefs.getLong(sub.id,0);if(due(sub,now,reminded)){
                    String suffix=sub.id.replace("-","");suffix=suffix.substring(0,Math.min(6,suffix.length()));
                    String date=new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(sub.expires*1000));
                    Bundle extras=new Bundle();extras.putLong("clickhide.expiry",sub.expires);
                    Notification n=new Notification.Builder(context,ProviderNotifications.REMINDERS).setSmallIcon(R.drawable.ic_aster)
                        .setContentTitle("Подписка заканчивается · "+suffix).setContentText("Срок до "+date+". Осталось не более 3 дней.")
                        .setContentIntent(ProviderNotifications.open(context,sub.id)).setAutoCancel(true).setOnlyAlertOnce(true)
                        .setVisibility(Notification.VISIBILITY_PRIVATE).addExtras(extras).build();
                    if(SettingsReset.inProgress||IdleShutdown.suspended(context))return;
                    notifications.notify(ProviderNotifications.tag(ProviderNotifications.REMINDERS,sub.id),JOB_ID,n);
                    prefs.edit().putLong(sub.id,sub.expires).commit();
                }else if(sub.expires>now/1000+BEFORE_SECONDS&&sub.expires<Long.MAX_VALUE/1000&&sub.expires!=reminded)next=Math.min(next,(sub.expires-BEFORE_SECONDS)*1000);
            }
            if(!plan)return;JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(jobs==null)return;
            if(next==Long.MAX_VALUE){jobs.cancel(JOB_ID);return;}JobInfo existing=jobs.getPendingJob(JOB_ID);
            if(existing!=null&&existing.getExtras().getLong("at")==next)return;PersistableBundle extras=new PersistableBundle();extras.putLong("at",next);
            jobs.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,SubscriptionReminderJob.class)).setMinimumLatency(Math.max(1000,next-now)).setExtras(extras).setPersisted(true).build());
        }catch(Exception ignored){}
    }
}
