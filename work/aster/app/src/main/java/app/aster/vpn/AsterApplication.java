package app.aster.vpn;
import android.app.Application;

public final class AsterApplication extends Application {
    static boolean probeProcess;
    // SharedPreferences keeps listeners weakly: retain these for the application lifetime.
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener stateChanges=(prefs,key)->{if(SettingsReset.inProgress)return;if("revision".equals(key)){SubscriptionUpdater.requestSchedule(this);SubscriptionReminders.requestCheck(this);UiSignals.emit();}else if("selected".equals(key))UiSignals.emit();};
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener updateChanges=(prefs,key)->{if("release".equals(key)||"readyRelease".equals(key))UiSignals.emit();};
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener settingChanges=(prefs,key)->UiSignals.emit();
    @Override public void onCreate(){super.onCreate();
        String name="";if(android.os.Build.VERSION.SDK_INT>=28)name=Application.getProcessName();else{android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);if(manager!=null&&manager.getRunningAppProcesses()!=null)for(android.app.ActivityManager.RunningAppProcessInfo process:manager.getRunningAppProcesses())if(process.pid==android.os.Process.myPid())name=process.processName;}
        probeProcess=name!=null&&name.equals(getPackageName()+":probe");if(probeProcess){HttpProbeService.releaseWhenIdle();return;}
        getSharedPreferences("aster",0).registerOnSharedPreferenceChangeListener(stateChanges);getSharedPreferences("clickhide.updates",0).registerOnSharedPreferenceChangeListener(updateChanges);getSharedPreferences("clickhide.settings",0).registerOnSharedPreferenceChangeListener(settingChanges);
        ClientIdentity.initialize(this);AppIcons.apply(this,AppSettings.load(this).appIcon);try{new ProfileStore(this).recoverRefreshes();}catch(Exception ignored){}TunnelService.configureLogging(AppSettings.load(this));if(!IdleShutdown.suspended(this)){SubscriptionUpdater.schedule(this);UpdateJob.schedule(this);SubscriptionReminders.requestCheck(this);VpnTileService.requestUpdate(this);}
    }
}
