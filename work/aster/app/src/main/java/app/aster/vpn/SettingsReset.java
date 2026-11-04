package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.app.job.JobScheduler;
import android.widget.Toast;
import java.io.*;

final class SettingsReset {
    static volatile boolean inProgress;
    static void confirm(Activity activity,boolean everything,Runnable changed){
        if(everything&&(TunnelService.running||TunnelService.busy)){Toast.makeText(activity,"Сначала отключите VPN",Toast.LENGTH_SHORT).show();return;}
        new AppDialog(activity).setTitle(everything?"Сбросить приложение?":"Сбросить настройки?")
            .setMessage(everything?"Будут удалены все подписки, серверы, настройки, журнал и загруженные обновления. HWID этого устройства сохранится, чтобы не занимать новый слот подписки. Приложение закроется.":"Настройки вернутся к исходным значениям. Подписки, серверы и HWID сохранятся. Сетевые изменения применятся при следующем подключении.")
            .setNegativeButton("Отмена",null).setPositiveButton(everything?"Удалить все данные":"Сбросить",(dialog,which)->{
                try{if(everything){if(TunnelService.running||TunnelService.busy)throw new Exception("Сначала отключите VPN");if(activity instanceof MainActivity)((MainActivity)activity).prepareForReset();AlertDialog progress=resetProgress(activity);new Thread(()->{try{erase(activity.getApplicationContext());activity.runOnUiThread(()->{progress.dismiss();activity.finishAffinity();android.os.Process.killProcess(android.os.Process.myPid());});}catch(Exception failure){activity.runOnUiThread(()->{progress.dismiss();new AppDialog(activity).setTitle("Сброс приложения").setMessage("Не удалось завершить очистку: "+failure.getMessage()+". Закройте и снова откройте ClickHide.").setCancelable(false).setPositiveButton("Закрыть приложение",(d,w)->{activity.finishAffinity();android.os.Process.killProcess(android.os.Process.myPid());}).show();});}},"clickhide-reset").start();}
                else{AppSettings.reset(activity);changed.run();Toast.makeText(activity,"Настройки сброшены",Toast.LENGTH_SHORT).show();}}
                catch(Exception failure){new AppDialog(activity).setTitle("Сброс").setMessage(failure.getMessage()).setPositiveButton("Закрыть",null).show();}
            }).show();
    }
    private static AlertDialog resetProgress(Activity activity){
        Appearance colors=new Appearance(activity,AppSettings.load(activity));
        android.widget.LinearLayout row=new android.widget.LinearLayout(activity);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(activity,20),Ui.dp(activity,6),Ui.dp(activity,20),Ui.dp(activity,20));
        android.widget.ProgressBar indicator=new android.widget.ProgressBar(activity);
        indicator.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(colors.accent));
        int size=Ui.dp(activity,26);
        row.addView(indicator,new android.widget.LinearLayout.LayoutParams(size,size));
        android.widget.TextView label=Ui.text(activity,"Удаляем данные…",15,colors.text);
        label.setPadding(Ui.dp(activity,12),0,0,0);
        row.addView(label);
        return new AppDialog(activity).setTitle("Сброс приложения").setView(row).setCancelable(false).show();
    }
    /** Controlled purge preserves the legacy ID; OS clearApplicationUserData cannot do that. */
    static synchronized void erase(Context context)throws Exception{
        if(TunnelService.running||TunnelService.busy)throw new IOException("Сначала отключите VPN");
        String identity=ClientIdentity.initialize(context).hwid;
        inProgress = true;
        // Cancellation unbinds the isolated probe; wait for native workers to close their files.
        ActivityManager processes=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);long until=android.os.SystemClock.elapsedRealtime()+20000;
        try {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Сброс прерван");
            JobScheduler jobs=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(jobs!=null)jobs.cancelAll();
            ProviderPings.cancel();AppUpdates.cancelForReset();
            while(processes!=null){boolean probe=false;java.util.List<ActivityManager.RunningAppProcessInfo> running=processes.getRunningAppProcesses();if(running!=null)for(ActivityManager.RunningAppProcessInfo process:running)if((context.getPackageName()+":probe").equals(process.processName))probe=true;if(!probe)break;if(android.os.SystemClock.elapsedRealtime()>=until)throw new IOException("Не удалось завершить проверку серверов");Thread.sleep(100);}
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Сброс прерван");
        } catch (Exception failure) {
            inProgress = false;
            throw failure;
        }
        ProfileStore.eraseForReset(context);

        NotificationManager notifications=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(notifications!=null)notifications.cancelAll();
        TunnelService.clearLogs();
        // Commit clears before removing files so queued SharedPreferences writes cannot resurrect data.
        File preferences=new File(context.getApplicationInfo().dataDir,"shared_prefs");File[] entries=preferences.listFiles();
        if(entries!=null)for(File entry:entries){String name=entry.getName();if(!name.endsWith(".xml"))continue;name=name.substring(0,name.length()-4);if(name.equals("aster.device"))continue;if(!context.getSharedPreferences(name,0).edit().clear().commit())throw new IOException("Не удалось очистить настройки");context.deleteSharedPreferences(name);}
        if(!context.getSharedPreferences("aster.device",0).edit().clear().putString("installationId",identity).commit())throw new IOException("Не удалось сохранить HWID");
        for(String name:context.databaseList())if(!context.deleteDatabase(name))throw new IOException("Не удалось удалить базу приложения");
        for(File folder:new File[]{context.getFilesDir(),context.getNoBackupFilesDir(),context.getCacheDir(),context.getCodeCacheDir()})empty(folder);
        for(File folder:context.getExternalFilesDirs(null))if(folder!=null)empty(folder);
        for(File folder:context.getExternalCacheDirs())if(folder!=null)empty(folder);
    }
    private static void empty(File directory)throws IOException{File[] files=directory.listFiles();if(files==null)return;String root=directory.getCanonicalPath()+File.separator;for(File file:files)remove(file,root);}
    private static void remove(File file,String root)throws IOException{if(!file.getCanonicalPath().startsWith(root))throw new IOException("Недопустимый путь очистки");if(file.isDirectory()){File[] children=file.listFiles();if(children!=null)for(File child:children)remove(child,root);}if(file.exists()&&!file.delete())throw new IOException("Не удалось удалить "+file.getName());}
}
