package app.aster.vpn;
import android.content.Context;
import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;

final class ProbeTests {
    final List<String> checks=new ArrayList<>();
    void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    static List<String> run(Context context)throws Exception{return new ProbeTests().execute(context);}
    List<String> execute(Context context)throws Exception{
        File qa=context.getExternalFilesDir("qa");File certificate=new File(qa,"probe-cert.pem"),key=new File(qa,"probe-key.pem");ExecutorService handlers=Executors.newCachedThreadPool();AtomicInteger received=new AtomicInteger(),active=new AtomicInteger(),peak=new AtomicInteger();
        SSLContext previous=SSLContext.getDefault();KeyStore keys=KeyStore.getInstance("PKCS12");try(InputStream in=new FileInputStream(new File(qa,"probe.p12"))){keys.load(in,"fixturepass".toCharArray());}KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,"fixturepass".toCharArray());TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);SSLContext fixtureTLS=SSLContext.getInstance("TLS");fixtureTLS.init(km.getKeyManagers(),tm.getTrustManagers(),null);
        try(ServerSocket http=new ServerSocket(0,20,InetAddress.getByName("127.0.0.1"));SSLServerSocket https=(SSLServerSocket)fixtureTLS.getServerSocketFactory().createServerSocket(0,20,InetAddress.getByName("127.0.0.1"))){
            handlers.execute(()->{while(!http.isClosed())try{Socket socket=http.accept();handlers.execute(()->serve(socket,handlers,received,active,peak,false));}catch(Exception ignored){}});
            handlers.execute(()->{while(!https.isClosed())try{Socket socket=https.accept();handlers.execute(()->serve(socket,handlers,received,active,peak,true));}catch(Exception ignored){}});
            int udpPort;try(DatagramSocket free=new DatagramSocket(0,InetAddress.getByName("127.0.0.1"))){udpPort=free.getLocalPort();}int socksPort;try(ServerSocket free=new ServerSocket(0)){socksPort=free.getLocalPort();}
            JSONObject tls=new JSONObject().put("enabled",true).put("server_name","localhost").put("certificate_path",certificate.getAbsolutePath()).put("key_path",key.getAbsolutePath());JSONObject inbound=new JSONObject().put("type","hysteria2").put("listen","127.0.0.1").put("listen_port",udpPort).put("ignore_client_bandwidth",true).put("users",new JSONArray().put(new JSONObject().put("password","hy2-fixture"))).put("obfs",new JSONObject().put("type","salamander").put("password","padding-fixture")).put("tls",tls);
            JSONObject socks=new JSONObject().put("type","socks").put("listen","127.0.0.1").put("listen_port",socksPort).put("users",new JSONArray().put(new JSONObject().put("username","fixture").put("password","fixture")));String config=new JSONObject().put("log",new JSONObject().put("disabled",true)).put("inbounds",new JSONArray().put(inbound).put(socks)).put("outbounds",new JSONArray().put(new JSONObject().put("type","direct").put("tag","direct"))).put("route",new JSONObject().put("final","direct")).toString();Libbox.checkConfig(config);CommandServer core=new CommandServer(new Handler(),new ProbePlatform(context));
            try{core.start();core.startOrReloadService(config,new OverrideOptions());check(true,"Real UDP-only Hysteria2 server with verified TLS and Salamander starts");
                List<Profile> profiles=new ArrayList<>();for(int i=0;i<3;i++){Profile p=Profile.parse("hy2://hy2-fixture@127.0.0.1:"+udpPort+"?sni=localhost&obfs=salamander&obfs-password=padding-fixture#HY2-"+i).get(0);p.config.getJSONObject("tls").put("certificate",new JSONArray(java.nio.file.Files.readAllLines(certificate.toPath())));profiles.add(p);}AppSettings settings=new AppSettings();settings.updateAuto=false;settings.backgroundUpdates=false;settings.pingTimeout=3000;settings.pingMethod="tcp";settings.pingUrl="http://127.0.0.1:"+http.getLocalPort()+"/probe";
                check(LatencyProbe.tcp("127.0.0.1",udpPort,500,1)==-1&&LatencyProbe.usesHttp(profiles.get(0),settings),"HY2 uses real GET when its TCP port is closed");Map<String,Long> results=new ConcurrentHashMap<>();long started=System.nanoTime();HttpProbeClient.measureMany(context,profiles,settings,results::put);long elapsed=(System.nanoTime()-started)/1000000;check(results.size()==3&&results.values().stream().allMatch(value->value>0),"All three native HY2/Salamander profiles pass GET: "+results);check(peak.get()>=2,"Profile GET checks overlap rather than waiting in a serial queue (peak="+peak+", elapsed="+elapsed+" ms)");check(received.get()==3,"Each HY2 profile sends one measured GET through QUIC without a warm-up");
                Profile bad=Profile.read(new JSONObject(profiles.get(0).json().toString()));bad.config.put("password","wrong-fixture");int before=received.get();check(HttpProbeClient.measure(context,bad,settings)==-1&&received.get()==before,"Invalid HY2 authentication cannot fall back to a direct GET");
                long begin=System.nanoTime();long measured;try(SocksHttp.Session prepared=new SocksHttp.Session(socksPort,"fixture","fixture","https://localhost:"+https.getLocalPort()+"/probe",12000,fixtureTLS.getSocketFactory())){measured=prepared.get(3000);}long total=(System.nanoTime()-begin)/1000000;check(measured>=75&&total-measured>=300,"GET RTT excludes delayed TLS setup while retaining actual HTTP response delay (GET="+measured+", total="+total+" ms)");
                long coldStart=System.nanoTime();long cold=SocksHttp.measure(socksPort,"fixture","fixture","https://localhost:"+https.getLocalPort()+"/probe",3000,1,null,fixtureTLS.getSocketFactory());long coldWall=(System.nanoTime()-coldStart)/1000000;check(cold>=75&&coldWall-cold>=300,"Proxy GET reports the HTTP response and keeps delayed TLS out of the number (HTTP="+cold+", wall="+coldWall+" ms)");
                long timed=System.nanoTime();check(SocksHttp.measure(socksPort,"fixture","fixture","https://localhost:"+https.getLocalPort()+"/probe",200,1,null,fixtureTLS.getSocketFactory())==-1&&(System.nanoTime()-timed)/1000000<1500,"Cold GET timeout bounds connection/TLS setup as well as the HTTP response");
            }finally{try{core.closeService();}catch(Exception ignored){}core.close();}
        }finally{SSLContext.setDefault(previous);handlers.shutdownNow();}
        return checks;
    }
    private static void serve(Socket socket,ExecutorService pool,AtomicInteger received,AtomicInteger active,AtomicInteger peak,boolean tls){try(Socket s=socket){s.setSoTimeout(10000);if(tls){Thread.sleep(400);((SSLSocket)s).startHandshake();}BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.US_ASCII));while(!Thread.currentThread().isInterrupted()){String request=in.readLine();if(request==null)return;String line;while((line=in.readLine())!=null&&!line.isEmpty()){}int concurrent=active.incrementAndGet();peak.accumulateAndGet(concurrent,Math::max);try{received.incrementAndGet();Thread.sleep(120);s.getOutputStream().write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: keep-alive\r\n\r\n".getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();}finally{active.decrementAndGet();}}}catch(Exception ignored){}}
    static final class Handler implements CommandServerHandler {public int connectSSHAgent(){return -1;}public SystemProxyStatus getSystemProxyStatus(){return new SystemProxyStatus();}public void setSystemProxyEnabled(boolean b){}public void serviceReload(){}public void serviceStop(){}public void triggerNativeCrash(){}public void writeDebugMessage(String s){}}
}
