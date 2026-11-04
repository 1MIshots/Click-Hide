package app.aster.vpn;

import android.app.*;
import android.app.job.JobScheduler;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Explicit screen-lock shutdown closes work without deleting accounts or preferences. */
final class IdleShutdown {
    private static final AtomicInteger generation=new AtomicInteger();
    static boolean suspended(Context context){return context.getSharedPreferences("clickhide.idle",0).getBoolean("paused",false);}
    static void resume(Context context){if(!suspended(context))return;generation.incrementAndGet();context.getSharedPreferences("clickhide.idle",0).edit().putBoolean("paused",false).commit();SubscriptionUpdater.schedule(context);UpdateJob.schedule(context);SubscriptionReminders.requestCheck(context);}
    static void begin(Context context){generation.incrementAndGet();context.getSharedPreferences("clickhide.idle",0).edit().putBoolean("paused",true).commit();ProviderPings.cancel();HttpProbeClient.cancelAll();JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(jobs!=null)jobs.cancelAll();}
    static void finish(Context owner){Context context=owner.getApplicationContext();int token=generation.get();new Thread(()->{
        Thread updates=new Thread(AppUpdates::cancelForReset,"clickhide-cancel-updates");updates.setDaemon(true);updates.start();long until=SystemClock.elapsedRealtime()+4000;
        while(token==generation.get()&&hasProbe(context)&&SystemClock.elapsedRealtime()<until){try{Thread.sleep(100);}catch(InterruptedException ignored){break;}}
        if(token!=generation.get())return;if(!LockDisconnect.locked(context)){resume(context);return;}
        AppMemory.stopOwnedChildren(context);ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);List<ActivityManager.RunningAppProcessInfo> processes=manager==null?null:manager.getRunningAppProcesses();
        if(processes!=null)for(ActivityManager.RunningAppProcessInfo process:processes)if(process.uid==android.os.Process.myUid()&&process.pid!=android.os.Process.myPid()&&process.processName.equals(context.getPackageName()+":probe"))android.os.Process.killProcess(process.pid);
        if(token==generation.get()&&LockDisconnect.locked(context))android.os.Process.killProcess(android.os.Process.myPid());else resume(context);
    },"clickhide-lock-shutdown").start();}
    private static boolean hasProbe(Context context){ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);List<ActivityManager.RunningAppProcessInfo> list=manager==null?null:manager.getRunningAppProcesses();if(list!=null)for(ActivityManager.RunningAppProcessInfo process:list)if(process.uid==android.os.Process.myUid()&&process.processName.equals(context.getPackageName()+":probe"))return true;return false;}
}
