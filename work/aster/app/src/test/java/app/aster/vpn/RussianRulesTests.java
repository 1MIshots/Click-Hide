package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.view.View;
import android.widget.Switch;
import io.nekohasekai.libbox.Libbox;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual upstream SRS fixtures are supplied by the development QA script, never generated. */
final class RussianRulesTests {
    private final List<String> checks=new ArrayList<>();
    private void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    static List<String> run(Context context)throws Exception{return new RussianRulesTests().execute(context);}
    private List<String> execute(Context context)throws Exception{
        AppSettings before=AppSettings.load(context);File directory=Files.createTempDirectory(context.getCacheDir().toPath(),"ru-rules-test-").toFile();List<String> warnings=new ArrayList<>();
        try{
            check(new AppSettings().ruDirect&&AppSettings.read(new JSONObject()).ruDirect,"Fresh installation enables Russian direct routing by default");
            AppSettings settings=new AppSettings();settings.ruDirect=true;settings.updateAuto=false;settings.backgroundUpdates=false;settings.save(context);
            check(AppSettings.load(context).ruDirect&&settings.json().getBoolean("ruDirect"),"Russian direct flag survives preferences serialization and save/load");
            JSONObject backup=BackupCodec.document(new ProfileStore.State(),settings,"");char[] password="ru-backup-fixture".toCharArray();
            check(BackupCodec.inspect(BackupCodec.encrypt(backup,password),password).settings.ruDirect,"Encrypted backup preserves the Russian direct flag");
            backup.getJSONObject("settings").remove("ruDirect");check(!BackupCodec.inspect(BackupCodec.encrypt(backup,password),password).settings.ruDirect,"Old encrypted backup without Russian direct flag restores with false");
            AppSettings.reset(context);check(AppSettings.load(context).ruDirect,"Settings reset restores recommended Russian direct routing");

            File fixture=context.getExternalFilesDir("qa");AtomicInteger opened=new AtomicInteger();RussianRules.Source source=name->{opened.incrementAndGet();return new FileInputStream(new File(fixture,name));};
            RussianRules.Installed installed=RussianRules.install(directory,"fixture-v1",source,warnings::add);
            check(installed!=null&&installed.available()&&opened.get()==2&&warnings.isEmpty(),"Both real upstream SRS files are installed locally as a complete pair");
            RussianRules.install(directory,"fixture-v1",name->{throw new IOException("Unexpected read");},warnings::add);
            check(warnings.isEmpty(),"Current rule assets are reused without repeated reads or writes");
            Files.write(installed.geoip.toPath(),new byte[]{0});opened.set(0);installed=RussianRules.install(directory,"fixture-v2",source,warnings::add);
            check(installed!=null&&installed.geoip.length()==new File(fixture,RussianRules.GEOIP).length()&&opened.get()==2,"Changing the asset version replaces old cached rules");
            check(installed.geoip.isAbsolute()&&installed.geosite.isAbsolute(),"Installed rule files have absolute paths");
            Profile profile=Profile.parse("anytls://fixture@vpn.example:443#RU-fixture").get(0);ProfileStore.ProxyIdentity identity=new ProfileStore(context).proxyIdentity();AppSettings off=new AppSettings();off.ruDirect=false;
            String baseline=ConfigBuilder.build(profile,0,"","",off,identity);String ignored=ConfigBuilder.build(profile,0,"","",off,identity,installed);
            check(baseline.equals(ignored),"Disabled Russian direct produces byte-identical JSON even when rule files exist");
            JSONObject legacy=new JSONObject(baseline);check(!legacy.getJSONObject("route").has("rule_set")&&!legacy.getJSONObject("dns").has("rules")&&legacy.getJSONObject("dns").getJSONArray("servers").length()==2,"Disabled JSON keeps the original route and two DNS servers");
            AppSettings on=new AppSettings();on.ruDirect=true;String enabled=RussianRules.checkedConfig(profile,0,"","",on,identity,installed,warnings::add);JSONObject config=new JSONObject(enabled),route=config.getJSONObject("route"),dns=config.getJSONObject("dns");
            JSONArray sets=route.getJSONArray("rule_set");check(sets.length()==2&&sets.getJSONObject(0).getString("tag").equals("geoip-ru")&&sets.getJSONObject(1).getString("tag").equals("geosite-category-ru"),"Enabled config declares both local Russian rule sets");
            for(int i=0;i<sets.length();i++){JSONObject set=sets.getJSONObject(i);check(set.getString("type").equals("local")&&set.getString("format").equals("binary")&&new File(set.getString("path")).isAbsolute(),"Russian rule set uses an absolute local binary path: "+set.getString("tag"));}
            JSONObject russianDns=dns.getJSONArray("servers").getJSONObject(2);check(russianDns.getString("tag").equals("ru-dns")&&russianDns.getString("type").equals("udp")&&russianDns.getString("server").equals("77.88.8.8")&&!russianDns.has("detour"),"Russian DNS is UDP 77.88.8.8 without a proxy detour");
            JSONObject dnsRule=dns.getJSONArray("rules").getJSONObject(1);check(dnsRule.getJSONArray("rule_set").toString().equals("[\"geosite-category-ru\"]")&&dnsRule.getString("action").equals("route")&&dnsRule.getString("server").equals("ru-dns"),"Only Russian geosite domains select the direct DNS server");
            String direct=dns.getJSONArray("rules").getJSONObject(0).getJSONArray("domain_suffix").toString();check(direct.contains("2ip.io")&&direct.contains("gosuslugi.ru")&&!direct.contains("\"io\""),"Explicit international-domain exceptions use direct DNS without bypassing all io domains");
            check(dns.getString("final").equals("remote")&&dns.getJSONArray("servers").getJSONObject(0).toString().equals(legacy.getJSONObject("dns").getJSONArray("servers").getJSONObject(0).toString()),"Other domains keep the exact original DoH server and proxy detour");
            check(warnings.isEmpty(),"Native libbox config check accepts both real SRS sets and the DNS rules");
            on.blockUdp=true;on.routingEnabled=true;on.blockDomains.add("blocked.example");on.proxyDomains.add("proxy.example");on.directDomains.add("direct.example");on.excludedRoutes.add("192.0.2.0/24");on.bypassLan=true;
            JSONObject ordered=new JSONObject(RussianRules.checkedConfig(profile,0,"","",on,identity,installed,warnings::add));JSONArray rules=ordered.getJSONObject("route").getJSONArray("rules");
            check(rules.length()==10&&rules.getJSONObject(0).getString("action").equals("sniff")&&rules.getJSONObject(1).getString("action").equals("hijack-dns")&&rules.getJSONObject(2).getString("action").equals("reject"),"Routing starts with sniff, DNS hijack and UDP blocking");
            check(rules.getJSONObject(3).getString("action").equals("reject")&&rules.getJSONObject(4).getString("outbound").equals("proxy")&&rules.getJSONObject(5).getString("outbound").equals("direct")&&rules.getJSONObject(6).has("ip_cidr"),"User block/proxy/direct domains and excluded CIDRs precede Russian rules");
            check(rules.getJSONObject(7).getJSONArray("domain_suffix").toString().contains("2ip.io")&&rules.getJSONObject(7).getString("outbound").equals("direct"),"Explicit 2ip/Gosuslugi bypass follows user routing overrides");
            check(rules.getJSONObject(8).getJSONArray("rule_set").toString().equals("[\"geosite-category-ru\",\"geoip-ru\"]")&&rules.getJSONObject(8).getString("action").equals("route")&&rules.getJSONObject(8).getString("outbound").equals("direct")&&rules.getJSONObject(9).optBoolean("ip_is_private"),"Combined Russian route precedes LAN bypass and preserves the proxy final");
            for(String mode:Arrays.asList("tun","both","proxy")){on.tunnelMode=mode;JSONObject modeConfig=new JSONObject(RussianRules.checkedConfig(profile,23456,"fixture","fixture",on,identity,installed,warnings::add));check(modeConfig.getJSONObject("route").getJSONArray("rule_set").length()==2&&modeConfig.getJSONArray("inbounds").length()==(mode.equals("tun")?1:mode.equals("both")?3:2),"Native core accepts Russian routing in "+mode+" mode");}
            for(Profile sidecar:Arrays.asList(Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@vpn.example:443?security=tls&type=grpc&sni=vpn.example").get(0),Profile.parse("mierus://fixture:fixture@vpn.example?profile=test&port=443&protocol=TCP").get(0))){JSONObject built=new JSONObject(RussianRules.checkedConfig(sidecar,23456,"fixture","fixture",on,identity,installed,warnings::add));check(built.getJSONArray("outbounds").getJSONObject(0).getString("type").equals("socks")&&built.getJSONObject("route").has("rule_set"),"Russian routes apply around the local SOCKS sidecar: "+sidecar.protocol);}
            List<ProbeBatch.Node> nodes=Collections.singletonList(new ProbeBatch.Node(profile,23456));AppSettings probeOff=new AppSettings(),probeOn=new AppSettings();probeOff.ruDirect=false;probeOn.ruDirect=true;check(ConfigBuilder.probes(nodes,probeOff,"1.1.1.1").equals(ConfigBuilder.probes(nodes,probeOn,"1.1.1.1")),"Russian direct flag does not change batch probe JSON");
            Files.write(new File(fixture,"0111-example-config.json").toPath(),enabled.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String fallback=ConfigBuilder.build(profile,0,"","",settings,identity,null);check(fallback.equals(baseline),"Missing rule files keep the exact normal VPN and DNS JSON");
            RussianRules.Installed absent=RussianRules.install(directory,"fixture-v3",name->{throw new FileNotFoundException("missing asset");},warnings::add);check(absent==null&&!warnings.isEmpty()&&!new File(directory,"ru-assets.version").exists(),"Missing new assets disable the feature instead of reusing an old version");
            warnings.clear();check(RussianRules.install(directory,"empty",name->new ByteArrayInputStream(new byte[0]),warnings::add)==null&&!warnings.isEmpty(),"Empty rule assets warn and return no rules");
            File notDirectory=new File(directory,"regular-file");Files.write(notDirectory.toPath(),new byte[]{1});warnings.clear();check(RussianRules.install(notDirectory,"failure",source,warnings::add)==null&&!warnings.isEmpty(),"Asset copy failure warns without crashing the tunnel path");
            installed=RussianRules.install(directory,"fixture-v4",source,warnings::add);Files.write(installed.geosite.toPath(),new byte[]{1,2,3,4});warnings.clear();check(RussianRules.checkedConfig(profile,0,"","",settings,identity,installed,warnings::add).equals(baseline)&&warnings.size()==1,"Invalid binary rules fall back through a second native config check to normal VPN");
            check(!new File(directory,"ru-assets.version").exists(),"Rejected rules invalidate the cached version so assets can repair them");
            installed=RussianRules.install(directory,"fixture-v4",source,warnings::add);Libbox.checkConfig(ConfigBuilder.build(profile,0,"","",settings,identity,installed));check(installed!=null&&installed.available(),"Next installation repairs the corrupt cache from real rule assets");
            check(Arrays.stream(directory.listFiles()).noneMatch(file->file.getName().endsWith(".tmp")),"Successful and failed rule installation leave no temporary files");
        }finally{before.save(context);File[] files=directory.listFiles();if(files!=null)for(File file:files)Files.deleteIfExists(file.toPath());Files.deleteIfExists(directory.toPath());}
        return checks;
    }
    static List<String> ui(Instrumentation test)throws Exception{
        RussianRulesTests result=new RussianRulesTests();Context context=test.getTargetContext();AppSettings before=AppSettings.load(context);Activity page=null;
        try{AppSettings preferences=new AppSettings();preferences.updateAuto=false;preferences.backgroundUpdates=false;preferences.save(context);page=test.startActivitySync(new Intent(context,SettingsActivity.class).putExtra("page","connection").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));test.waitForIdleSync();View root=page.getWindow().getDecorView();Switch ru=root.findViewById(0x05000000|("Российские сайты напрямую".hashCode()&0x00ffffff)),lan=root.findViewById(0x05000000|("Локальная сеть напрямую".hashCode()&0x00ffffff));result.check(ru!=null&&lan!=null&&ru.getParent().getParent()==lan.getParent().getParent(),"Connection page places Russian direct beside LAN bypass");result.check(UiReleaseTest.text(root,"Российские сайты и дополнительные домены открываются без VPN. Остальное идёт через VPN.")!=null,"Russian direct switch has the requested explanatory text");test.runOnMainSync(()->ru.setChecked(true));test.runOnMainSync(()->UiReleaseTest.text(root,"Сохранить").performClick());test.waitForIdleSync();result.check(AppSettings.load(context).ruDirect,"Connection Done button saves Russian direct routing");}
        finally{if(page!=null){Activity finished=page;test.runOnMainSync(finished::finish);test.waitForIdleSync();}before.save(context);}return result.checks;
    }
    static List<String> vpn(Instrumentation test)throws Exception{
        RussianRulesTests result=new RussianRulesTests();Context context=test.getTargetContext();AppSettings before=AppSettings.load(context);ProfileStore store=new ProfileStore(context);ProfileStore.State saved=store.loadState();String selected=store.selected();
        try{
            Profile profile=Profile.parse("anytls://fixture@127.0.0.1:9#Russian-rules-lifecycle").get(0);store.replaceState(new ProfileStore.State());store.addCustom(Collections.singletonList(profile));store.select(profile.id);
            boolean bundled;try(InputStream ip=context.getAssets().open("rules/"+RussianRules.GEOIP);InputStream site=context.getAssets().open("rules/"+RussianRules.GEOSITE)){bundled=true;}catch(IOException missing){bundled=false;}
            for(String mode:Arrays.asList("tun","proxy")){
                AppSettings settings=new AppSettings();settings.updateAuto=false;settings.backgroundUpdates=false;settings.ruDirect=true;settings.tunnelMode=mode;settings.save(context);TunnelService.clearLogs();context.startForegroundService(new Intent(context,TunnelService.class));long until=android.os.SystemClock.elapsedRealtime()+15000;while(!TunnelService.running&&TunnelService.error.isEmpty()&&android.os.SystemClock.elapsedRealtime()<until)Thread.sleep(50);
                result.check(TunnelService.running,"Real "+mode+" service starts with Russian direct enabled even when assets are absent");
                if(mode.equals("tun"))result.check(bundled||TunnelService.logs().contains("assets/rules"),"Missing bundled rules produce a warning while the VPN remains active");
                stop(context);
            }
        }finally{stop(context);store.replaceState(saved);store.select(selected);before.save(context);TunnelService.configureLogging(before);}return result.checks;
    }
    private static void stop(Context context)throws Exception{if(TunnelService.running||TunnelService.busy)context.startService(new Intent(context,TunnelService.class).setAction("stop"));long until=android.os.SystemClock.elapsedRealtime()+10000;while((TunnelService.running||TunnelService.busy)&&android.os.SystemClock.elapsedRealtime()<until)Thread.sleep(50);Thread.sleep(300);}
}
