package ru.clickhide.qa.lockdown;

import android.app.Instrumentation;
import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.os.Bundle;

public final class Admin extends DeviceAdminReceiver {
    public static final class Policy extends Instrumentation {
        private boolean enabled;

        @Override public void onCreate(Bundle args) {
            super.onCreate(args);
            enabled = Boolean.parseBoolean(args.getString("enabled", "false"));
            start();
        }

        @Override public void onStart() {
            Bundle result = new Bundle();
            try {
                DevicePolicyManager manager = getTargetContext().getSystemService(DevicePolicyManager.class);
                ComponentName admin = new ComponentName(getTargetContext(), Admin.class);
                manager.setAlwaysOnVpnPackage(admin, enabled ? "app.aster.vpn" : null, enabled);
                result.putString("stream", "PASS lockdown=" + enabled + "\n");
                finish(-1, result);
            } catch (Exception e) {
                result.putString("stream", "FAILED " + e + "\n");
                finish(1, result);
            }
        }
    }
}
