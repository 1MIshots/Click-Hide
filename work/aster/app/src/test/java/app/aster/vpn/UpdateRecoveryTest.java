package app.aster.vpn;
import android.app.Instrumentation;
import android.content.*;
import android.os.Bundle;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;

/** Isolated updater failures and recovery, using no real update/subscription server. */
public final class UpdateRecoveryTest extends Instrumentation {
    final List<String> checks=new ArrayList<>();
    void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);checks.add("PASS "+label);}
    interface Operation { void run() throws Exception; }
    void reject(Operation operation,String label)throws Exception{
        try{operation.run();}catch(UpdateManifest.Untrusted expected){checks.add("PASS "+label);return;}
        throw new Exception(label);
    }
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){Bundle result=new Bundle();Context c=getTargetContext();SharedPreferences p=c.getSharedPreferences("clickhide.updates",0);Map<String,?> before=new HashMap<>(p.getAll());File json=new File(c.getCacheDir(),"update-recovery-fixture.json");try{
        check(AppInfo.UPDATE_URL.equals("https://updates.click-hide.ru/updates/latest.json"),"Production update endpoint uses RU host");
        check(AppUpdates.failureMessage(new UnknownHostException("synthetic secret")).contains("DNS"),"DNS failures have a specific message");
        check(AppUpdates.failureMessage(new SocketTimeoutException()).contains("вовремя"),"Timeout message suggests retry");
        check(AppUpdates.failureMessage(new IOException(new SSLHandshakeException("synthetic secret"))).contains("TLS"),"Nested TLS failure is identified");
        check(AppUpdates.failureMessage(new ConnectException()).contains("подключиться"),"Connection refusal is distinguished");
        check(AppUpdates.failureMessage(new Exception("Сервер обновлений вернул HTTP 503")).contains("503"),"HTTP error status remains visible");
        check(AppUpdates.failureMessage(new JSONException("synthetic")).contains("JSON"),"Invalid metadata is distinguished from connectivity");
        check(!AppUpdates.failureMessage(new IOException("synthetic secret")).contains("secret"),"Transport details do not leak to the update status");
        p.edit().clear().apply();long last=System.currentTimeMillis();p.edit().putLong("lastCheck",last).apply();
        try{AppUpdates.check(c,true,86400000L,url->{throw new UnknownHostException("fixture");});throw new Exception("Failed request accepted");}catch(Exception expected){check(expected.getMessage().contains("DNS")&&p.getString("error","").contains("DNS"),"Failed check stores the specific DNS reason");}
        check(p.getLong("lastCheck",0)==last,"Failed check preserves the previous success timestamp");
        check(!AppUpdates.due(p,false,true,86400000L,System.currentTimeMillis()),"Automatic retry observes the failure cooldown");
        check(AppUpdates.due(p,true,true,86400000L,System.currentTimeMillis()),"Manual retry bypasses the failure cooldown");
        p.edit().putLong("lastAttempt",System.currentTimeMillis()-AppUpdates.FAILURE_BACKOFF-1000).apply();
        check(AppUpdates.due(p,false,true,86400000L,System.currentTimeMillis()),"Failed check becomes due after five minutes");
        JSONObject release=new JSONObject().put("versionCode",900).put("versionName","Synthetic future").put("apkUrl","https://updates.example/fixture.apk").put("sha256",String.join("",Collections.nCopies(64,"a"))).put("size",12000).put("minSdk",26).put("notes","Local fixture");
        UpdateManifestFixture signing=new UpdateManifestFixture();
        String manifest=signing.sign(release);
        AppUpdates.ConnectionFactory connection=url->new FeatureTests.FakeConnection(url,json,null);
        java.nio.file.Files.writeString(json.toPath(),manifest);
        AppUpdates.Release r=AppUpdates.check(c,true,86400000L,connection,signing.key());
        check(r.versionCode==900&&p.getString("error","?").isEmpty(),"Successful retry caches a signed manifest");
        check(AppUpdates.cached(c,signing.key()).versionCode==900,"Cached envelope is verified again");
        check(!AppUpdates.due(p,false,true,86400000L,System.currentTimeMillis()),"Success returns to the daily automatic interval");
        JSONObject outer=new JSONObject(manifest).put("apkUrl","https://wrong.example/modified.apk").put("notes","Injected");
        AppUpdates.Release verified=AppUpdates.parseSigned(outer.toString(),signing.key());
        check(verified.apkUrl.equals(release.getString("apkUrl"))&&verified.notes.equals("Local fixture"),
                "Unsigned legacy fields cannot override signed metadata");
        reject(()->AppUpdates.parseSigned(manifest,UpdateManifest.TRUSTED_KEY),"Wrong signing key is rejected");
        JSONObject modified=new JSONObject(manifest);
        byte[] payload=java.util.Base64.getDecoder().decode(modified.getString("payload"));
        String tampered=new String(payload,java.nio.charset.StandardCharsets.UTF_8).replace("Local fixture","Injected");
        modified.put("payload",java.util.Base64.getEncoder().encodeToString(tampered.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        reject(()->AppUpdates.parseSigned(modified.toString(),signing.key()),"Modified signed notes are rejected");
        java.nio.file.Files.writeString(json.toPath(),signing.sign(new JSONObject(release.toString()).put("versionCode",899)));
        try {
            AppUpdates.check(c,true,86400000L,connection,signing.key());
            throw new IllegalStateException("Signed replay accepted");
        } catch (IOException rejected) {
            throw rejected;
        } catch (Exception rejected) {
            check(rejected.getMessage().contains("более старое")&&AppUpdates.cached(c,signing.key()).versionCode==900,
                    "Replay cannot replace a newer verified cache");
        }
        java.nio.file.Files.writeString(json.toPath(),release.toString());
        reject(()->AppUpdates.fetch("https://updates.example/latest.json",connection),"Network fetch refuses an unsigned legacy manifest");
        p.edit().putString("release",release.toString()).commit();
        check(AppUpdates.cached(c,signing.key())==null,"Old unsigned cache is ignored");
        File production=new File(c.getExternalFilesDir("qa"),"signed-android-release.json");
        if(production.isFile()){
            AppUpdates.Release real=AppUpdates.fetch("https://updates.example/latest.json",
                    url->new FeatureTests.FakeConnection(url,production,null));
            check(real.versionCode==AppUpdates.installedCode(c),"Production pin accepts the release package manifest");
        }
        File previous=new File(c.getExternalFilesDir("qa"),"previous-signed-android-release.json");
        if(previous.isFile()&&production.isFile()){
            String retired=java.nio.file.Files.readString(previous.toPath());
            reject(()->AppUpdates.parseSigned(retired,UpdateManifest.TRUSTED_KEY),"Incoming releases signed with the retired key are rejected");
            p.edit().putString("release",retired).putLong("lastCheck",System.currentTimeMillis()).remove("error").commit();
            check(AppUpdates.cached(c)==null,"The old cached signature is ignored after an APK upgrade");
            AppUpdates.Release current=AppUpdates.check(c,true,AppUpdates.OPEN_INTERVAL,
                    url->new FeatureTests.FakeConnection(url,production,null));
            check(AppUpdates.cached(c).versionCode==current.versionCode&&!AppUpdates.available(c,current),
                    "The updater replaces the retired signature and recognizes the installed version");
            File next=new File(c.getExternalFilesDir("qa"),"future-signed-android-release.json");
            if(next.isFile()){
                AppUpdates.Release future=AppUpdates.check(c,true,AppUpdates.OPEN_INTERVAL,
                        url->new FeatureTests.FakeConnection(url,next,null));
                check(AppUpdates.available(c,future)&&AppUpdates.cached(c).versionCode==future.versionCode,
                        "A later version signed by the new key is offered by the in-app updater");
            }
        }
        result.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" update recovery checks\n");
    }catch(Throwable failure){result.putString("stream",String.join("\n",checks)+"\nFAILED "+failure+"\n");}finally{json.delete();SharedPreferences.Editor edit=p.edit().clear();for(Map.Entry<String,?> v:before.entrySet()){Object value=v.getValue();if(value instanceof String)edit.putString(v.getKey(),(String)value);else if(value instanceof Long)edit.putLong(v.getKey(),(Long)value);else if(value instanceof Integer)edit.putInt(v.getKey(),(Integer)value);else if(value instanceof Boolean)edit.putBoolean(v.getKey(),(Boolean)value);else if(value instanceof Float)edit.putFloat(v.getKey(),(Float)value);}edit.commit();}finish(result.getString("stream","").contains("FAILED")?1:-1,result);}
}
