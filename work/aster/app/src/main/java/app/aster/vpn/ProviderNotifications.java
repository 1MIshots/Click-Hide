package app.aster.vpn;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

final class ProviderNotifications {
    static final String REMINDERS="subscription-expiry",UPDATES="provider-updates";
    static void channels(Context context){
        NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(manager==null)return;
        manager.createNotificationChannel(new NotificationChannel(REMINDERS,"Окончание подписки",NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(UPDATES,"Обновления провайдеров",NotificationManager.IMPORTANCE_LOW));
    }
    static boolean allowed(Context context,String channel){
        channels(context);NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        return manager!=null&&manager.areNotificationsEnabled()&&manager.getNotificationChannel(channel).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static void requestPermission(Activity activity){requestPermission(activity,false);}
    static void requestPermission(Activity activity,boolean explicit){
        if(Build.VERSION.SDK_INT<33||activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)return;
        AppSettings settings=AppSettings.load(activity);if(!explicit&&!settings.subscriptionReminders&&!settings.notifyProviderUpdates)return;
        SharedPreferences prefs=activity.getSharedPreferences("clickhide.notifications",0);if(!explicit&&prefs.getBoolean("asked",false))return;
        try{if(!explicit&&new ProfileStore(activity).loadState().subscriptions.isEmpty())return;}catch(Exception ignored){return;}
        prefs.edit().putBoolean("asked",true).apply();activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},203);
    }
    static String tag(String kind,String id){return kind+":"+id;}
    static PendingIntent open(Context context,String id){
        Intent intent=new Intent(context,MainActivity.class).setAction("subscription:"+id).putExtra("subscriptionId",id);
        return PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static void updated(Context context,String id){
        if(!AppSettings.load(context).notifyProviderUpdates||IdleShutdown.suspended(context)||!allowed(context,UPDATES))return;
        try{Subscription sub=new ProfileStore(context).subscription(id);if(sub==null)return;
            Notification n=new Notification.Builder(context,UPDATES).setSmallIcon(R.drawable.ic_aster).setContentTitle("Провайдер обновлён")
                .setContentText("Список серверов подписки обновлён.").setContentIntent(open(context,id)).setAutoCancel(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build();
            ((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(tag(UPDATES,id),41010,n);
        }catch(Exception ignored){}
    }
}
