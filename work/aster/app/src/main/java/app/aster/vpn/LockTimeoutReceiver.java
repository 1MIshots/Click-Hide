package app.aster.vpn;

import android.content.*;

/** Private alarm target never starts a VPN or recreates a stopped session. */
public final class LockTimeoutReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){if("app.aster.vpn.LOCK_TIMEOUT".equals(intent.getAction()))TunnelService.checkLockTimeout();}
}
