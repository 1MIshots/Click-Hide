package app.aster.vpn;

import android.content.Context;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.security.SecureRandom;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Portable backup: authenticated encryption, independent of Android Keystore. */
public final class BackupCodec {
    private static final byte[] MAGIC={'C','H','B','A','K',1};
    private static final int ITERATIONS=180000,MAX=8*1024*1024;
    public static final class Restored{public ProfileStore.State state;public AppSettings settings;public String selected;JSONObject identity;boolean restoreState=true,restoreSettings=true;}
    private static SecretKeySpec key(char[] password,byte[] salt)throws Exception{PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}finally{spec.clearPassword();}}
    static byte[] encrypt(JSONObject document,char[] password)throws Exception{
        if(password.length<8)throw new Exception("Пароль резервной копии: минимум 8 символов");byte[] plain=document.toString().getBytes(StandardCharsets.UTF_8);if(plain.length>MAX-64)throw new Exception("Слишком большая резервная копия");byte[] salt=new byte[16],iv=new byte[12];SecureRandom random=new SecureRandom();random.nextBytes(salt);random.nextBytes(iv);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));cipher.updateAAD(MAGIC);byte[] encrypted;try{encrypted=cipher.doFinal(plain);}finally{Arrays.fill(plain,(byte)0);}return ByteBuffer.allocate(MAGIC.length+salt.length+iv.length+encrypted.length).put(MAGIC).put(salt).put(iv).put(encrypted).array();
    }
    static JSONObject decrypt(byte[] data,char[] password)throws Exception{
        if(data.length<MAGIC.length+16+12+16||data.length>MAX)throw new Exception("Некорректный размер резервной копии");ByteBuffer input=ByteBuffer.wrap(data);byte[] magic=new byte[MAGIC.length],salt=new byte[16],iv=new byte[12];input.get(magic);if(!Arrays.equals(MAGIC,magic)&&!Arrays.equals(packedMagic(),magic))throw new Exception("Нужна зашифрованная копия ClickHide");input.get(salt);input.get(iv);byte[] encrypted=new byte[input.remaining()];input.get(encrypted);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));cipher.updateAAD(magic);byte[] plain;try{plain=cipher.doFinal(encrypted);}catch(AEADBadTagException wrong){throw new Exception("Неверный пароль или резервная копия повреждена");}try{if(magic[5]==2){byte[] expanded=expand(plain);Arrays.fill(plain,(byte)0);plain=expanded;}return JsonLimits.backup(new String(plain,StandardCharsets.UTF_8),MAX);}finally{Arrays.fill(plain,(byte)0);}
    }
    static JSONObject document(ProfileStore.State state,AppSettings settings,String selection)throws Exception{return new JSONObject().put("format","clickhide-backup").put("version",1).put("state",state.json()).put("settings",settings.json()).put("selected",selection);}
    private static byte[] packedMagic(){byte[] magic=MAGIC.clone();magic[5]=2;return magic;}
    static byte[] expand(byte[] data)throws Exception{
        try(java.io.InputStream in=new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(data));java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>MAX)throw new Exception("Распакованная копия больше 8 МБ");out.write(buffer,0,n);}return out.toByteArray();
        }
    }
    static byte[] encryptPacked(JSONObject document,char[] password)throws Exception{
        if(password.length<8)throw new Exception("Пароль резервной копии: минимум 8 символов");byte[] plain=document.toString().getBytes(StandardCharsets.UTF_8);if(plain.length>MAX-64)throw new Exception("Слишком большая резервная копия");
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();try(java.util.zip.DeflaterOutputStream zip=new java.util.zip.DeflaterOutputStream(out)){zip.write(plain);}finally{Arrays.fill(plain,(byte)0);}
        byte[] compressed=out.toByteArray(),salt=new byte[16],iv=new byte[12],magic=packedMagic();SecureRandom random=new SecureRandom();random.nextBytes(salt);random.nextBytes(iv);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));cipher.updateAAD(magic);
        byte[] encrypted;try{encrypted=cipher.doFinal(compressed);}finally{Arrays.fill(compressed,(byte)0);}
        if(encrypted.length+34>MAX)throw new Exception("Слишком большая резервная копия");return ByteBuffer.allocate(magic.length+28+encrypted.length).put(magic).put(salt).put(iv).put(encrypted).array();
    }
    public static byte[] export(Context context,char[] password)throws Exception{return export(context,password,true,true);}
    static byte[] export(Context context,char[] password,boolean includeState,boolean includeSettings)throws Exception{
        if(!includeState&&!includeSettings)throw new Exception("Выберите данные для резервной копии");ProfileStore store=new ProfileStore(context);
        ProfileStore.State snapshot = includeState ? store.loadState() : new ProfileStore.State();
        removeLocalSessionData(snapshot);
        JSONObject doc=document(snapshot,AppSettings.load(context),includeState?store.selected():"");
        doc.getJSONObject("state").remove("proxyUser");doc.getJSONObject("state").remove("proxyPassword");
        if(!includeSettings)doc.remove("settings");doc.put("includeState",includeState).put("includeSettings",includeSettings);
        JSONObject binding=includeState?ClientIdentity.binding(context):null;if(binding!=null)doc.put("deviceBinding",binding);return encryptPacked(doc,password);
    }
    static Restored inspect(byte[] data,char[] password)throws Exception{
        JSONObject doc=decrypt(data,password);if(!doc.optString("format").equals("clickhide-backup")||doc.optInt("version")!=1)throw new Exception("Неподдерживаемая версия копии");Restored result=new Restored();result.restoreState=doc.optBoolean("includeState",true);result.restoreSettings=doc.optBoolean("includeSettings",true);if(!result.restoreState&&!result.restoreSettings)throw new Exception("В копии нет данных для восстановления");
        result.state=result.restoreState?ProfileStore.State.read(doc.getJSONObject("state")):new ProfileStore.State();
        removeLocalSessionData(result.state);
        result.settings=result.restoreSettings?AppSettings.read(doc.getJSONObject("settings")):new AppSettings();if(result.restoreSettings&&!doc.getJSONObject("settings").has("ruDirect"))result.settings.ruDirect=false;result.settings.validate();result.selected=result.restoreState?doc.optString("selected"):"";result.identity=result.restoreState?doc.optJSONObject("deviceBinding"):null;
        if(result.state.profiles.size()>1000||result.state.subscriptions.size()>100)throw new Exception("Слишком много записей в резервной копии");Set<String> ids=new HashSet<>();for(Subscription sub:result.state.subscriptions){sub.validate();if(!ids.add(sub.id))throw new Exception("Повторяющаяся подписка в копии");}Set<String> profileIds=new HashSet<>();for(Profile p:result.state.profiles){p.validate();if(!profileIds.add(p.id)||(!p.subscriptionId.isEmpty()&&!ids.contains(p.subscriptionId)))throw new Exception("Некорректные связи профилей в копии");}return result;
    }
    private static void removeLocalSessionData(ProfileStore.State state) {
        state.lastWorking.clear();
        state.proxyUser = "";
        state.proxyPassword = "";
        for (Subscription subscription : state.subscriptions) {
            subscription.account = "";
            subscription.accountUpdated = 0;
            subscription.accountAttempt = 0;
            subscription.accountError = "";
            subscription.webUrl = "";
            if (!subscription.refreshToken.isEmpty()) {
                subscription.refreshToken = "";
                subscription.lastAttempt = 0;
            }
        }
    }
    static void restore(Context context,Restored restored)throws Exception{
        synchronized (SettingsReset.class) { restoreLocked(context, restored); }
    }
    private static void restoreLocked(Context context, Restored restored) throws Exception {
        if (SettingsReset.inProgress) throw new Exception("Приложение сбрасывается");
        if(TunnelService.running||TunnelService.busy)throw new Exception("Сначала отключите VPN");ProfileStore store=new ProfileStore(context);ProfileStore.State before=store.loadState();String selection=store.selected();AppSettings preferences=AppSettings.load(context);
        JSONObject identity=restored.restoreState?ClientIdentity.binding(context):null;
        try {
            if(restored.restoreState){
                ClientIdentity.restoreBinding(context,restored.identity);
                restored.state.proxyUser=before.proxyUser;
                restored.state.proxyPassword=before.proxyPassword;
                store.replaceState(restored.state);
                for(Profile p:restored.state.profiles)if(p.id.equals(restored.selected)){store.select(restored.selected);break;}
            }
            if(restored.restoreSettings)restored.settings.save(context);
            SubscriptionReminders.requestCheck(context);
        } catch(Exception failed) {
            if (restored.restoreSettings) {
                try { preferences.save(context); } catch (Exception rollback) { failed.addSuppressed(rollback); }
            }
            try { store.replaceState(before); store.select(selection); } catch (Exception rollback) { failed.addSuppressed(rollback); }
            if (restored.restoreState) {
                try { ClientIdentity.restoreBinding(context,identity); } catch (Exception rollback) { failed.addSuppressed(rollback); }
            }
            if (failed.getSuppressed().length > 0) throw new Exception("Не удалось полностью восстановить прежние данные", failed);
            throw failed;
        }
    }
}
