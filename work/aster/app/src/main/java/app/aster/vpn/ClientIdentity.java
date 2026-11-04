package app.aster.vpn;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.json.JSONObject;

/** Preserve existing identities; new installs use an app-scoped Android identity, never an IMEI. */
public final class ClientIdentity {
    private static volatile ClientIdentity current;
    public final String hwid,osVersion,model;final String scoped;
    ClientIdentity(String id,String version,String model){this(id,version,model,"");}
    private ClientIdentity(String id,String version,String model,String scoped){this.hwid=id;this.osVersion=header(version);this.model=header(model);this.scoped=scoped;}
    public static synchronized ClientIdentity initialize(Context context){
        if(current!=null)return current;
        SharedPreferences prefs=context.getSharedPreferences("aster.device",Context.MODE_PRIVATE);
        String androidId=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ANDROID_ID);String id=loadOrCreate(prefs,androidId);
        current=new ClientIdentity(id,Build.VERSION.RELEASE,Build.MANUFACTURER+" "+Build.MODEL,scopedId(androidId));requestIdentityBackup(context);return current;
    }
    static String loadOrCreate(SharedPreferences prefs,String androidId){
        String id=prefs.getString("installationId","");
        // Never replace a legacy random UUID: that would register another device on upgrade.
        if(!id.matches("[a-zA-Z0-9=-]{10,64}")){
            id=scopedId(androidId);if(id.isEmpty())id=UUID.randomUUID().toString();
            if(!prefs.edit().putString("installationId",id).commit())throw new IllegalStateException("Не удалось сохранить ID устройства");
        }
        return id;
    }
    static String scopedId(String androidId){return androidId!=null&&androidId.matches("(?i)[a-f0-9]{16}")&&!androidId.equalsIgnoreCase("9774d56d682e549c")?UUID.nameUUIDFromBytes(("app.aster.vpn/hwid/v1/"+androidId.toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.UTF_8)).toString():"";}
    static JSONObject binding(Context context)throws Exception{ClientIdentity identity=initialize(context);return identity.scoped.isEmpty()?null:new JSONObject().put("version",1).put("scope",identity.scoped).put("hwid",identity.hwid);}
    static synchronized boolean restoreBinding(Context context,JSONObject binding)throws Exception{
        ClientIdentity identity=initialize(context);if(binding==null||binding.optInt("version")!=1||identity.scoped.isEmpty()||!identity.scoped.equals(binding.optString("scope")))return false;
        String restored=binding.optString("hwid");if(!restored.matches("[a-zA-Z0-9=-]{10,64}"))return false;if(identity.hwid.equals(restored))return true;
        if(!context.getSharedPreferences("aster.device",0).edit().putString("installationId",restored).commit())throw new IllegalStateException("Не удалось восстановить ID устройства");
        current=new ClientIdentity(restored,identity.osVersion,identity.model,identity.scoped);requestIdentityBackup(context);return true;
    }
    private static void requestIdentityBackup(Context context){try{if(current==null||current.scoped.isEmpty())return;SharedPreferences preferences=context.getSharedPreferences("aster.device",0);String key=current.hwid+":"+current.scoped;if(key.equals(preferences.getString("backupRequested","")))return;preferences.edit().putString("backupRequested",key).apply();new android.app.backup.BackupManager(context).dataChanged();}catch(Exception ignored){}}
    public static ClientIdentity get(){if(current==null)throw new IllegalStateException("ID устройства не инициализирован");return current;}
    static String header(String value){String s=value==null?"":value.replaceAll("[^\\x20-\\x7E]","").trim();return s.length()>128?s.substring(0,128):s;}
}
