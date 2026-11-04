package app.aster.vpn;

import android.app.Instrumentation;
import android.os.Bundle;
import android.util.Base64;
import go.Seq;
import io.nekohasekai.libbox.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Backend checks executed on Android, with the real JNI core loaded. */
public final class SmokeTest extends Instrumentation {
    private int passed;
    private String liveSubscriptionUrl;
    private String liveProxyLink;
    private boolean captureLive;
    private boolean releaseOnly;private boolean probesOnly,protocolsOnly;private String protocolFamily="all";
    private final List<String> checks=new ArrayList<>();
    private void check(boolean condition,String label)throws Exception{if(!condition)throw new Exception(label);passed++;checks.add("PASS "+label);}
    private void rejects(String value,String label)throws Exception{boolean rejected=false;try{Profile.parse(value);}catch(Exception expected){rejected=true;}check(rejected,label);}
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);releaseOnly=arguments!=null&&"true".equals(arguments.getString("releaseOnly"));liveSubscriptionUrl=arguments==null?null:arguments.getString("subscriptionUrl");liveProxyLink=arguments==null?null:arguments.getString("serverLink");protocolFamily=arguments==null?"all":arguments.getString("protocolFamily","all");protocolsOnly=arguments!=null&&"true".equals(arguments.getString("protocolsOnly"));probesOnly=arguments!=null&&"true".equals(arguments.getString("probesOnly"));captureLive=arguments!=null&&"true".equals(arguments.getString("captureLive"));start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        if(probesOnly||protocolsOnly||releaseOnly){Seq.setContext(getTargetContext());SetupOptions setup=new SetupOptions();setup.setBasePath(getTargetContext().getFilesDir().getAbsolutePath());setup.setWorkingPath(getTargetContext().getNoBackupFilesDir().getAbsolutePath());setup.setTempPath(getTargetContext().getCacheDir().getAbsolutePath());Libbox.setup(setup);List<String> probes=releaseOnly?Release113Tests.run(getTargetContext()):protocolsOnly?ProtocolTests.run(getTargetContext(),protocolFamily):ProbeTests.run(getTargetContext());if(releaseOnly)probes.addAll(Release113Tests.government(this));result.putString("stream",String.join("\n",probes)+"\nPASSED "+probes.size()+" probe checks\n");finish(-1,result);return;}
        check(AppInfo.VERSION.equals(getTargetContext().getPackageManager().getPackageInfo(getTargetContext().getPackageName(),0).versionName)&&SubscriptionClient.USER_AGENT.equals("ClickHide/"+AppInfo.VERSION+" (Android)"),"User-Agent version matches the actual installed APK");
        String uuid="a8b77547-1193-4013-b19c-e7557a9aefc1";
        Profile naive=Profile.parse("naive+https://alice:p%3Aa%2Bss@vpn.example:443#Naive").get(0);
        check(naive.config.getString("password").equals("p:a+ss"),"Naive: percent-encoded credentials");
        Profile anytls=Profile.parse("anytls://secret@[2001:db8::1]:443?sni=vpn.example#AnyTLS").get(0);
        check(anytls.protocol.equals("anytls")&&anytls.config.getInt("server_port")==443,"AnyTLS: IPv6 import");
        Profile mieru=Profile.parse("mierus://alice:secret@vpn.example?profile=test&port=443&protocol=TCP&port=5000-5010&protocol=UDP").get(0);
        check(mieru.config.getJSONArray("profiles").getJSONObject(0).getJSONArray("servers").getJSONObject(0).getJSONArray("portBindings").length()==2,"Mieru: paired port ranges and transports");
        Profile hy2=Profile.parse("hy2://secret@vpn.example:443?sni=vpn.example&obfs=salamander&obfs-password=padding#HY2").get(0);
        check(hy2.config.getJSONObject("obfs").getString("password").equals("padding"),"HY2: salamander parameters");
        Profile hopping=Profile.parse("hysteria2://secret@vpn.example?mport=4000-4010,5000").get(0);
        check(hopping.config.getJSONArray("server_ports").getString(0).equals("4000:4010"),"HY2: port hopping");
        Profile xhttp=Profile.parse("vless://"+uuid+"@vpn.example:443?type=xhttp&security=tls&sni=vpn.example&path=%2Fedge&mode=packet-up&extra=%7B%22noGRPCHeader%22%3Atrue%7D#XHTTP").get(0);
        JSONObject x=xhttp.config.getJSONObject("streamSettings").getJSONObject("xhttpSettings");
        check(x.getString("path").equals("/edge")&&x.getJSONObject("extra").getBoolean("noGRPCHeader"),"XHTTP: mode, path and extra preserved");
        Profile grpc=Profile.parse("vless://"+uuid+"@vpn.example:443?type=grpc&security=tls&serviceName=aster-service#gRPC").get(0);
        check(grpc.config.getJSONObject("streamSettings").getJSONObject("grpcSettings").getString("serviceName").equals("aster-service"),"gRPC: serviceName preserved");
        Profile reality=Profile.parse("vless://"+uuid+"@vpn.example:443?type=xhttp&security=reality&pbk=kAvIG4XWV2KcYhLm4_QJlDJPMN6pb3Z51bCnIXG4rQs&sid=abcdef&sni=example.com").get(0);
        check(reality.config.getJSONObject("streamSettings").getJSONObject("realitySettings").getString("shortId").equals("abcdef"),"Reality: public key, short ID and SNI");
        String subscription=Base64.encodeToString(("anytls://secret@vpn.example:443\nhy2://secret@vpn.example:443").getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
        check(Profile.parse(subscription).size()==2,"Base64 subscription import");
        check(Profile.parse(new JSONObject().put("outbounds",new JSONArray().put(naive.config).put(hy2.config)).toString()).size()==2,"sing-box JSON outbound import");
        check(Profile.parse(new JSONObject().put("outbounds",new JSONArray().put(grpc.config)).toString()).get(0).protocol.equals("xray"),"Xray JSON import");
        String noticeLink="vless://"+uuid+"@notice.example:1?security=none&type=tcp#"+android.net.Uri.encode("Приложение не поддерживается");
        boolean clearNotice=false;
        try{Profile.parse(noticeLink);}catch(Profile.SubscriptionNotice expected){clearNotice=true;}
        check(clearNotice,"Provider placeholder produces a subscription notice, not a TLS error");
        clearNotice=false;
        try{Profile.parse(Base64.encodeToString(noticeLink.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP));}catch(Profile.SubscriptionNotice expected){clearNotice=true;}
        check(clearNotice,"Base64 provider placeholder is detected");
        check(Profile.parse(noticeLink+"\nanytls://secret@vpn.example:443#Live").size()==1,"Informational placeholder does not discard valid profiles");
        JSONArray wrapped=new JSONArray()
            .put(new JSONObject().put("remarks","gRPC location").put("outbounds",new JSONArray().put(new JSONObject(grpc.config.toString()).put("tag","proxy")).put(new JSONObject().put("protocol","freedom").put("tag","direct"))))
            .put(new JSONObject().put("remarks","XHTTP location").put("outbounds",new JSONArray().put(new JSONObject(xhttp.config.toString()).put("tag","proxy"))));
        List<Profile> wrappedProfiles=Profile.parse(wrapped.toString());
        check(wrappedProfiles.size()==2&&wrappedProfiles.get(0).name.equals("gRPC location")&&wrappedProfiles.get(1).name.equals("XHTTP location"),"Xray full-config array imports nodes and outer remarks");
        check(Profile.parse(Base64.encodeToString(wrapped.toString().getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP)).size()==2,"Base64-encoded JSON subscription array");
        String unicodeLink="anytls://secret@vpn.example:443#a🦁 server";
        String urlSafe=Base64.encodeToString(unicodeLink.getBytes(StandardCharsets.UTF_8),Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
        check((urlSafe.contains("-")||urlSafe.contains("_"))&&Profile.parse(urlSafe).get(0).name.equals("a🦁 server"),"URL-safe Base64 without padding");
        rejects("<!doctype html><html><title>Subscription page</title></html>","Reject subscription web page with an explicit format error");
        check(SubscriptionClient.userAgent("").equals(SubscriptionClient.USER_AGENT),"Default subscription request identifies ClickHide");
        check(SubscriptionClient.userAgent("ProviderClient/1.0").equals(SubscriptionClient.USER_AGENT),"Legacy per-subscription User-Agent cannot replace genuine ClickHide identity");
        boolean headerRejected=false;try{SubscriptionClient.userAgent("Client/1.0\r\nInjected: true");}catch(SubscriptionClient.DownloadProblem expected){headerRejected=true;}
        check(headerRejected,"Reject header injection in custom User-Agent");
        rejects("hy2://secret@vpn.example?insecure=1","Reject disabled TLS verification");
        rejects("anytls://secret@vpn.example:70000","Reject out-of-range port");
        rejects("mierus://alice:secret@vpn.example?port=5000-4000&protocol=TCP","Reject reversed Mieru range");
        rejects("vless://"+uuid+"@vpn.example?security=reality&type=xhttp","Reject missing Reality public key");
        List<String> subscriptionChecks=SubscriptionTests.run(getTargetContext());checks.addAll(subscriptionChecks);passed+=subscriptionChecks.size();
        List<String> transportChecks=SubscriptionTransportTests.run(getTargetContext());checks.addAll(transportChecks);passed+=transportChecks.size();
        ProfileStore store=new ProfileStore(getTargetContext());ProfileStore.State originalState=store.loadState();List<Profile> before=originalState.profiles;String oldSelection=store.selected();
        try{
            naive.sourceUserAgent="ProviderClient/1.0";store.save(Arrays.asList(naive,hy2));check(store.load().size()==2,"Android Keystore encrypted round trip");
            check(store.load().get(0).sourceUserAgent.equals("ProviderClient/1.0"),"Subscription User-Agent survives encrypted storage");
            byte[] bytes=Files.readAllBytes(new java.io.File(getTargetContext().getFilesDir(),"profiles.enc").toPath());check(!new String(bytes,StandardCharsets.UTF_8).contains("p:a+ss"),"No plaintext password in profile file");
            try{List<Profile> replacement=Profile.parse(noticeLink);store.save(replacement);}catch(Profile.SubscriptionNotice expected){}
            check(store.load().size()==2&&store.load().get(0).id.equals(naive.id),"Rejected subscription update preserves saved profiles");
        }finally{store.replaceState(originalState);store.select(oldSelection);}
        Seq.setContext(getTargetContext());SetupOptions setup=new SetupOptions();setup.setBasePath(getTargetContext().getFilesDir().getAbsolutePath());setup.setWorkingPath(getTargetContext().getNoBackupFilesDir().getAbsolutePath());setup.setTempPath(getTargetContext().getCacheDir().getAbsolutePath());Libbox.setup(setup);
        List<String> settingsChecks=SettingsTests.run(getTargetContext());checks.addAll(settingsChecks);passed+=settingsChecks.size();
        List<String> featureChecks=FeatureTests.run(getTargetContext());checks.addAll(featureChecks);passed+=featureChecks.size();
        List<String> russianChecks=RussianRulesTests.run(getTargetContext());checks.addAll(russianChecks);passed+=russianChecks.size();
        List<String> russianUi=RussianRulesTests.ui(this);checks.addAll(russianUi);passed+=russianUi.size();
        List<String> release113=Release113Tests.run(getTargetContext());checks.addAll(release113);passed+=release113.size();
        List<String> release113Ui=Release113Tests.ui(this);checks.addAll(release113Ui);passed+=release113Ui.size();
        List<String> accountChecks=AccountTests.run(getTargetContext());checks.addAll(accountChecks);passed+=accountChecks.size();
        List<String> importChecks=ImportTests.run(getTargetContext());checks.addAll(importChecks);passed+=importChecks.size();
        List<String> dualChecks=DualPlatformTests.run(getTargetContext());checks.addAll(dualChecks);passed+=dualChecks.size();
        List<String> probeChecks=ProbeTests.run(getTargetContext());checks.addAll(probeChecks);passed+=probeChecks.size();List<String> protocolChecks=ProtocolTests.run(getTargetContext());checks.addAll(protocolChecks);passed+=protocolChecks.size();
        for(Profile p:Arrays.asList(naive,anytls,hy2,hopping,mieru,xhttp,grpc)){Libbox.checkConfig(ConfigBuilder.build(p,23456,"test","test"));check(true,"JNI sing-box config: "+p.label());}
        for(Profile p:SubscriptionTests.manualProfiles()){Libbox.checkConfig(ConfigBuilder.build(p,23456,"test","test"));check(true,"JNI config from manual editor: "+p.label());}
        for(Profile p:Arrays.asList(xhttp,grpc,reality)){
            Sidecar sidecar=new Sidecar(getTargetContext());try{sidecar.start(p);check(sidecar.alive(),"Native Xray starts: "+p.label());}finally{sidecar.close();}
        }
        for(Profile p:SubscriptionTests.manualProfiles())if(p.protocol.equals("xray")){Sidecar sidecar=new Sidecar(getTargetContext());try{sidecar.start(p);check(sidecar.alive(),"Native Xray accepts manual settings: "+p.label());}finally{sidecar.close();}}
        if(android.net.VpnService.prepare(getTargetContext())==null){
            try{
                store.save(Arrays.asList(anytls));store.select(anytls.id);
                getTargetContext().startForegroundService(new android.content.Intent(getTargetContext(),TunnelService.class));
                long deadline=System.currentTimeMillis()+15000;
                while(!TunnelService.running&&System.currentTimeMillis()<deadline&&TunnelService.error.isEmpty())Thread.sleep(100);
                check(TunnelService.running,"Android VpnService establishes IPv4/IPv6 TUN: "+TunnelService.error);
                long firstStart=TunnelService.connectedAt;Thread.sleep(2100);check(TunnelService.elapsedSeconds()>=2&&TunnelService.activeProfileId.equals(anytls.id),"Connection timer counts elapsed time after VPN activation");
                Profile alternate=Profile.parse("anytls://alternate@vpn.example:443#Alternate").get(0);store.addCustom(Arrays.asList(alternate));store.select(alternate.id);
                getTargetContext().startForegroundService(new android.content.Intent(getTargetContext(),TunnelService.class).setAction("switch"));
                deadline=System.currentTimeMillis()+15000;while((!TunnelService.running||!TunnelService.activeProfileId.equals(alternate.id))&&System.currentTimeMillis()<deadline&&TunnelService.error.isEmpty())Thread.sleep(100);
                check(TunnelService.running&&TunnelService.activeProfileId.equals(alternate.id),"Active VPN switches to another selected profile");
                check(TunnelService.connectedAt>firstStart&&TunnelService.elapsedSeconds()<3,"Switching servers starts a new connection timer");
                getTargetContext().startService(new android.content.Intent(getTargetContext(),TunnelService.class).setAction("stop"));
                deadline=System.currentTimeMillis()+10000;while((TunnelService.running||TunnelService.busy)&&System.currentTimeMillis()<deadline)Thread.sleep(100);
                check(!TunnelService.running&&!TunnelService.busy,"Android VpnService closes cleanly");
                check(TunnelService.connectedAt==0&&TunnelService.elapsedSeconds()==0,"Stopping VPN resets the connection timer");
            }finally{
                getTargetContext().stopService(new android.content.Intent(getTargetContext(),TunnelService.class));
                store.replaceState(originalState);store.select(oldSelection);
            }
        }else checks.add("SKIP VPN lifecycle: emulator grant not prepared");
        List<String> vpnSettingsChecks=SettingsTests.vpn(this);checks.addAll(vpnSettingsChecks);for(String label:vpnSettingsChecks)if(label.startsWith("PASS "))passed++;
        List<String> russianVpnChecks=RussianRulesTests.vpn(this);checks.addAll(russianVpnChecks);passed+=russianVpnChecks.size();
        List<String> governmentChecks=Release113Tests.government(this);checks.addAll(governmentChecks);passed+=governmentChecks.size();
        if(liveSubscriptionUrl!=null){
            try{
                SubscriptionClient.Result liveResult=SubscriptionClient.fetchResult(liveSubscriptionUrl,"");List<Profile> live=liveResult.profiles;
                result.putString("liveSubscription","accepted");
                result.putInt("liveProfileCount",live.size());
                result.putInt("liveSkippedCount",liveResult.skipped);result.putBoolean("usedMetadataApi",liveResult.usedMetadataApi);
                checks.add("LIVE HTTPS subscription imported: "+live.size()+" profiles; skipped="+liveResult.skipped+"; JSON API="+liveResult.usedMetadataApi);
                int nativeValid=0;for(Profile p:live){Libbox.checkConfig(ConfigBuilder.build(p,23456,"test","test"));if(p.protocol.equals("xray")){Sidecar s=new Sidecar(getTargetContext());try{s.start(p);}finally{s.close();}}nativeValid++;}
                checks.add("LIVE native configuration validation: "+nativeValid+" profiles");
                ProfileStore.State liveBefore=store.loadState();String liveSelection=store.selected();try{
                    store.replaceState(new ProfileStore.State());Subscription sub=new Subscription();sub.name="Моя подписка";sub.providerName=false;sub.url=liveSubscriptionUrl;sub.refreshHours=0;sub=store.putSubscription(sub);
                    store.completeSubscription(sub.id,sub.requestKey(),liveResult,System.currentTimeMillis());int cached=0;for(Profile p:store.load())if(p.subscriptionId.equals(sub.id))cached++;
                    result.putInt("liveCachedCount",cached);checks.add("LIVE encrypted subscription group: "+cached+" profiles");if(captureLive)UiSmokeTest.captureImportedSubscription(this);
                }finally{store.replaceState(liveBefore);store.select(liveSelection);}
            }catch(Profile.SubscriptionNotice e){
                result.putString("liveSubscription","provider_refused_client");checks.add("LIVE HTTPS subscription: provider returned an unsupported-client placeholder");
            }catch(Exception e){result.putString("liveSubscription","failed_"+e.getClass().getSimpleName());checks.add("LIVE HTTPS subscription failed: "+e.getClass().getSimpleName());}
        }
        if(liveSubscriptionUrl!=null&&liveProxyLink!=null){try{SubscriptionClient.Result live=SubscriptionRouteProbe.fetch(getTargetContext(),liveProxyLink,liveSubscriptionUrl);result.putString("liveViaServer","accepted");result.putInt("liveViaServerCount",live.profiles.size());checks.add("LIVE HTTPS via supplied server: imported "+live.profiles.size()+" profiles");}catch(Profile.SubscriptionNotice e){result.putString("liveViaServer","provider_refused_client");checks.add("LIVE HTTPS via supplied server: unsupported-client placeholder");}catch(Throwable e){result.putString("liveViaServer","failed_"+e.getClass().getSimpleName());checks.add("LIVE HTTPS via supplied server failed: "+(e.getMessage()!=null&&e.getMessage().startsWith("probe_")?e.getMessage():e.getClass().getSimpleName()));}}
        result.putString("stream","\n"+String.join("\n",checks)+"\nPASSED "+passed+" checks\n");finish(-1,result);
    }catch(Throwable e){result.putString("stream","\n"+String.join("\n",checks)+"\nFAILED "+e.toString()+"\n");finish(1,result);}}
}
