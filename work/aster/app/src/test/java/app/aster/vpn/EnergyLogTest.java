package app.aster.vpn;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Debug;
import io.nekohasekai.libbox.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Tests log work and measures thread CPU, never pretends emulator CPU is phone battery. */
public final class EnergyLogTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();
    private void check(boolean value,String name)throws Exception{if(!value)throw new Exception(name);checks.add("PASS "+name);}
    public void onCreate(Bundle args){super.onCreate(args);start();}
    private static LogIterator entries(int level,String message,int count){LogEntry entry=new LogEntry();entry.setLevel(level);entry.setMessage(message);return new LogIterator(){int left=count;public int len(){return left;}public boolean hasNext(){return left>0;}public LogEntry next(){left--;return entry;}};}
    private static long cpu(Runnable work){long start=Debug.threadCpuTimeNanos();work.run();return Debug.threadCpuTimeNanos()-start;}
    public void onStart(){Bundle result=new Bundle();try{
        ClientIdentity.initialize(getTargetContext());Profile profile=Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@127.0.0.1:9?security=tls&type=grpc&sni=localhost").get(0);
        List<String> messages=new ArrayList<>();CoreLog normal=new CoreLog(profile,false,messages::add);normal.writeLogs(entries(6,"TRACE[0000] dns exchange fixture.example IN A",10));normal.writeLogs(entries(4,"INFO ordinary connection",10));check(messages.isEmpty(),"Normal logging rejects native trace/info before redaction");
        normal.writeLogs(entries(2,"ERROR connection failed",1));normal.writeLogs(entries(3,"WARN fixture warning",1));check(messages.size()==2&&messages.get(0).startsWith("Ошибка ядра:")&&messages.get(1).startsWith("Предупреждение ядра:"),"Real errors and warnings keep correct severity labels");
        messages.clear();CoreLog diagnostic=new CoreLog(profile,true,messages::add);diagnostic.writeLogs(entries(4,"INFO accepted local request",1));check(messages.size()==1&&messages.get(0).startsWith("Ядро:")&&!messages.get(0).startsWith("Предупреждение"),"Diagnostic informational messages are not presented as warnings");
        messages.clear();LogEntry tailError=new LogEntry();tailError.setLevel(2);tailError.setMessage("ERROR late failure");LogIterator trace=entries(6,"TRACE busy packet batch",150);normal.writeLogs(new LogIterator(){boolean tail=true;public int len(){return trace.len()+(tail?1:0);}public boolean hasNext(){return trace.hasNext()||tail;}public LogEntry next(){if(trace.hasNext())return trace.next();tail=false;return tailError;}});check(messages.size()==1&&messages.get(0).contains("late failure"),"An error after a large trace batch is retained instead of losing the batch tail");
        String access="2026/10/29 09:17:44 from tcp:127.0.0.1:42800 accepted tcp:192.0.2.1:443 [proxy]";check(CoreLog.nativeLine(profile,access,false)==null&&CoreLog.nativeLine(profile,access,true).startsWith("Ядро VLESS"),"Xray access output is diagnostic-only and has a neutral label");
        String close="ERROR[0019] [2602957610 2.31s] connection: connection download closed: close tcp 172.19.0.1:46020->192.0.2.1:443: endpoint not connected";
        messages.clear();
        normal.writeLogs(entries(2,close,1));
        check(messages.isEmpty(),"A routine TCP close does not fill the normal tunnel journal");
        diagnostic.writeLogs(entries(2,close,1));
        check(messages.size()==1&&messages.get(0).startsWith("Ядро:"),"Diagnostic mode retains the TCP close with a neutral label");
        check(CoreLog.isTcpCloseNotice(close)&&CoreLog.isTcpCloseNotice(close.replace("download","upload")),"Acknowledges endpoint-not-connected only when closing a TCP stream");
        check(!CoreLog.isTcpCloseNotice(close.replace("close tcp","dial tcp"))&&!CoreLog.isTcpCloseNotice(close.replace("endpoint not connected","connection reset by peer")),"TCP dial and reset errors remain visible");
        check(CoreLog.nativeLine(profile,access.replace("192.0.2.1","error.example"),false)==null,"A destination named error.example is not mistaken for an error severity");
        check(CoreLog.nativeLine(profile,"2026/10/29 [Error] proxy: failed",false).startsWith("Ошибка")&&CoreLog.nativeLine(profile,"2026/10/29 [Warning] deprecated",false).startsWith("Предупреждение"),"Xray stderr severity survives normal filtering");
        check(CoreLog.nativeLine(profile,"{\"level\":\"ERROR\",\"message\":\"failed\"}",false).startsWith("Ошибка"),"Structured Mieru errors remain visible");
        AppSettings settings=new AppSettings();check(Sidecar.xrayConfig(profile,settings,10808,"fixture","fixture").getJSONObject("log").getString("access").equals("none"),"Normal Xray config disables per-connection access output at the source");
        settings.logLevel="diagnostic";check(Sidecar.xrayConfig(profile,settings,10808,"fixture","fixture").getJSONObject("log").getString("access").isEmpty(),"Explicit diagnostic mode retains Xray access output");
        settings.logLevel="none";check(Sidecar.xrayConfig(profile,settings,10808,"fixture","fixture").getJSONObject("log").getString("loglevel").equals("none"),"Disabled logging also disables the Xray logger");String disabled=ConfigBuilder.build(profile,10808,"fixture","fixture",settings);check(new JSONObject(disabled).getJSONObject("log").getBoolean("disabled"),"Disabled logging disables native sing-box generation");Libbox.checkConfig(disabled);check(true,"Real libbox accepts disabled native logging config");
        try(Sidecar sidecar=new Sidecar(getTargetContext())){sidecar.start(profile,settings);check(sidecar.alive(),"Real Xray starts with access and error output disabled");}
        messages.clear();byte[] bytes=("a".repeat(4095)+"\n"+"b".repeat(5000)+"\nпривет\nfinal").getBytes(StandardCharsets.UTF_8);CoreLog.drain(new ByteArrayInputStream(bytes),messages::add);check(messages.size()==3&&messages.get(0).length()==4095&&messages.get(1).equals("привет")&&messages.get(2).equals("final"),"Buffered log drain preserves UTF-8 and drops oversized lines across buffer boundaries");
        check(!CoreLog.safe(profile,"Authorization: Bearer private-fixture https://example.com/private").contains("private-fixture"),"Compiled redaction patterns keep Authorization and URL tokens private");
        // Same real JNI LogEntry wrapper and trace workload; only Java consumer differs.
        List<Long> before=new ArrayList<>(),after=new ArrayList<>();LegacyCoreLog113 legacy=new LegacyCoreLog113(profile,false,line->{});CoreLog current=new CoreLog(profile,false,line->{});
        Runnable oldWork=()->{for(int i=0;i<30;i++)legacy.writeLogs(entries(6,"TRACE[0000] [123 0ms] dns: exchange fixture.example IN A",100));};
        Runnable newWork=()->{for(int i=0;i<30;i++)current.writeLogs(entries(6,"TRACE[0000] [123 0ms] dns: exchange fixture.example IN A",100));};
        oldWork.run();newWork.run();for(int i=0;i<3;i++){if(i%2==0){before.add(cpu(oldWork));after.add(cpu(newWork));}else{after.add(cpu(newWork));before.add(cpu(oldWork));}}
        Collections.sort(before);Collections.sort(after);JSONObject measurement=new JSONObject().put("nativeEntriesPerRun",3000).put("runs",3).put("baseline113MedianThreadCpuMs",before.get(1)/1000000.0).put("current114MedianThreadCpuMs",after.get(1)/1000000.0).put("scope","Java log consumer only; no phone battery measurement");
        check(before.get(1)>0&&after.get(1)>0,"Thread CPU comparison has nonzero samples for both real JNI consumers");
        result.putString("stream",String.join("\n",checks)+"\nLOG_CPU_RESULT "+measurement+"\nPASSED "+checks.size()+" log/energy checks\n");
    }catch(Throwable failure){result.putString("stream",String.join("\n",checks)+"\nFAILED "+failure+"\n");}finish(result.getString("stream","").contains("FAILED")?1:-1,result);}
}
