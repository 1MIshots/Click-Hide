package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Icon;
import android.net.VpnService;
import android.os.Build;
import android.service.quicksettings.*;
import android.widget.Toast;

/** System-bound VPN switch. No polling or subscription URLs in the lock-screen tile. */
public final class VpnTileService extends TileService {
    private final Runnable changed=this::update;
    @Override public void onStartListening(){super.onStartListening();UiSignals.add(changed);update();}
    @Override public void onStopListening(){UiSignals.remove(changed);super.onStopListening();}
    @Override public void onDestroy(){UiSignals.remove(changed);super.onDestroy();}
    @Override public void onTileAdded(){super.onTileAdded();update();}
    @Override public void onClick(){super.onClick();if(isLocked())unlockAndRun(this::toggle);else toggle();}

    static int tileState(){return TunnelService.busy?Tile.STATE_UNAVAILABLE:TunnelService.running?Tile.STATE_ACTIVE:Tile.STATE_INACTIVE;}
    static String tileStatus(){return TunnelService.busy?(TunnelService.state.startsWith("Отключ")?"Отключение…":TunnelService.state.startsWith("Переключ")?"Переключение…":"Подключение…"):TunnelService.running?"VPN включён":TunnelService.error.isEmpty()?"VPN выключен":"Ошибка подключения";}
    private void update(){try{Tile tile=getQsTile();if(tile==null)return;tile.setLabel("Click");tile.setIcon(Icon.createWithResource(this,R.drawable.ic_aster));tile.setState(tileState());String status=tileStatus();if(Build.VERSION.SDK_INT>=29)tile.setSubtitle(status);if(Build.VERSION.SDK_INT>=30)tile.setStateDescription(status);tile.setContentDescription("Click · "+status);tile.updateTile();}catch(RuntimeException ignored){}}
    static void requestUpdate(Context context){try{requestListeningState(context,new ComponentName(context,VpnTileService.class));}catch(RuntimeException ignored){}}

    private void toggle(){
        if(SettingsReset.inProgress||TunnelService.busy){update();return;}
        try{
            if(TunnelService.running&&TunnelService.managedByAndroid()){openActivity(MainActivity.class);return;}
            if(TunnelService.running){startService(new Intent(this,TunnelService.class).setAction("stop"));return;}
            if(!StoreConsent.allowed(this)){openActivity(MainActivity.class);return;}
            if(new ProfileStore(this).active()==null){openActivity(MainActivity.class);Toast.makeText(this,"Добавьте подписку и выберите сервер",Toast.LENGTH_LONG).show();return;}
            if(!AppSettings.load(this).tunnelMode.equals("proxy")&&VpnService.prepare(this)!=null){openActivity(VpnTileActivity.class);return;}
            startApproved(this);
        }catch(Exception failure){openActivity(MainActivity.class);Toast.makeText(this,"Откройте Click, чтобы проверить подключение",Toast.LENGTH_LONG).show();}
    }
    static void startApproved(Context context)throws Exception{
        if(!StoreConsent.allowed(context))throw new Exception("Подтвердите согласие в Click");
        if(SettingsReset.inProgress||TunnelService.busy||TunnelService.running)return;
        if(new ProfileStore(context).active()==null)throw new Exception("Выберите сервер");
        if(!AppSettings.load(context).tunnelMode.equals("proxy")&&VpnService.prepare(context)!=null)throw new Exception("Разрешите VPN в приложении");
        context.startForegroundService(new Intent(context,TunnelService.class));
    }
    private void openActivity(Class<? extends Activity> activity){Intent intent=new Intent(this,activity).putExtra("showHome",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(PendingIntent.getActivity(this,409,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(intent);
    }
    static void requestAdd(Activity activity){
        if(Build.VERSION.SDK_INT>=33){try{StatusBarManager manager=activity.getSystemService(StatusBarManager.class);if(manager!=null){manager.requestAddTileService(new ComponentName(activity,VpnTileService.class),"Click",Icon.createWithResource(activity,R.drawable.ic_aster),activity.getMainExecutor(),result->{if(activity.isFinishing()||activity.isDestroyed())return;if(result==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED||result==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)Toast.makeText(activity,"Плитка Click доступна в шторке",Toast.LENGTH_LONG).show();else showInstructions(activity);});return;}}catch(RuntimeException ignored){}}
        showInstructions(activity);
    }
    private static void showInstructions(Activity activity){if(activity.isFinishing()||activity.isDestroyed())return;new AppDialog(activity).setTitle("Click в шторке").setMessage("Откройте верхнюю шторку полностью → Изменить (или значок карандаша) → найдите Click и перенесите в активные плитки.\n\nНажатие включает или выключает VPN. Перед первым подключением Android запросит разрешение.").setPositiveButton("Понятно",null).show();}
}
