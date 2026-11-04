package app.aster.vpn;
import android.app.job.*;

public final class SubscriptionReminderJob extends JobService {
    private java.util.concurrent.atomic.AtomicBoolean stopped;
    @Override public boolean onStartJob(JobParameters params){
        if(IdleShutdown.suspended(this))return false;java.util.concurrent.atomic.AtomicBoolean token=new java.util.concurrent.atomic.AtomicBoolean();stopped=token;
        SubscriptionReminders.runJob(this,()->{if(!token.get())jobFinished(params,false);SubscriptionReminders.requestCheck(this);});return true;
    }
    @Override public boolean onStopJob(JobParameters params){if(stopped!=null)stopped.set(true);return false;}
}
