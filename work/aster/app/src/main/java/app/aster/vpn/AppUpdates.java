package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.util.*;

/** TLS manifests, bounded APK download, SHA-256 and installed signing-certificate checks. */
final class AppUpdates {
    static final long MAX_APK=256L*1024*1024;
    private static final java.util.concurrent.ExecutorService checks=ResourceExecutors.fixed(1,"update-check");
    private static final java.util.concurrent.atomic.AtomicBoolean checking=new java.util.concurrent.atomic.AtomicBoolean();
    static final long OPEN_INTERVAL=60000L,FAILURE_BACKOFF=300000L;
    private static final Set<HttpsURLConnection> connections=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static void checkAsync(Context context){if(SettingsReset.inProgress||!checking.compareAndSet(false,true))return;Context app=context.getApplicationContext();checks.execute(()->{try{check(app,false,OPEN_INTERVAL,NETWORK);}catch(Exception ignored){}finally{checking.set(false);}});}
    static final class Release{int versionCode,minSdk=26;String versionName,apkUrl,sha256,notes;private String envelope;long size;JSONObject json()throws Exception{return new JSONObject().put("versionCode",versionCode).put("versionName",versionName).put("apkUrl",apkUrl).put("sha256",sha256).put("size",size).put("minSdk",minSdk).put("notes",notes);}}
    interface ConnectionFactory{HttpsURLConnection open(URL url)throws IOException;}
    static final ConnectionFactory NETWORK=url->(HttpsURLConnection)url.openConnection();
    static String failureMessage(Throwable error){if(error instanceof UpdateManifest.Untrusted)return error.getMessage();for(Throwable cause=error;cause!=null;cause=cause.getCause()){if(cause instanceof UnknownHostException)return "Не удалось определить адрес сервера обновлений (DNS). Проверьте подключение к сети.";if(cause instanceof SocketTimeoutException)return "Сервер обновлений не ответил вовремя. Повторите проверку.";if(cause instanceof javax.net.ssl.SSLException)return "Не удалось установить защищённое соединение с сервером обновлений (TLS). Проверьте дату устройства и сеть.";if(cause instanceof ConnectException)return "Не удалось подключиться к серверу обновлений. Проверьте сеть и повторите проверку.";}if(error instanceof org.json.JSONException)return "Сервер обновлений вернул некорректное описание версии (JSON). Повторите проверку позже.";String message=error==null?"":error.getMessage();if(message!=null&&(message.startsWith("Сервер обновлений вернул HTTP ")||message.startsWith("Ответ обновлений")||message.startsWith("Некорректное описание")||message.startsWith("Сервер предложил более старое обновление")||message.startsWith("Слишком много")||message.startsWith("Нужен HTTPS")))return message;return "Соединение с сервером обновлений прервано. Повторите проверку.";}
    static Release parse(String text)throws Exception{if(text.length()>128*1024)throw new Exception("Ответ обновлений слишком большой");return parse(JsonLimits.object(text,128*1024));}
    private static Release parse(JSONObject json)throws Exception{Release r=new Release();r.versionCode=json.getInt("versionCode");r.versionName=SubscriptionClient.message(json.getString("versionName"),64);r.apkUrl=json.getString("apkUrl");NetworkRules.webUrl(r.apkUrl,true);r.sha256=json.getString("sha256").toLowerCase(Locale.ROOT);r.size=json.optLong("size",0);r.minSdk=json.optInt("minSdk",26);r.notes=SubscriptionClient.message(json.optString("notes"),4000);if(r.versionCode<1||r.versionName.isEmpty()||!r.sha256.matches("[a-f0-9]{64}")||r.size<0||r.size>MAX_APK||r.minSdk<26)throw new Exception("Некорректное описание обновления");return r;}
    private static void interrupted()throws InterruptedIOException{if(SettingsReset.inProgress||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Операция отменена");}
    private static void close(HttpsURLConnection c){connections.remove(c);c.disconnect();}
    private static HttpsURLConnection open(String value,ConnectionFactory factory)throws Exception{String current=value;for(int i=0;i<6;i++){interrupted();URL url=NetworkRules.webUrl(current,true);HttpsURLConnection c=factory.open(url);connections.add(c);try{interrupted();c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("User-Agent",SubscriptionClient.USER_AGENT);int status=c.getResponseCode();if(status>=300&&status<400){String next=c.getHeaderField("Location");close(c);if(next==null)throw new Exception("Перенаправление без адреса");current=new URL(url,next).toExternalForm();continue;}if(status!=200)throw new Exception("Сервер обновлений вернул HTTP "+status);return c;}catch(Exception failure){close(c);throw failure;}}throw new Exception("Слишком много перенаправлений");}
    static Release parseSigned(String text,PublicKey key)throws Exception{
        Release release=parse(UpdateManifest.verify(text,key));
        release.envelope=text;
        return release;
    }
    static Release fetch(String source,ConnectionFactory factory)throws Exception{
        return fetch(source,factory,UpdateManifest.TRUSTED_KEY);
    }
    static Release fetch(String source,ConnectionFactory factory,PublicKey key)throws Exception{
        HttpsURLConnection c=open(source,factory);
        try {
            if (c.getContentLengthLong() > UpdateManifest.MAX_ENVELOPE) throw new IOException("Ответ обновлений слишком большой");
            try(InputStream in=c.getInputStream()){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){interrupted();if(out.size()+n>UpdateManifest.MAX_ENVELOPE)throw new Exception("Ответ обновлений слишком большой");out.write(b,0,n);}interrupted();return parseSigned(out.toString("UTF-8"),key);}
        } finally {close(c);}
    }
    static Release check(Context context,boolean manual)throws Exception{return check(context,manual,AppSettings.load(context).updateIntervalHours*3600000L,NETWORK);}
    static boolean due(android.content.SharedPreferences prefs,boolean manual,boolean enabled,long interval,long now){if(manual)return true;if(!enabled)return false;String error=prefs.getString("error","");long previous=prefs.getLong(error.isEmpty()?"lastCheck":"lastAttempt",0);long cooldown=error.isEmpty()?interval:FAILURE_BACKOFF;return previous==0||now<previous||now-previous>=cooldown;}
    static Release check(Context context,boolean manual,long interval,ConnectionFactory factory)throws Exception{
        return check(context,manual,interval,factory,UpdateManifest.TRUSTED_KEY);
    }
    static synchronized Release check(Context context,boolean manual,long interval,ConnectionFactory factory,PublicKey key)throws Exception{
        interrupted();AppSettings settings=AppSettings.load(context);android.content.SharedPreferences prefs=context.getSharedPreferences("clickhide.updates",0);long now=System.currentTimeMillis();Release previous=cached(context,key);
        if(previous==null&&prefs.contains("release"))prefs.edit().remove("release").remove("lastCheck").apply();
        if(!due(prefs,manual,settings.updateAuto,interval,now))return previous;prefs.edit().putLong("lastAttempt",now).apply();Exception failure=null;
        for(String source:Arrays.asList(settings.updateUrl,settings.updateMirrorUrl)){if(source.trim().isEmpty())continue;try{Release release=fetch(source,factory,key);interrupted();
            if(previous!=null&&(release.versionCode<previous.versionCode
                    || release.versionCode==previous.versionCode&&!release.sha256.equals(previous.sha256))){
                throw new IOException("Сервер предложил более старое обновление или изменённую сборку.");
            }
            prefs.edit().putLong("lastCheck",now).putString("release",release.envelope).putString("error","").apply();if(available(context,release))notifyAvailable(context,release);else if(release.versionCode<=installedCode(context)){ready(context).delete();prefs.edit().remove("readyRelease").apply();NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(manager!=null)manager.cancel(41);}return release;}catch(Exception e){interrupted();if(!(failure instanceof UpdateManifest.Untrusted))failure=e;}}
        interrupted();String message=failureMessage(failure);prefs.edit().putString("error",message).apply();TunnelService.log("Ошибка проверки обновления: "+message+" ["+(failure==null?"unknown":failure.getClass().getSimpleName())+"]");throw new Exception(message,failure);
    }
    static boolean available(Context context,Release release){try{return release!=null&&release.versionCode>installedCode(context)&&release.minSdk<=Build.VERSION.SDK_INT;}catch(Exception unavailable){return false;}}
    static Release cached(Context context){return cached(context,UpdateManifest.TRUSTED_KEY);}
    static Release cached(Context context,PublicKey key){
        try{return parseSigned(context.getSharedPreferences("clickhide.updates",0).getString("release",""),key);}
        catch(Exception none){return null;}
    }
    static int installedCode(Context context)throws Exception{return context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionCode;}
    static File ready(Context context){return new File(context.getCacheDir(),"updates/ready.apk");}
    private static String releaseKey(Release release){return release.versionCode+":"+release.sha256;}
    static boolean hasReady(Context context,Release release){if(release==null)return false;android.content.SharedPreferences prefs=context.getSharedPreferences("clickhide.updates",0);File apk=ready(context);return releaseKey(release).equals(prefs.getString("readyRelease",""))&&apk.isFile()&&apk.length()==prefs.getLong("readySize",-1)&&apk.lastModified()==prefs.getLong("readyTime",-1);}
    static void verifyReady(Context context,Release release)throws Exception{File apk=ready(context);if(apk.length()>MAX_APK)throw new IOException("APK превышает допустимый размер");if(release.size>0&&apk.length()!=release.size)throw new IOException("APK загружен не полностью");MessageDigest hash=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(apk)){byte[] bytes=new byte[65536];int n;while((n=in.read(bytes))!=-1){interrupted();hash.update(bytes,0,n);}}if(!hex(hash.digest()).equals(release.sha256))throw new IOException("Контрольная сумма APK не совпала");verifyArchive(context,apk,release);}
    static synchronized File download(Context context,Release release,ConnectionFactory factory,java.util.function.LongConsumer progress)throws Exception{
        interrupted();if(hasReady(context,release)){try{verifyReady(context,release);return ready(context);}catch(InterruptedIOException cancelled){throw cancelled;}catch(Exception corrupt){context.getSharedPreferences("clickhide.updates",0).edit().remove("readyRelease").apply();}}
        if(release.minSdk>Build.VERSION.SDK_INT)throw new Exception("Обновление требует более новую версию Android");File ready=ready(context),directory=ready.getParentFile();if(!directory.exists()&&!directory.mkdirs())throw new IOException("Не удалось создать каталог загрузки");File partial=new File(directory,"download.part.apk");HttpsURLConnection c=open(release.apkUrl,factory);MessageDigest hash=MessageDigest.getInstance("SHA-256");long total=0;
        try{long length=c.getContentLengthLong();if(length>MAX_APK||(release.size>0&&length>0&&length!=release.size))throw new Exception("Размер APK не совпадает с описанием");try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(partial)){byte[] bytes=new byte[65536];int n;while((n=in.read(bytes))!=-1){interrupted();total+=n;if(total>MAX_APK)throw new Exception("APK превышает 256 МБ");if(release.size>0&&total>release.size)throw new IOException("Размер APK превышает указанный в описании");out.write(bytes,0,n);hash.update(bytes,0,n);if(progress!=null)progress.accept(total);}out.getFD().sync();}
            interrupted();if(release.size>0&&total!=release.size)throw new Exception("APK загружен не полностью");if(!hex(hash.digest()).equals(release.sha256))throw new Exception("Контрольная сумма APK не совпала");verifyArchive(context,partial,release);interrupted();
            java.nio.file.Files.move(partial.toPath(), ready.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            context.getSharedPreferences("clickhide.updates",0).edit().putString("readyRelease",releaseKey(release)).putLong("readySize",ready.length()).putLong("readyTime",ready.lastModified()).apply();return ready;
        }finally{close(c);if(partial.exists())partial.delete();}
    }
    static void cancelForReset(){for(HttpsURLConnection connection:connections)connection.disconnect();synchronized(AppUpdates.class){/* Wait for cancelled writes before deleting files. */}}
    static void verifyArchive(Context context,File apk,Release release)throws Exception{PackageManager pm=context.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags),installed=pm.getPackageInfo(context.getPackageName(),flags);if(candidate==null||!context.getPackageName().equals(candidate.packageName))throw new Exception("APK предназначен для другого приложения");if(candidate.versionCode!=release.versionCode||candidate.versionCode<=installed.versionCode)throw new Exception("APK не содержит указанную новую версию");if(!certificates(candidate).equals(certificates(installed)))throw new Exception("Подпись APK отличается от установленного ClickHide");}
    private static Set<String> certificates(PackageInfo info)throws Exception{Signature[] signatures=Build.VERSION.SDK_INT>=28&&info.signingInfo!=null?info.signingInfo.getApkContentsSigners():info.signatures;Set<String> values=new HashSet<>();if(signatures!=null)for(Signature s:signatures)values.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));if(values.isEmpty())throw new Exception("Не найдена подпись приложения");return values;}
    static String hex(byte[] bytes){StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    static Intent installer(Context context, Release release){
        Uri uri=new Uri.Builder().scheme("content").authority(context.getPackageName()+".updates")
                .appendPath("apk").appendPath(releaseKey(release)).build();
        Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("ClickHide APK",uri));return intent;
    }
    static Release readyForUri(Context context, Uri uri) {
        if (uri == null || uri.getPathSegments().size() != 2 || !"apk".equals(uri.getPathSegments().get(0))) return null;
        String key = uri.getLastPathSegment();
        if (key == null || !key.matches("[0-9]{1,10}:[a-f0-9]{64}")) return null;
        Release release = new Release();
        try { release.versionCode = Integer.parseInt(key.substring(0, key.indexOf(':'))); }
        catch (NumberFormatException invalid) { return null; }
        release.sha256 = key.substring(key.indexOf(':')+1);
        release.size = context.getSharedPreferences("clickhide.updates",0).getLong("readySize",-1);
        return release.size > 0 && hasReady(context, release) ? release : null;
    }
    private static void notifyAvailable(Context context,Release release){android.content.SharedPreferences prefs=context.getSharedPreferences("clickhide.updates",0);if(prefs.getInt("notified",0)==release.versionCode)return;NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(manager==null||!manager.areNotificationsEnabled())return;manager.createNotificationChannel(new NotificationChannel("updates","Обновления ClickHide",NotificationManager.IMPORTANCE_DEFAULT));Intent open=new Intent(context,SettingsActivity.class).putExtra("page","updates");PendingIntent intent=PendingIntent.getActivity(context,41,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);try{manager.notify(41,new Notification.Builder(context,"updates").setSmallIcon(R.drawable.ic_aster).setContentTitle("Доступна ClickHide "+release.versionName).setContentText("Нажмите, чтобы посмотреть изменения и скачать обновление").setContentIntent(intent).setAutoCancel(true).build());prefs.edit().putInt("notified",release.versionCode).apply();}catch(SecurityException denied){}}
}
