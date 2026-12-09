package app.aster.vpn;
import android.content.*;
import android.os.ParcelFileDescriptor;
import io.nekohasekai.libbox.Libbox;
import org.json.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Local TLS fixtures exercise full proxy probes without contacting a user's subscription. */
final class FeatureTests {
    final List<String> checks=new ArrayList<>();
    void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    interface Action{void run()throws Exception;}
    void reject(Action action,String label)throws Exception{boolean denied=false;try{action.run();}catch(Exception expected){denied=true;}check(denied,label);}
    static List<String> run(Context context)throws Exception{FeatureTests t=new FeatureTests();t.config(context);t.http(context);t.updates(context);return t.checks;}
    void config(Context context)throws Exception{
        AppSettings s=new AppSettings();s.backgroundUpdates=false;s.updateAuto=false;s.keepAwake=true;s.speedNotification=true;s.muxTcp=12;s.muxUdp=24;s.xrayIdle=250;s.udpTimeout=90;s.excludedRoutes.add("10.0.0.0/8");s.excludedRoutes.add("fd00::/8");s.routingEnabled=true;s.directDomains.add("*.direct.example");s.proxyDomains.add("proxy.example");s.blockDomains.add("blocked.example");
        AppSettings round=AppSettings.read(s.json());check(round.keepAwake&&round.speedNotification&&round.excludedRoutes.isEmpty()&&!round.routingEnabled&&round.directDomains.isEmpty()&&round.muxTcp==12&&round.udpTimeout==90,"Tunnel/Mux preferences persist and removed routing rules are disabled");
        reject(()->NetworkRules.cidr("127.1/8"),"CIDR rejects abbreviated IPv4");reject(()->NetworkRules.cidr("999.1.2.3/24"),"CIDR rejects invalid IPv4");reject(()->NetworkRules.cidr("example.com/8"),"CIDR rejects DNS names");reject(()->NetworkRules.webUrl("http://example.com/latest.json",true),"Update channel requires HTTPS");reject(()->NetworkRules.webUrl("https://user:pass@example.com/",false),"Probe URL rejects embedded credentials");
        check(NetworkRules.domain("*.пример.рф").startsWith("xn--"),"Domain routing normalizes wildcard and IDN");
        for(String preset:Arrays.asList("cloudflare","google","quad9")){AppSettings dns=new AppSettings();DnsPresets.apply(preset,dns);dns.validate();JSONObject config=new JSONObject(ConfigBuilder.build(Profile.parse("anytls://fixture@vpn.example:443").get(0),0,"","",dns));JSONObject remote=config.getJSONObject("dns").getJSONArray("servers").getJSONObject(0);check(DnsPresets.selected(dns).equals(preset)&&remote.getString("type").equals("https")&&remote.getString("detour").equals("proxy")&&remote.getJSONObject("tls").getString("server_name").equals(dns.dnsName),"DNS preset uses verified DoH through proxy: "+preset);Libbox.checkConfig(config.toString());check(true,"Native core accepts DNS preset "+preset);}
        AppSettings appearance=new AppSettings();appearance.theme="forest";appearance.textScale=110;appearance.dynamicColors=true;appearance.connectionPosition="card";appearance.haptics=false;AppSettings restored=AppSettings.read(appearance.json());check(restored.textScale==110&&restored.dynamicColors&&!restored.haptics&&restored.connectionPosition.equals("card")&&restored.theme.equals("forest"),"New appearance settings survive serialization and backup loading");
        AppSettings custom=new AppSettings();custom.theme="midnight";custom.accent=Appearance.CUSTOM;custom.customAccent="#FF00AA";custom.cornerRadius=28;custom.connectionStyle="outline";custom.appIcon="mint";custom.reduceMotion=true;custom.validate();AppSettings customLoaded=AppSettings.read(custom.json());check(customLoaded.theme.equals("midnight")&&customLoaded.accent.equals("custom")&&customLoaded.customAccent.equals("#FF00AA")&&customLoaded.cornerRadius==28&&customLoaded.connectionStyle.equals("outline")&&customLoaded.appIcon.equals("mint")&&customLoaded.reduceMotion,"Custom accent, new theme, corners, button style, icon and reduced motion survive serialization");
        check(Appearance.luminance(Appearance.accentFor(Appearance.CUSTOM,"#FFFF00",true))<=.32f&&Appearance.luminance(Appearance.accentFor(Appearance.CUSTOM,"#101060",false))>=.38f,"Custom accent stays readable on light and dark themes");
        for(String bad:new String[]{"#12345","red","#GGGGGG"}){AppSettings invalid=new AppSettings();invalid.accent=Appearance.CUSTOM;invalid.customAccent=bad;boolean rejected=false;try{invalid.validate();}catch(Exception expected){rejected=true;}check(rejected,"Invalid custom accent is rejected: "+bad);}
        for(String theme:Appearance.THEMES){AppSettings themed=new AppSettings();themed.theme=theme;themed.validate();}
        Profile p=Profile.parse("anytls://fixture@vpn.example:443#AnyTLS").get(0);ProfileStore.ProxyIdentity identity=new ProfileStore(context).proxyIdentity();check(identity.password.length()>=32&&new ProfileStore(context).proxyIdentity().password.equals(identity.password),"Local proxy credentials are stable and stored encrypted");
        for (String key : Arrays.asList("certificate_path", "client_certificate_path", "client_key_path")) {
            JSONObject tls = p.config.getJSONObject("tls");
            tls.put(key, "/fixture/never-read.pem");
            reject(() -> Profile.parse(p.config.toString()), "Imported sing-box TLS rejects " + key);
            reject(p::validate, "Stored sing-box TLS rejects " + key);
            tls.remove(key);
        }
        var clip = Ui.sensitiveClip("Fixture", "synthetic");
        check(clip.getDescription().getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)
                && "synthetic".contentEquals(clip.getItemAt(0).getText()), "Sensitive copy keeps the value and hides the preview");
        Profile mismatched = Profile.read(p.json().put("protocol", "tuic"));
        reject(mismatched::validate, "Stored protocol must match the native outbound type");
        for(String mode:Arrays.asList("tun","both","proxy")){s.tunnelMode=mode;s.blockUdp=true;String raw=ConfigBuilder.build(p,0,"","",s,identity);Libbox.checkConfig(raw);JSONObject built=new JSONObject(raw);check(built.getJSONArray("inbounds").length()==(mode.equals("tun")?1:mode.equals("both")?3:2),"JNI accepts "+mode+" with UDP blocking, domain rules and CIDRs");}
        s.proxyBindLan=true;s.socksAuth=false;reject(s::validate,"LAN proxy cannot run with missing authentication");s.proxyBindLan=false;s.socksAuth=true;
        for(Profile nativeProfile:Arrays.asList(p,Profile.parse("naive+https://user:pass@vpn.example:443").get(0),Profile.parse("hy2://pass@vpn.example:443").get(0))) {Libbox.checkConfig(ConfigBuilder.probe(nativeProfile,null,23456,"probe","secret"));check(true,"JNI accepts no-TUN HTTP probe for "+nativeProfile.label());}
        Profile xray=Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@vpn.example:443?type=grpc&serviceName=test&security=tls&sni=vpn.example").get(0);s.fragmentEnabled=true;s.muxEnabled=true;s.xrayBufferKB=32;JSONObject built=Sidecar.xrayConfig(xray,s,12345,"test","test");check(built.getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux").getInt("concurrency")==12&&built.getJSONObject("policy").getJSONObject("levels").getJSONObject("0").getInt("bufferSize")==32,"Xray receives Mux concurrency and buffer policy");try(Sidecar sidecar=new Sidecar(context)){sidecar.start(xray,s);check(sidecar.alive(),"Native Xray starts with fragmentation, Mux, idle and buffer settings");}
        Profile xhttp=Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@vpn.example:443?type=xhttp&security=tls&sni=vpn.example").get(0);reject(()->Sidecar.xrayConfig(xhttp,s,12345,"test","test"),"Incompatible XHTTP plus Mux reports an explicit error");check(xray.description().equals("VLESS / gRPC / TLS"),"Server subtitle contains protocol, transport and security");
        JSONObject tls = xray.config.getJSONObject("streamSettings").getJSONObject("tlsSettings");
        for (String key : Arrays.asList("certificateFile", "keyFile")) {
            tls.put("certificates", new JSONArray().put(new JSONObject().put(key, "/fixture/never-read.pem")));
            reject(() -> Profile.parse(xray.config.toString()), "Imported Xray TLS rejects " + key);
            reject(xray::validate, "Stored Xray TLS rejects " + key);
        }
    }
    void http(Context context)throws Exception{
        File qa=context.getExternalFilesDir("qa");String certificate=new String(Files.readAllBytes(new File(qa,"probe-cert.pem").toPath()),StandardCharsets.US_ASCII),key=new String(Files.readAllBytes(new File(qa,"probe-key.pem").toPath()),StandardCharsets.US_ASCII);String uuid="a8b77547-1193-4013-b19c-e7557a9aefc1";
        AtomicInteger gets=new AtomicInteger();ExecutorService io=Executors.newCachedThreadPool();Process server=null;File config=new File(context.getNoBackupFilesDir(),"qa-xray-server.json");AppSettings before=AppSettings.load(context);ProfileStore store=new ProfileStore(context);ProfileStore.State state=store.loadState();String selected=store.selected();
        try(ServerSocket http=new ServerSocket(0,10,InetAddress.getByName("127.0.0.1"))){
            io.execute(()->{while(!http.isClosed())try{Socket socket=http.accept();io.execute(()->{try(Socket accepted=socket){accepted.setSoTimeout(4000);BufferedReader reader=new BufferedReader(new InputStreamReader(accepted.getInputStream(),StandardCharsets.US_ASCII));String request=reader.readLine();if(request!=null&&request.startsWith("GET /health?fixture=1 HTTP/1.1"))gets.incrementAndGet();String line;while((line=reader.readLine())!=null&&!line.isEmpty()){}accepted.getOutputStream().write("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));}catch(Exception ignored){}});}catch(Exception ignored){}});
            int port;try(ServerSocket free=new ServerSocket(0)){port=free.getLocalPort();}JSONObject tls=new JSONObject().put("certificates",new JSONArray().put(new JSONObject().put("certificate",new JSONArray(Arrays.asList(certificate.trim().split("\\r?\\n")))).put("key",new JSONArray(Arrays.asList(key.trim().split("\\r?\\n"))))));JSONObject inbound=new JSONObject().put("listen","127.0.0.1").put("port",port).put("protocol","vless").put("settings",new JSONObject().put("decryption","none").put("clients",new JSONArray().put(new JSONObject().put("id",uuid)))).put("streamSettings",new JSONObject().put("network","tcp").put("security","tls").put("tlsSettings",tls));JSONObject serverConfig=new JSONObject().put("log",new JSONObject().put("loglevel","debug")).put("inbounds",new JSONArray().put(inbound)).put("outbounds",new JSONArray().put(new JSONObject().put("protocol","freedom").put("settings",new JSONObject().put("finalRules",new JSONArray().put(new JSONObject().put("action","allow").put("network","tcp").put("ip",new JSONArray().put("127.0.0.1/32")).put("port",String.valueOf(http.getLocalPort())))))));Files.write(config.toPath(),serverConfig.toString().getBytes(StandardCharsets.UTF_8));server=new ProcessBuilder(new File(context.getApplicationInfo().nativeLibraryDir,"libxray.so").getAbsolutePath(),"run","-config",config.getAbsolutePath()).redirectErrorStream(true).start();Process launched=server;ByteArrayOutputStream logs=new ByteArrayOutputStream();io.execute(()->{try(InputStream in=launched.getInputStream()){byte[] bytes=new byte[2048];int n;while((n=in.read(bytes))!=-1)if(logs.size()<16000)logs.write(bytes,0,n);}catch(Exception ignored){}});Thread.sleep(500);check(server.isAlive(),"Local VLESS/TLS fixture server starts: "+(server.isAlive()?"":logs.toString("UTF-8")));
            Profile p=Profile.parse("vless://"+uuid+"@127.0.0.1:"+port+"?type=tcp&security=tls&sni=localhost#LocalTLS").get(0);p.config.getJSONObject("streamSettings").getJSONObject("tlsSettings").put("certificates",new JSONArray().put(new JSONObject().put("usage","verify").put("certificate",new JSONArray(Arrays.asList(certificate.trim().split("\\r?\\n"))))));p.validate();AppSettings settings=new AppSettings();settings.backgroundUpdates=false;settings.updateAuto=false;settings.pingMethod="http";settings.pingTimeout=5000;settings.pingRounds=2;settings.pingUrl="http://127.0.0.1:"+http.getLocalPort()+"/health?fixture=1";settings.save(context);
            long latency=HttpProbeClient.measure(context,p,settings);check(latency>0&&gets.get()==2,"HTTP GET traverses authenticated SOCKS, VLESS and verified TLS; actual server receives two measured GET requests without a warm-up (ms="+latency+", gets="+gets.get()+") "+logs.toString("UTF-8"));
            Profile wrong=Profile.read(new JSONObject(p.json().toString()));wrong.config.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0).getJSONArray("users").getJSONObject(0).put("id","01be9fc7-a92a-4e38-881f-6f4d0fd7a2d0");settings.pingRounds=1;settings.pingTimeout=1000;check(HttpProbeClient.measure(context,wrong,settings)==-1&&gets.get()==2,"Wrong proxy credentials fail HTTP GET instead of returning direct-site latency");
            Profile bad=Profile.parse("anytls://fixture@vpn.example:443#InvalidCoreField").get(0);bad.config.put("unsupported_probe_option",true);Map<String,Long> isolated=new ConcurrentHashMap<>();settings.pingRounds=1;HttpProbeClient.measureMany(context,Arrays.asList(bad,p),settings,isolated::put);check(isolated.size()==2&&isolated.get(bad.id)==-1&&isolated.get(p.id)>0,"Invalid core configuration fails alone while a valid profile in the same batch still completes GET");
            if(android.net.VpnService.prepare(context)==null){Profile vpn=Profile.parse("anytls://fixture@vpn.example:443#ActiveVPN").get(0);store.replaceState(new ProfileStore.State());store.addCustom(Arrays.asList(vpn));store.select(vpn.id);context.startForegroundService(new Intent(context,TunnelService.class));long until=System.currentTimeMillis()+15000;while(!TunnelService.running&&System.currentTimeMillis()<until&&TunnelService.error.isEmpty())Thread.sleep(100);check(TunnelService.running,"VPN fixture starts before independent probe");long start=TunnelService.connectedAt;settings.pingTimeout=5000;check(HttpProbeClient.measure(context,p,settings)>0&&TunnelService.running&&TunnelService.connectedAt==start&&TunnelService.activeProfileId.equals(vpn.id),"HTTP probe process leaves active VPN and its timer intact");context.startService(new Intent(context,TunnelService.class).setAction("stop"));until=System.currentTimeMillis()+10000;while((TunnelService.running||TunnelService.busy)&&System.currentTimeMillis()<until)Thread.sleep(100);}
            Thread.sleep(400);store.addCustom(Arrays.asList(p));store.select(p.id);settings.tunnelMode="proxy";settings.keepAwake=true;settings.speedNotification=true;settings.save(context);context.startForegroundService(new Intent(context,TunnelService.class));long proxyUntil=System.currentTimeMillis()+15000;while(!TunnelService.running&&System.currentTimeMillis()<proxyUntil&&TunnelService.error.isEmpty())Thread.sleep(100);check(TunnelService.running&&TunnelService.state.equals("Прокси включён"),"Proxy-only mode starts without opening a TUN interface: "+TunnelService.error);ProfileStore.ProxyIdentity identity=store.proxyIdentity();check(SocksHttp.get(settings.socksPort,identity.user,identity.password,settings.pingUrl,5000)>0,"Configured authenticated local SOCKS proxy carries real HTTP GET");reject(()->SocksHttp.get(settings.socksPort,identity.user,"wrong",settings.pingUrl,1000),"Local SOCKS proxy refuses incorrect authentication");
            check(httpStatus(settings, identity).contains(" 204 "), "Configured HTTP proxy carries an authenticated GET through the selected profile");
            reject(store::resetProxyIdentity, "Credential reset is refused while the proxy is active");
            check(store.proxyIdentity().password.equals(identity.password), "Refused reset leaves the active identity unchanged");
            context.startService(new Intent(context,TunnelService.class).setAction("stop"));proxyUntil=System.currentTimeMillis()+10000;while((TunnelService.running||TunnelService.busy)&&System.currentTimeMillis()<proxyUntil)Thread.sleep(100);check(!TunnelService.running&&!TunnelService.busy,"Proxy-only service stops and releases its resources");
            ProfileStore.ProxyIdentity rotated = store.resetProxyIdentity();
            check(!rotated.password.equals(identity.password), "Stopped proxy can rotate credentials");
            context.startForegroundService(new Intent(context, TunnelService.class));
            proxyUntil = System.currentTimeMillis() + 15000;
            while (!TunnelService.running && System.currentTimeMillis() < proxyUntil && TunnelService.error.isEmpty()) Thread.sleep(100);
            check(TunnelService.running, "Proxy restarts after rotation");
            reject(() -> SocksHttp.get(settings.socksPort, identity.user, identity.password, settings.pingUrl, 1000),
                    "Rotated SOCKS proxy rejects the old identity");
            check(SocksHttp.get(settings.socksPort, rotated.user, rotated.password, settings.pingUrl, 5000) > 0,
                    "Rotated SOCKS proxy accepts the new identity");
            check(httpStatus(settings, identity).contains(" 407 "), "Rotated HTTP proxy rejects the old identity");
            check(httpStatus(settings, rotated).contains(" 204 "), "Rotated HTTP proxy accepts the new identity");
            context.startService(new Intent(context, TunnelService.class).setAction("stop"));
            proxyUntil = System.currentTimeMillis() + 10000;
            while ((TunnelService.running || TunnelService.busy) && System.currentTimeMillis() < proxyUntil) Thread.sleep(100);
            check(!TunnelService.running && !TunnelService.busy, "Rotated proxy releases both listeners on stop");
        }finally{context.stopService(new Intent(context,TunnelService.class));if(server!=null){server.destroyForcibly();server.waitFor(3,TimeUnit.SECONDS);}config.delete();io.shutdownNow();store.replaceState(state);store.select(selected);before.save(context);}
    }
    private static String httpStatus(AppSettings settings, ProfileStore.ProxyIdentity identity) throws IOException {
        try (Socket local = new Socket("127.0.0.1", settings.httpPort)) {
            local.setSoTimeout(5000);
            String auth = android.util.Base64.encodeToString((identity.user + ":" + identity.password)
                    .getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
            String request = "GET " + settings.pingUrl + " HTTP/1.1\r\nHost: " + URI.create(settings.pingUrl).getAuthority()
                    + "\r\nProxy-Authorization: Basic " + auth + "\r\nConnection: close\r\n\r\n";
            local.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            String status = new BufferedReader(new InputStreamReader(local.getInputStream(), StandardCharsets.US_ASCII)).readLine();
            return status == null ? "" : status;
        }
    }
    void updates(Context context)throws Exception{
        File candidate=new File(context.getExternalFilesDir("qa"),"candidate.apk"),badSigner=new File(context.getExternalFilesDir("qa"),"bad-signer.apk");String sha;try(InputStream in=new FileInputStream(candidate)){MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);sha=AppUpdates.hex(digest.digest());}AppUpdates.Release release=AppUpdates.parse(new JSONObject().put("versionCode",900).put("versionName","QA future").put("apkUrl","https://updates.example/candidate.apk").put("sha256",sha).put("size",candidate.length()).put("minSdk",26).put("notes","Fixture only").toString());
        AppUpdates.verifyArchive(context,candidate,release);check(true,"Updater accepts future APK with current ClickHide signing certificate");reject(()->AppUpdates.verifyArchive(context,badSigner,release),"Updater rejects APK signed by a different key");AppUpdates.Release wrong=AppUpdates.parse(release.json().put("versionCode",901).toString());reject(()->AppUpdates.verifyArchive(context,candidate,wrong),"Updater rejects mismatched APK version");
        AppUpdates.ConnectionFactory factory=url->new FakeConnection(url,candidate,null);File ready=AppUpdates.download(context,release,factory,null);check(ready.length()==candidate.length(),"Updater downloads bounded APK and verifies SHA-256, package, version and signer");AppUpdates.Release badHash=AppUpdates.parse(release.json().put("sha256",String.join("",Collections.nCopies(64,"0"))).toString());reject(()->AppUpdates.download(context,badHash,factory,null),"Updater refuses an APK with an incorrect SHA-256");check(ready.exists()&&ready.length()==candidate.length(),"Failed download preserves previous verified APK");
        check(AppUpdates.hasReady(context,release),"Verified APK is marked ready for the home banner");
        AppUpdates.download(context,release,url->{throw new IOException("Unexpected second download");},null);check(true,"A verified cached APK is reused without another network request");
        try(RandomAccessFile tamper=new RandomAccessFile(ready,"rw")){tamper.seek(0);tamper.write(0);}
        reject(()->AppUpdates.verifyReady(context,release),"Cached APK is rehashed before installation and tampering is rejected");
        AppUpdates.download(context,release,factory,null);check(AppUpdates.hasReady(context,release),"Corrupt cached APK is replaced by a verified download");
        Intent install=AppUpdates.installer(context,release);check(install.getClipData()!=null&&(install.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&install.resolveActivity(context.getPackageManager())!=null,"Android installation intent has a resolvable installer and a scoped read grant");try(ParcelFileDescriptor file=context.getContentResolver().openFileDescriptor(install.getData(),"r")){check(file!=null&&file.getStatSize()==candidate.length(),"Update provider exposes only the verified APK to installer");}reject(()->context.getContentResolver().openFileDescriptor(android.net.Uri.parse("content://"+context.getPackageName()+".updates/other"),"r"),"Update provider refuses other file paths");
        reject(()->context.getContentResolver().openFileDescriptor(AppUpdates.installer(context,wrong).getData(),"r"),
                "An installer grant for a different release cannot open the current APK");
        long originalTime = ready.lastModified();
        try (RandomAccessFile tamper = new RandomAccessFile(ready, "rw")) { tamper.write(0); }
        check(ready.setLastModified(originalTime)&&AppUpdates.hasReady(context,release),
                "Tampered APK keeps the cached length and timestamp in the fixture");
        reject(()->context.getContentResolver().openFileDescriptor(install.getData(),"r"),
                "Installer provider rechecks the hash even when file metadata matches");
        AppUpdates.download(context,release,factory,null);
        FakeConnection oversizedManifest = new FakeConnection(new URL("https://updates.example/latest.json"),candidate,null);
        reject(()->AppUpdates.fetch("https://updates.example/latest.json",url->oversizedManifest),
                "Oversized manifest is rejected before opening the response");
        check(!oversizedManifest.bodyOpened, "Manifest size limit is checked before reading bytes");
        android.content.SharedPreferences prefs=context.getSharedPreferences("clickhide.updates",0);String previousRelease=prefs.getString("release",null);long now=System.currentTimeMillis();
        AppSettings beforeUpdate=AppSettings.load(context);AppSettings automatic=AppSettings.load(context);automatic.updateAuto=true;automatic.save(context);
        File metadata=new File(context.getCacheDir(),"update-test.json");UpdateManifestFixture signing=new UpdateManifestFixture();Files.write(metadata.toPath(),signing.sign(release.json()).getBytes(StandardCharsets.UTF_8));
        try{
            prefs.edit().clear().putLong("lastCheck",now-AppUpdates.OPEN_INTERVAL-1000).commit();AtomicInteger requests=new AtomicInteger();AppUpdates.ConnectionFactory manifest=url->{requests.incrementAndGet();return new FakeConnection(url,metadata,null);};
            AppUpdates.check(context,true,AppUpdates.OPEN_INTERVAL,manifest,signing.key());check(requests.get()==1&&AppUpdates.cached(context,signing.key()).versionCode==900,"Manifest check caches a compatible future release for the home banner");
            AppUpdates.check(context,false,AppUpdates.OPEN_INTERVAL,manifest,signing.key());check(requests.get()==1,"Repeated foreground checks are coalesced within one minute");
            check(AppUpdates.due(prefs,false,true,AppUpdates.OPEN_INTERVAL,now+AppUpdates.OPEN_INTERVAL+1000),"Opening after one minute can check a new release without waiting for the daily job");
            prefs.edit().putString("error","offline").putLong("lastAttempt",now).commit();check(!AppUpdates.due(prefs,false,true,AppUpdates.OPEN_INTERVAL,now+60000)&&AppUpdates.due(prefs,false,true,AppUpdates.OPEN_INTERVAL,now+AppUpdates.FAILURE_BACKOFF),"Offline foreground checks back off for five minutes");
            check(AppUpdates.due(prefs,true,false,AppUpdates.OPEN_INTERVAL,now)&&!AppUpdates.due(prefs,false,false,AppUpdates.OPEN_INTERVAL,now+86400000),"Manual update check bypasses backoff while disabled automatic checks stay idle");
            prefs.edit().remove("error").putLong("lastCheck",now+10000).commit();check(AppUpdates.due(prefs,false,true,AppUpdates.OPEN_INTERVAL,now),"Moving the device clock backwards cannot suppress update checks indefinitely");
            check(AppUpdates.available(context,release),"Compatible future release is eligible for the home banner");AppUpdates.Release incompatible=AppUpdates.parse(release.json().put("minSdk",android.os.Build.VERSION.SDK_INT+1).toString());check(!AppUpdates.available(context,incompatible),"Update banner hides releases requiring a newer Android");
            long lastSuccess=prefs.getLong("lastCheck",0);reject(()->AppUpdates.check(context,true,AppUpdates.OPEN_INTERVAL,url->{throw new SocketTimeoutException("Offline fixture");},signing.key()),"Network timeout is reported as a failed check");check(!prefs.getString("error","").isEmpty()&&prefs.getLong("lastCheck",0)==lastSuccess&&AppUpdates.cached(context,signing.key()).versionCode==900,"Failed check keeps the last known release and does not consume the next daily success interval");
        }finally{beforeUpdate.save(context);prefs.edit().clear().apply();if(previousRelease!=null)prefs.edit().putString("release",previousRelease).apply();metadata.delete();}
        reject(()->AppUpdates.fetch("https://updates.example/latest.json",url->new FakeConnection(url,null,"http://downgrade.example/latest.json")),"Update redirects cannot downgrade HTTPS");reject(()->AppUpdates.parse(release.json().put("size",AppUpdates.MAX_APK+1).toString()),"Oversized update metadata is rejected");ready.delete();
    }
    static final class FakeConnection extends HttpsURLConnection {
        final File file;final String redirect;boolean bodyOpened;FakeConnection(URL url,File file,String redirect){super(url);this.file=file;this.redirect=redirect;}
        public int getResponseCode(){return redirect==null?200:302;}public String getHeaderField(String key){return "Location".equals(key)?redirect:null;}public InputStream getInputStream()throws IOException{bodyOpened=true;return new FileInputStream(file);}public long getContentLengthLong(){return file==null?0:file.length();}public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}public String getCipherSuite(){return "TLS_FIXTURE";}public java.security.cert.Certificate[] getLocalCertificates(){return null;}public java.security.cert.Certificate[] getServerCertificates(){return null;}
    }
}
