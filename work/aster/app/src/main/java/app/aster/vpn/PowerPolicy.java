package app.aster.vpn;
import android.content.Context;
import android.os.PowerManager;

/** Reduces app housekeeping, without changing protocol transports or killing a live VPN. */
final class PowerPolicy {
    static long monitorDelay(AppSettings settings,boolean speed,boolean interactive){
        if(!settings.batterySaver)return speed?5000:15000;
        return speed?15000:interactive?30000:120000;
    }
    static boolean allowAutomaticPing(Context context){
        if(!AppSettings.load(context).batterySaver)return true;
        PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);
        return power!=null&&power.isInteractive()&&!power.isPowerSaveMode();
    }
}
