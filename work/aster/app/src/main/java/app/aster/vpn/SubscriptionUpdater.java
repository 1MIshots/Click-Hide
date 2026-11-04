package app.aster.vpn;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import android.os.*;

/** Android chooses the execution time; due subscriptions are also checked on app open. */
public final class SubscriptionUpdater extends JobService {
    static final int JOB_ID=41001;
    private static final Object PLAN=new Object();private static Work active;
    private static final Handler main=new Handler(Looper.getMainLooper());private static Context scheduleContext;
    private static final Runnable reschedule=()->schedule(scheduleContext);
    private static final class Work {final AtomicBoolean cancelled=new AtomicBoolean();final ExecutorService worker=ResourceExecutors.fixed(1,"subscription-job");}
    private Work work;
    static void requestSchedule(Context context){scheduleContext=context.getApplicationContext();main.removeCallbacks(reschedule);main.postDelayed(reschedule,100);}
    static void schedule(Context context){if(SettingsReset.inProgress||IdleShutdown.suspended(context))return;JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(jobs==null)return;
        long next;try{next=AppSettings.load(context).backgroundUpdates?nextAt(new ProfileStore(context).loadState(),AppSettings.load(context)):-1;}catch(Exception unreadable){next=-1;}
        synchronized(PLAN){if(next<0){jobs.cancel(JOB_ID);return;}if(active!=null)return;JobInfo pending=jobs.getPendingJob(JOB_ID);if(pending!=null&&!pending.isPeriodic()&&pending.getExtras().getLong("nextAt",-1)==next)return;
            PersistableBundle extras=new PersistableBundle();extras.putLong("nextAt",next);jobs.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,SubscriptionUpdater.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(Math.max(1000,next-System.currentTimeMillis())).setExtras(extras).setPersisted(true).build());}}
    static boolean due(Subscription sub,AppSettings settings,long now){return sub.refreshHours>0&&now-sub.lastAttempt>=Math.max(sub.refreshHours,settings.batterySaver?3:1)*3600000L;}
    static long nextAt(ProfileStore.State state,AppSettings settings){long next=Long.MAX_VALUE;for(Subscription sub:state.subscriptions)if(sub.refreshHours>0)next=Math.min(next,sub.lastAttempt+Math.max(sub.refreshHours,settings.batterySaver?3:1)*3600000L);return next==Long.MAX_VALUE?-1:next;}
    static int syncDue(Context context,long now,AtomicBoolean cancelled)throws Exception{if(!AppSettings.load(context).backgroundUpdates||cancelled.get())return 0;int count=0;for(Subscription sub:new ProfileStore(context).loadState().subscriptions){if(cancelled.get())break;if(!due(sub,AppSettings.load(context),now))continue;try{SubscriptionRefresh.Outcome result=SubscriptionRefresh.start(context,sub).get();if(cancelled.get())break;if(result.success)count++;}catch(InterruptedException stopped){Thread.currentThread().interrupt();break;}}return count;}

    @Override public boolean onStartJob(JobParameters params){if(IdleShutdown.suspended(this))return false;Work execution=new Work();work=execution;synchronized(PLAN){active=execution;}execution.worker.execute(()->{try{syncDue(this,System.currentTimeMillis(),execution.cancelled);}catch(Exception ignored){}finally{main.post(()->{if(!execution.cancelled.get())jobFinished(params,false);synchronized(PLAN){if(active==execution)active=null;}requestSchedule(this);});execution.worker.shutdown();}});return true;}
    @Override public boolean onStopJob(JobParameters params){Work execution=work;if(execution!=null){execution.cancelled.set(true);execution.worker.shutdownNow();synchronized(PLAN){if(active==execution)active=null;}}requestSchedule(this);return false;}
}
