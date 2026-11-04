package app.aster.vpn;
import android.content.Context;
import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Synthetic local TUIC v5 and HTTP method tests. Never contacts provider accounts. */
final class DualPlatformTests {
    private final List<String> checks=new ArrayList<>();
    private void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    private void reject(String input,String label)throws Exception{boolean bad=false;try{Profile.parse(input);}catch(Exception e){bad=true;}check(bad,label);}
    static List<String> run(Context c)throws Exception{return new DualPlatformTests().runTests(c);}
    private List<String> runTests(Context c)throws Exception{
        String id="e7b954d2-71c7-44fb-a1da-d581b56ed181";
        Profile p=Profile.parse("tuic://"+id+":p%3Aa%2Bss@vpn.example:443?sni=example.com&alpn=h3&congestion_control=bbr&udp_relay_mode=quic#TUIC").get(0);
        check(p.protocol.equals("tuic")&&p.config.getString("password").equals("p:a+ss")&&p.config.getJSONObject("tls").getJSONArray("alpn").getString(0).equals("h3"),"TUIC v5 credentials and ALPN survive import");
        check(Profile.parse(new JSONObject().put("outbounds",new JSONArray().put(p.config)).toString()).get(0).protocol.equals("tuic"),"TUIC JSON subscription import");
        check(ImportLink.parse("clickhide://import?url="+android.net.Uri.encode("tuic://"+id+":secret@vpn.example:443")).value.startsWith("tuic://"),"TUIC QR and deep-link import");
        check(p.description().equals("TUIC / QUIC / TLS"),"TUIC server subtitle");
        reject("tuic://token@vpn.example:443","Legacy TUIC v4 token rejected");reject("tuic://bad:password@vpn.example:443","Invalid TUIC UUID rejected");reject("tuic://"+id+":password@vpn.example:443?insecure=1","TUIC cannot disable certificate verification");reject("tuic://"+id+":password@vpn.example:443?udp_relay_mode=bad","Invalid TUIC UDP relay rejected");
        AppSettings old=AppSettings.read(new JSONObject().put("pingMethod","http"));old.validate();check(old.pingMethod.equals("http"),"Old GET preference is preserved");AppSettings head=new AppSettings();head.pingMethod="head";head.validate();check(AppSettings.read(head.json()).pingMethod.equals("head")&&LatencyProbe.usesHttp(p,head),"HEAD setting is saved and uses the proxy");check(LatencyProbe.usesHttp(p,AppSettings.read(new JSONObject().put("pingMethod","tcp"))),"UDP-only TUIC never uses TCP reachability as a proxy ping");
        ManualProfile manual=new ManualProfile();manual.protocol="tuic";manual.server="vpn.example";manual.username=id;manual.password="fixture-secret";check(manual.build().protocol.equals("tuic"),"Manual TUIC profile");Libbox.checkConfig(ConfigBuilder.build(p,0,"",""));check(true,"Real libbox validates TUIC full TUN configuration");
        AppSettings legacy=AppSettings.read(new JSONObject().put("theme","dark"));legacy.validate();check(!legacy.fragmentEnabled&&!legacy.muxEnabled&&!legacy.noiseEnabled,"Old settings keep transport tweaks disabled");
        AppSettings tweaks=new AppSettings();tweaks.fragmentEnabled=true;tweaks.fragmentPackets="1-3";tweaks.fragmentSplitMin=25;tweaks.fragmentSplitMax=50;tweaks.muxEnabled=true;tweaks.muxTcp=-1;tweaks.muxUdp=1024;tweaks.muxQuic="skip";tweaks.validate();
        AppSettings restored=AppSettings.read(tweaks.json());check(restored.fragmentEnabled&&restored.muxEnabled&&restored.muxTcp==-1&&restored.fragmentSplitMax==50&&restored.muxQuic.equals("skip"),"New transport preferences round-trip through backup JSON");
        Profile x=Profile.parse("vless://"+id+"@vpn.example:443?type=grpc&security=tls#Fixture").get(0);JSONObject core=Sidecar.xrayConfig(x,tweaks,23345,"fixture","secret");
        check(core.getJSONArray("outbounds").getJSONObject(1).getJSONObject("settings").getJSONObject("fragment").getString("maxSplit").equals("25-50")&&core.getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux").getString("xudpProxyUDP443").equals("skip"),"Fragment maxSplit and QUIC Mux policy reach Xray config");
        boolean bad=false;try{AppSettings invalid=new AppSettings();invalid.noisePacket="0-8192";invalid.validate();}catch(Exception expected){bad=true;}check(bad,"Zero random noise length rejected");
        bad=false;try{AppSettings invalid=new AppSettings();invalid.noiseEnabled=true;Sidecar.xrayConfig(x,invalid,23345,"fixture","secret");}catch(Exception expected){bad=true;}check(bad,"TCP profile cannot silently claim to send UDP noise");
        Profile kcp=Profile.parse("vless://"+id+"@vpn.example:443?type=kcp&security=tls#KCP").get(0);AppSettings noise=new AppSettings();noise.noiseEnabled=true;JSONObject nc=Sidecar.xrayConfig(kcp,noise,23345,"fixture","secret");check(nc.getJSONArray("outbounds").getJSONObject(1).getJSONObject("settings").getJSONArray("noises").getJSONObject(0).getString("type").equals("rand"),"mKCP noise generates the supported Xray UDP noise config");
        local(c,id);return checks;
    }
    private void local(Context c,String id)throws Exception{
        File qa=c.getExternalFilesDir("qa");ExecutorService workers=Executors.newCachedThreadPool();AtomicInteger gets=new AtomicInteger(),heads=new AtomicInteger();
        try(ServerSocket endpoint=new ServerSocket(0,20,InetAddress.getByName("127.0.0.1"))){
            workers.execute(()->{while(!endpoint.isClosed())try{Socket socket=endpoint.accept();workers.execute(()->{try(Socket accepted=socket){accepted.setSoTimeout(4000);BufferedReader in=new BufferedReader(new InputStreamReader(accepted.getInputStream(),StandardCharsets.US_ASCII));String first=in.readLine();if(first==null)return;String line;while((line=in.readLine())!=null&&!line.isEmpty()){}boolean head=first.startsWith("HEAD ");if(head)heads.incrementAndGet();else if(first.startsWith("GET "))gets.incrementAndGet();else return;Thread.sleep(80);accepted.getOutputStream().write((head?"HTTP/1.1 200 OK\r\nContent-Length: 9999\r\nConnection: close\r\n\r\n":"HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));}catch(Exception ignored){}});}catch(Exception ignored){}});
            int port;try(DatagramSocket free=new DatagramSocket(0,InetAddress.getByName("127.0.0.1"))){port=free.getLocalPort();}
            JSONObject tls=new JSONObject().put("enabled",true).put("certificate_path",new File(qa,"probe-cert.pem").getAbsolutePath()).put("key_path",new File(qa,"probe-key.pem").getAbsolutePath()).put("alpn",new JSONArray().put("h3"));JSONObject inbound=new JSONObject().put("type","tuic").put("listen","127.0.0.1").put("listen_port",port).put("users",new JSONArray().put(new JSONObject().put("uuid",id).put("password","fixture-secret"))).put("tls",tls);String config=new JSONObject().put("log",new JSONObject().put("disabled",true)).put("inbounds",new JSONArray().put(inbound)).put("outbounds",new JSONArray().put(new JSONObject().put("type","direct"))).toString();Libbox.checkConfig(config);
            CommandServer core=new CommandServer(new ProbeTests.Handler(),new ProbePlatform(c));try{core.start();core.startOrReloadService(config,new OverrideOptions());Profile profile=Profile.parse("tuic://"+id+":fixture-secret@127.0.0.1:"+port+"?sni=localhost&alpn=h3").get(0);profile.config.getJSONObject("tls").put("certificate",new JSONArray(java.nio.file.Files.readAllLines(new File(qa,"probe-cert.pem").toPath())));AppSettings s=new AppSettings();s.pingTimeout=3000;s.pingUrl="http://127.0.0.1:"+endpoint.getLocalPort()+"/probe";s.updateAuto=false;s.backgroundUpdates=false;
                check(LatencyProbe.tcp("127.0.0.1",port,500,1)==-1,"TUIC local server is UDP-only");for(String method:Arrays.asList("http","head")){s.pingMethod=method;for(int cycle=0;cycle<2;cycle++)check(HttpProbeClient.measure(c,profile,s)>=80,"TUIC carries Proxy "+(method.equals("head")?"HEAD":"GET")+" with verified TLS, cycle "+(cycle+1));}check(gets.get()==2&&heads.get()==2,"Server receives actual GET and HEAD; no direct fallback");Profile wrong=Profile.read(new JSONObject(profile.json().toString()));wrong.config.put("password","wrong-fixture");s.pingMethod="head";int before=heads.get();check(HttpProbeClient.measure(c,wrong,s)==-1&&heads.get()==before,"Wrong TUIC authentication cannot send direct HEAD");check(!CoreLog.safe(profile,"tuic://"+id+":fixture-secret@localhost").contains("fixture-secret"),"TUIC secrets are redacted");
            }finally{try{core.closeService();}catch(Exception ignored){}core.close();}
        }finally{workers.shutdownNow();}
    }
}
