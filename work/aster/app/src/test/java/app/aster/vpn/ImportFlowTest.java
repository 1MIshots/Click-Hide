package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.view.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Actual TLS subscription import from external intents, without production credentials. */
public final class ImportFlowTest extends Instrumentation {
    private MainActivity main;private final List<String> checks=new ArrayList<>();
    private final AtomicInteger downloads=new AtomicInteger(),limits=new AtomicInteger(),apiCalls=new AtomicInteger();
    private final AtomicBoolean allowed=new AtomicBoolean();private final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
    private final List<String> hwids=new CopyOnWriteArrayList<>(),agents=new CopyOnWriteArrayList<>();
    private String success,limit;private ExecutorService handlers=Executors.newCachedThreadPool();
    public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    private void await(java.util.function.BooleanSupplier ready,long millis)throws Exception{long until=SystemClock.elapsedRealtime()+millis;while(!ready.getAsBoolean()&&SystemClock.elapsedRealtime()<until)Thread.sleep(50);if(!ready.getAsBoolean())throw new Exception("Automatic import timed out");waitForIdleSync();}
    private void open(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW,Uri.parse("clickhide://import?url="+Uri.encode(url)))
                .setPackage(getTargetContext().getPackageName()).addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getTargetContext().startActivity(intent);
    }
    private boolean visible(){try{java.lang.reflect.Field flag=MainActivity.class.getDeclaredField("uiVisible");flag.setAccessible(true);return flag.getBoolean(main);}catch(Exception failure){return false;}}
    private boolean contains(String text){boolean[] result={false};runOnMainSync(()->result[0]=UiReleaseTest.text(main.getWindow().getDecorView(),text)!=null);return result[0];}
    private ProfileStore.State state(){try{return new ProfileStore(getTargetContext()).loadState();}catch(Exception failure){throw new RuntimeException(failure);}}
    private void serve(Socket socket){try(Socket connection=socket){connection.setSoTimeout(8000);BufferedReader in=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.US_ASCII));String first=in.readLine(),line;Map<String,String> headers=new HashMap<>();while((line=in.readLine())!=null&&!line.isEmpty()){int at=line.indexOf(':');if(at>0)headers.put(line.substring(0,at).toLowerCase(Locale.ROOT),line.substring(at+1).trim());}hwids.add(headers.getOrDefault("x-hwid",""));agents.add(headers.getOrDefault("user-agent",""));String path=first.split(" ")[1];String body=success;if(path.startsWith("/api/"))apiCalls.incrementAndGet();else if(path.equals("/sub/automatic")){downloads.incrementAndGet();entered.countDown();release.await(8,TimeUnit.SECONDS);}else if(path.equals("/sub/limit")){limits.incrementAndGet();if(!allowed.get())body=limit;}byte[] payload=body.getBytes(StandardCharsets.UTF_8);OutputStream out=connection.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: "+payload.length+"\r\nConnection: close\r\nprofile-update-interval: 1\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(payload);out.flush();}catch(Exception ignored){}}
    public void onStart(){Bundle output=new Bundle();Context context=getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.State before=null;AppSettings old=AppSettings.load(context);String selected=store.selected();SSLSocketFactory previous=HttpsURLConnection.getDefaultSSLSocketFactory();SSLServerSocket server=null;try{
        before=store.loadState();AppSettings settings=new AppSettings();settings.backgroundUpdates=false;settings.updateAuto=false;settings.save(context);store.replaceState(new ProfileStore.State());String hwid=ClientIdentity.initialize(context).hwid;
        List<String> nodes=new ArrayList<>();for(int i=0;i<3;i++)nodes.add("anytls://auto-fixture-"+i+"@vpn.example:443#Auto-server-"+i);success=Base64.encodeToString(String.join("\n",nodes).getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);limit=Base64.encodeToString(("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@notice.example:1?security=none&type=tcp#"+Uri.encode("🇦🇱 Превышен лимит устройств")).getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
        KeyStore keys=KeyStore.getInstance("PKCS12");try(InputStream in=new FileInputStream(new File(context.getExternalFilesDir("qa"),"probe.p12"))){keys.load(in,"fixturepass".toCharArray());}KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,"fixturepass".toCharArray());TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);SSLContext tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),null);HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());server=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket(0,10,InetAddress.getByName("127.0.0.1"));final SSLServerSocket listener=server;handlers.execute(()->{while(!listener.isClosed())try{Socket client=listener.accept();handlers.execute(()->serve(client));}catch(Exception ignored){}});String base="https://localhost:"+server.getLocalPort();
        main=(MainActivity)startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();runOnMainSync(()->UiReleaseTest.desc(main.getWindow().getDecorView(),"Настройки").performClick());waitForIdleSync();check(contains("Настройки"),"Fixture starts from settings to verify navigation to home");open(base+"/sub/automatic");check(entered.await(5,TimeUnit.SECONDS),"Website deep link starts HTTPS import without pressing Add");await(()->visible()&&state().subscriptions.size()==1,5000);await(()->contains("Обновляем…"),5000);check(contains("Обновляем…"),"Saved subscription appears on home while its download is pending");check(contains(AppInfo.DISPLAY_NAME),"Website import returns to home from the settings tab");
        open(base+"/sub/automatic");await(this::visible,5000);Thread.sleep(250);check(state().subscriptions.size()==1&&downloads.get()==1,"Repeated website or Telegram link joins one subscription and download");release.countDown();await(()->state().profiles.size()==3,5000);await(()->contains("Auto-server-2"),5000);check(contains("Auto-server-0")&&contains("Auto-server-1")&&contains("Auto-server-2"),"All downloaded servers become visible automatically on home");
        open(base+"/sub/automatic");await(this::visible,5000);Thread.sleep(300);check(downloads.get()==1&&state().subscriptions.size()==1,"Reopening an imported subscription does not duplicate it or refetch its cache");
        open(base+"/sub/limit");await(()->visible()&&state().subscriptions.size()==2,5000);await(()->state().subscriptions.stream().anyMatch(s->s.lastError.contains("лимит устройств")),5000);check(contains(Profile.DEVICE_LIMIT_MESSAGE),"Provider device-limit response is shown explicitly on home");check(apiCalls.get()==0&&limits.get()==1,"Device-limit import makes one request and does not bypass the limit through an API");check(state().profiles.size()==3,"Blocked import preserves the previous subscription cache");
        allowed.set(true);open(base+"/sub/limit");await(()->state().subscriptions.stream().filter(s->s.url.endsWith("/limit")).anyMatch(s->s.lastUpdated>0&&s.lastError.isEmpty()),5000);check(limits.get()==2&&state().subscriptions.size()==2,"After the limit is freed the same link retries its saved subscription");check(!hwids.isEmpty()&&hwids.stream().allMatch(hwid::equals)&&ClientIdentity.get().hwid.equals(hwid),"Website, Telegram-style reopen and retry all retain the same installation HWID");check(agents.stream().allMatch(AppInfo.USER_AGENT::equals),"Every automatic import sends the current ClickHide User-Agent");
        output.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" automatic import checks\n");
    }catch(Throwable failure){output.putString("stream",String.join("\n",checks)+"\nFAILED "+failure+"\n");}finally{release.countDown();if(server!=null)try{server.close();}catch(Exception ignored){}handlers.shutdownNow();HttpsURLConnection.setDefaultSSLSocketFactory(previous);if(main!=null)runOnMainSync(main::finish);try{if(before!=null)store.replaceState(before);store.select(selected);old.save(context);}catch(Exception ignored){}}finish(output.getString("stream","").contains("FAILED")?1:-1,output);}
}
