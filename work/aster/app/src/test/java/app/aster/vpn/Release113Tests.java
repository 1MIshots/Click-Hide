package app.aster.vpn;

import android.content.*;
import android.app.Instrumentation;
import android.app.Activity;
import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Defaults, cold GET contract, real resident memory and same-device identity recovery. */
final class Release113Tests {
    final List<String> checks=new ArrayList<>();
    void check(boolean value,String label)throws Exception{if(!value)throw new Exception(label);checks.add("PASS "+label);}
    static List<String> run(Context context)throws Exception{return new Release113Tests().execute(context);}
    List<String> execute(Context context)throws Exception{
        AppSettings original=AppSettings.load(context);JSONObject identity=ClientIdentity.binding(context);
        try{
            AppSettings defaults=new AppSettings();check(defaults.ruDirect&&defaults.connectionPosition.equals("bottom")&&defaults.pingMethod.equals("http")&&defaults.disconnectOnLock&&defaults.memoryLimitMB==0&&!defaults.ipv6&&DnsPresets.selected(defaults).equals("google"),"Fresh install uses all requested ClickHide defaults");
            AppSettings legacy=new AppSettings();legacy.ruDirect=false;legacy.ipv6=true;legacy.pingMethod="tcp";legacy.disconnectOnLock=false;legacy.dnsIp="1.1.1.1";legacy.dnsName="cloudflare-dns.com";AppSettings kept=AppSettings.read(legacy.json());check(!kept.ruDirect&&kept.ipv6&&kept.pingMethod.equals("tcp")&&!kept.disconnectOnLock&&kept.dnsIp.equals("1.1.1.1"),"Update preserves explicit settings from the previous release");
            legacy.theme="forest";legacy.haptics=false;legacy.recommended();check(legacy.ruDirect&&!legacy.ipv6&&legacy.pingMethod.equals("http")&&legacy.disconnectOnLock&&legacy.theme.equals("forest")&&!legacy.haptics,"Recommended preset changes network defaults without resetting appearance");
            defaults.backgroundUpdates=false;defaults.updateAuto=false;defaults.save(context);
            check(RussianRules.directDomains(defaults).containsAll(Arrays.asList("2ip.io","gosuslugi.ru","ru","xn--p1ai"))&&!RussianRules.directDomains(defaults).contains("io"),"Explicit 2ip and Gosuslugi bypass does not bypass the entire io zone");
            defaults.ruDirectDomains.add("*.пример.рф");defaults.validate();check(AppSettings.read(defaults.json()).ruDirectDomains.contains("*.пример.рф"),"Additional direct domains survive serialization and IDN validation");
            defaults.ruDirectDomains.add("https://not-a-domain.example/path");boolean rejected=false;try{defaults.validate();}catch(Exception expected){rejected=true;}check(rejected,"Direct-domain input rejects URLs and paths");defaults.ruDirectDomains.remove("https://not-a-domain.example/path");
            defaults.ruDirect=false;check(RussianRules.bypassApps(context,defaults).isEmpty(),"Government-app bypass is disabled together with Russian direct routing");

            Profile profile=Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@127.0.0.1:9?type=grpc&security=tls&sni=localhost").get(0);profile.config.put("password","fixture-secret-113");
            String log=CoreLog.safe(profile,"password=fixture-secret-113 token=private-fixture https://example.com/sub/private Authorization: Basic dXNlcjpwYXNz");check(!log.contains("fixture-secret-113")&&!log.contains("private-fixture")&&!log.contains("dXNlcjpwYXNz")&&!log.contains("/sub/private"),"Native logs redact profile secrets, URL tokens and the complete Authorization value");
            check(!CoreLog.safe(profile,"id a8b77547-1193-4013-b19c-e7557a9aefc1").contains("a8b77547"),"Native logs redact credential UUIDs");
            List<String> lines=new ArrayList<>();CoreLog.drain(new ByteArrayInputStream(("x".repeat(5000)+"\nuseful diagnostic\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)),lines::add);check(lines.size()==1&&lines.get(0).equals("useful diagnostic"),"Oversized native log lines are dropped whole instead of leaking partial secrets");
            AppMemory.Sample own=AppMemory.measure(context);check(own.kb>0&&own.processes>=1&&own.label().contains("ОЗУ"),"Memory monitor measures resident process RAM in KiB rather than disk or heap limits");
            profile.config.remove("password");try(Sidecar sidecar=new Sidecar(context)){sidecar.start(profile,new AppSettings());AppMemory.Sample nativeMemory=AppMemory.measure(context);check(nativeMemory.kb>0&&nativeMemory.processes>=2,"RAM sample includes the live Xray native child process");}

            if(identity==null)throw new Exception("Android scoped ID unavailable in QA");String old=ClientIdentity.get().hwid;JSONObject foreign=new JSONObject(identity.toString()).put("scope",UUID.randomUUID().toString()).put("hwid",UUID.randomUUID().toString());check(!ClientIdentity.restoreBinding(context,foreign)&&ClientIdentity.get().hwid.equals(old),"Backup from another Android device cannot copy its HWID");
            String legacyId=UUID.randomUUID().toString();JSONObject same=new JSONObject(identity.toString()).put("hwid",legacyId);check(ClientIdentity.restoreBinding(context,same)&&ClientIdentity.get().hwid.equals(legacyId),"Same-device binding can retain a legacy registered UUID");
            char[] password="identity-fixture-113".toCharArray();byte[] data=BackupCodec.export(context,password);BackupCodec.Restored saved=BackupCodec.inspect(data,password);check(saved.identity!=null&&saved.identity.getString("hwid").equals(legacyId),"Encrypted backup includes the same-device legacy HWID binding");
            ClientIdentity.restoreBinding(context,new JSONObject(identity.toString()).put("hwid",identity.getString("scope")));BackupCodec.restore(context,saved);check(ClientIdentity.get().hwid.equals(legacyId),"Restoring encrypted backup recovers the registered HWID on the same device");
            JSONObject oldDoc=BackupCodec.document(new ProfileStore(context).loadState(),defaults,new ProfileStore(context).selected());check(BackupCodec.inspect(BackupCodec.encrypt(oldDoc,password),password).identity==null,"Legacy backup without a device binding remains compatible");
        }finally{ClientIdentity.restoreBinding(context,identity);original.save(context);}
        return checks;
    }
    static List<String> government(Instrumentation test)throws Exception{
        Release113Tests result=new Release113Tests();Context context=test.getTargetContext();android.content.pm.ApplicationInfo target=context.getPackageManager().getApplicationInfo(RussianRules.GOSUSLUGI,android.content.pm.PackageManager.GET_META_DATA);if(target.metaData==null||!target.metaData.getBoolean("clickhide.qa.fixture"))throw new Exception("Prepare the isolated QA network fixture");
        AppSettings before=AppSettings.load(context);ProfileStore store=new ProfileStore(context);ProfileStore.State state=store.loadState();String selected=store.selected();
        try{Profile profile=Profile.parse("anytls://fixture@127.0.0.1:9#Government-bypass-QA").get(0);store.replaceState(new ProfileStore.State());store.addCustom(Collections.singletonList(profile));store.select(profile.id);
            for(boolean bypass:new boolean[]{false,true}){AppSettings settings=new AppSettings();settings.backgroundUpdates=false;settings.updateAuto=false;settings.automaticDirectApps=bypass;settings.ruGovBypass=!bypass;settings.save(context);context.startForegroundService(new Intent(context,TunnelService.class));long until=android.os.SystemClock.elapsedRealtime()+15000;while(!TunnelService.running&&TunnelService.error.isEmpty()&&android.os.SystemClock.elapsedRealtime()<until)Thread.sleep(50);if(!TunnelService.running)throw new Exception("Government bypass fixture VPN did not start");
                String port=new String(java.nio.file.Files.readAllBytes(new File(context.getExternalFilesDir("qa"),"gov-server-port.txt").toPath()),java.nio.charset.StandardCharsets.US_ASCII).trim();String command="am instrument -w -e port "+Integer.parseInt(port)+" -e expectedDirect "+bypass+" ru.gosuslugi.gosuslugi/ru.gosuslugi.gosuslugi.NetworkCheck";String output;try(InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(test.getUiAutomation().executeShellCommand(command))){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int count;while((count=in.read(buffer))!=-1)bytes.write(buffer,0,count);output=bytes.toString("UTF-8");}
                if(output.contains("FAILED"))output+="\nLOG: "+TunnelService.logs()+"\nFLAGS "+AppSettings.load(context).ruDirect+"/"+AppSettings.load(context).ruGovBypass+" APPS "+RussianRules.bypassApps(context,AppSettings.load(context));
                java.nio.file.Files.write(new File(context.getExternalFilesDir("qa"),"0113-government-"+bypass+".txt").toPath(),output.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                result.check(output.contains("PASS QA_GOV_NETWORK")&&!output.contains("FAILED"),"Installed Gosuslugi fixture follows automatic direct toggle="+bypass+(output.contains("FAILED")?" · "+output.substring(0,Math.min(400,output.length())):""));
                if(bypass)result.check(!TunnelService.logs().contains("подробный журнал ядра недоступен")&&TunnelService.logs().contains("DNS:"),"Native log subscription and structured DNS diagnostics start with the real VPN");stop(context);
            }
        }finally{stop(context);store.replaceState(state);store.select(selected);before.save(context);}return result.checks;
    }
    static List<String> ui(Instrumentation test)throws Exception{
        Release113Tests result=new Release113Tests();Context context=test.getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.State saved=store.loadState();String selected=store.selected();AppSettings original=AppSettings.load(context);Activity main=null,settings=null;
        try{AppSettings preferences=new AppSettings();preferences.updateAuto=false;preferences.backgroundUpdates=false;preferences.memoryMonitor=true;preferences.save(context);store.replaceState(new ProfileStore.State());Subscription sub=new Subscription();sub.url="https://example.com/sub/ui113";sub.name="UI fixture";sub.refreshHours=0;sub.followProvider=false;sub=store.putSubscription(sub);SubscriptionClient.Result provider=new SubscriptionClient.Result(Profile.parse("anytls://fixture@127.0.0.1:9#Germany"));provider.announce="Информация провайдера";provider.supportUrl="https://support.example/";provider.webUrl="https://account.example/";provider.expires=1900000000L;store.completeSubscription(sub.id,sub.requestKey(),provider,System.currentTimeMillis());sub=store.subscription(sub.id);sub.accountUpdated=System.currentTimeMillis();sub.accountAttempt=sub.accountUpdated;sub.account=new JSONObject().put("nativeReady",false).put("expiresAt",provider.expires).toString();store.putSubscription(sub);
            main=test.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));test.waitForIdleSync();
            android.view.View root=main.getWindow().getDecorView();
            result.check(UiReleaseTest.desc(root,"Подписка")==null&&UiReleaseTest.text(root,"Поддержка")!=null,
                    "Home includes support and no separate subscription tab");
            result.check(UiReleaseTest.text(root,"Бот")!=null&&UiReleaseTest.text(root,"Сайт")!=null,
                    "Services stay accessible from the Direct home screen");
            capture(test,"home");
            settings=test.startActivitySync(new Intent(context,SettingsActivity.class).putExtra("page","connection").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));test.waitForIdleSync();android.view.View editor=settings.getWindow().getDecorView();result.check(UiReleaseTest.text(editor,"Госуслуги напрямую вне VPN")==null&&UiReleaseTest.text(editor,"Дополнительные сайты напрямую")!=null,"Connection settings remove the government-app control and retain additional-domain routing");capture(test,"connection");
        }finally{if(settings!=null){Activity closing=settings;test.runOnMainSync(closing::finish);}if(main!=null){Activity closing=main;test.runOnMainSync(closing::finish);}test.waitForIdleSync();store.replaceState(saved);store.select(selected);original.save(context);}return result.checks;
    }
    private static void capture(Instrumentation test,String name)throws Exception{test.waitForIdleSync();Thread.sleep(300);android.graphics.Bitmap image=test.getUiAutomation().takeScreenshot();if(image==null)throw new IOException("Screenshot unavailable");try(OutputStream output=new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir("qa"),"0113-"+name+".png"))){image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output);}finally{image.recycle();}}
    private static void stop(Context context)throws Exception{if(TunnelService.running||TunnelService.busy)context.startService(new Intent(context,TunnelService.class).setAction("stop"));long end=android.os.SystemClock.elapsedRealtime()+10000;while((TunnelService.running||TunnelService.busy)&&android.os.SystemClock.elapsedRealtime()<end)Thread.sleep(50);Thread.sleep(300);}
}
