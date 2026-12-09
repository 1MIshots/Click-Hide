package app.aster.vpn;
import android.app.job.*;
import android.content.*;

public final class UpdateJob extends JobService {
    private java.util.concurrent.atomic.AtomicBoolean cancelled;
    static void schedule(Context context){if(Distribution.PLAY||SettingsReset.inProgress||IdleShutdown.suspended(context))return;JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(jobs==null)return;AppSettings settings=AppSettings.load(context);if(!settings.updateAuto){jobs.cancel(41002);return;}long interval=settings.updateIntervalHours*3600000L;JobInfo pending=jobs.getPendingJob(41002);if(pending==null||pending.getIntervalMillis()!=interval)jobs.schedule(new JobInfo.Builder(41002,new ComponentName(context,UpdateJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(interval).setPersisted(true).build());}
    public boolean onStartJob(JobParameters params){if(IdleShutdown.suspended(this))return false;java.util.concurrent.atomic.AtomicBoolean stopped=new java.util.concurrent.atomic.AtomicBoolean();cancelled=stopped;new Thread(()->{try{AppUpdates.check(this,false);}catch(Exception ignored){}if(!stopped.get())jobFinished(params,false);},"clickhide-update").start();return true;}public boolean onStopJob(JobParameters params){if(cancelled!=null)cancelled.set(true);return true;}
}
