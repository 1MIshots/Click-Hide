package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.os.*;

/** A single idle-capable wake-up plus the foreground timer; no periodic lock polling. */
final class LockDisconnect {
    private final Context context;private final Handler main;private final Runnable check;
    private final LockWindow window=new LockWindow();private final PendingIntent alarm;
    LockDisconnect(Context context,Handler main,Runnable check){this.context=context;this.main=main;this.check=check;alarm=PendingIntent.getBroadcast(context,41313,new Intent(context,LockTimeoutReceiver.class).setAction("app.aster.vpn.LOCK_TIMEOUT"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    synchronized boolean arm(){cancel(false);long remaining=window.remaining(SystemClock.elapsedRealtime());if(remaining==0)return true;main.postDelayed(check,remaining);AlarmManager manager=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);if(manager!=null)try{manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,SystemClock.elapsedRealtime()+remaining,alarm);}catch(RuntimeException ignored){}return false;}
    synchronized void cancel(boolean reset){main.removeCallbacks(check);AlarmManager manager=(AlarmManager)context.getSystemService(Context.ALARM_SERVICE);if(manager!=null)manager.cancel(alarm);if(reset)window.clear();}
    static boolean locked(Context context){PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);KeyguardManager guard=(KeyguardManager)context.getSystemService(Context.KEYGUARD_SERVICE);return power!=null&&!power.isInteractive()||guard!=null&&guard.isKeyguardLocked();}
}
