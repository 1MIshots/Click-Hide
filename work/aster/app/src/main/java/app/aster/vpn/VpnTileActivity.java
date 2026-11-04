package app.aster.vpn;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.widget.Toast;

/** Private bridge for Android's first-use VPN consent; a result never toggles an active tunnel off. */
public final class VpnTileActivity extends Activity {
    private boolean requested;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);requested=saved!=null&&saved.getBoolean("requested");try{
        if(SettingsReset.inProgress||TunnelService.busy||TunnelService.running){finish();return;}
        if(new ProfileStore(this).active()==null){home();return;}
        Intent consent=AppSettings.load(this).tunnelMode.equals("proxy")?null:VpnService.prepare(this);
        if(consent==null){connect();return;}if(!requested){requested=true;startActivityForResult(consent,410);}
    }catch(Exception failure){home();}}
    @Override protected void onSaveInstanceState(Bundle out){out.putBoolean("requested",requested);super.onSaveInstanceState(out);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=410)return;if(result==RESULT_OK)connect();else{Toast.makeText(this,"Подключение отменено",Toast.LENGTH_SHORT).show();finish();}}
    private void connect(){try{VpnTileService.startApproved(this);finish();}catch(Exception failure){Toast.makeText(this,"Откройте ClickHide, чтобы проверить подключение",Toast.LENGTH_LONG).show();home();}}
    private void home(){startActivity(new Intent(this,MainActivity.class).putExtra("showHome",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();}
}
