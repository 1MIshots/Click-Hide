package app.aster.vpn;

import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Bounded native diagnostics; profile credentials and URL tokens never reach the journal. */
final class CoreLog implements CommandClientHandler {
    // libbox exposes severity separately (panic=0 ... warn=3 ... trace=6).
    // Reject verbose entries before transferring their strings across JNI or redacting them.
    private static final String PRIVATE_KEYS="passwords?|passwd|pass|authorization|proxy-authorization|(?:access|refresh)[_-]?tokens?|tokens?|secrets?|uuid|private[_-]?keys?|(?:x[-_]?)?hwid|email|username";
    private static final Pattern ANSI=Pattern.compile("\u001b\\[[0-9;]*[a-zA-Z]"),PROFILE=Pattern.compile("(?i)(?:vless|trojan|tuic|anytls|hysteria2|hy2|naive(?:\\+(?:https|quic))?|mieru[s]?|happ|incy|clickhide)://[^\\s]+"),URL=Pattern.compile("(?i)https?://[^\\s]+"),UUID=Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"),CONTROL=Pattern.compile("[\\p{Cntrl}&&[^\\t]]"),EMAIL=Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern JSON_PRIVATE=Pattern.compile("(?i)([\"'](?:"+PRIVATE_KEYS+")[\"']\\s*:\\s*)(?:\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|(?:\\[|\\{)[^\\r\\n]*|[\"'][^\\r\\n]*|[^\\s,;}]+)"),SECRET=Pattern.compile("(?i)(\\b(?:"+PRIVATE_KEYS+")\\s*[:=]\\s*)[^\\r\\n]*");
    private static final Set<String> PROFILE_KEYS=new HashSet<>(Arrays.asList("password","uuid","id","importlink","pass","private_key","privatekey","secret","token"));
    private static final Pattern NATIVE_ERROR=Pattern.compile("(?i)(?:\\[(?:error|fatal|panic)\\]|\"level\"\\s*:\\s*\"(?:error|fatal|panic)\"|(?:^|\\s)(?:ERROR|FATAL|PANIC)(?:\\[|\\s|:))"),NATIVE_WARN=Pattern.compile("(?i)(?:\\[warn(?:ing)?\\]|\"level\"\\s*:\\s*\"warn(?:ing)?\"|(?:^|\\s)WARN(?:ING)?(?:\\[|\\s|:))");
    private static final Pattern TCP_CLOSE=Pattern.compile(
            "(?:^|\\s)connection: connection (?:upload|download) closed: close tcp \\S+->\\S+: endpoint not connected\\s*$");
    private final Profile profile;private final Consumer<String> output;private final boolean verbose;private CommandClient client;
    CoreLog(Profile profile,boolean verbose,Consumer<String> output){this.profile=profile;this.verbose=verbose;this.output=output;}
    void start()throws Exception{CommandClientOptions options=new CommandClientOptions();options.addCommand(Libbox.CommandLog);client=new CommandClient(this,options);client.connect();}
    void close(){if(client!=null){try{client.disconnect();}catch(Exception ignored){}client=null;}}
    public void writeLogs(LogIterator logs){
        int emitted=0;
        while(logs.hasNext()){
            LogEntry entry=logs.next();
            int level=entry.getLevel();
            if(level>3&&(!verbose||emitted>=100))continue;
            String message=entry.getMessage();
            if(level==2&&isTcpCloseNotice(message)){
                if(!verbose||emitted>=100)continue;
                level=5;
            }
            output.accept(prefix(level,"")+safe(profile,message));
            emitted++;
        }
    }
    static boolean isTcpCloseNotice(String line){return TCP_CLOSE.matcher(ANSI.matcher(line).replaceAll("")).find();}
    private static String prefix(int level,String source){return (level<=2?"Ошибка ядра":level==3?"Предупреждение ядра":"Ядро")+(source.isEmpty()?"":" "+source)+": ";}
    static String nativeLine(Profile profile,String raw,boolean verbose){int level=NATIVE_ERROR.matcher(raw).find()?2:NATIVE_WARN.matcher(raw).find()?3:4;if(!verbose&&level>3)return null;return prefix(level,profile.label())+safe(profile,raw);}
    public void clearLogs(){}public void connected(){}public void disconnected(String reason){}public void initializeClashMode(StringIterator modes,String current){}public void setDefaultLogLevel(int level){}public void updateClashMode(String mode){}public void writeConnectionEvents(ConnectionEvents events){}public void writeGroups(OutboundGroupIterator groups){}public void writeOutbounds(OutboundGroupItemIterator outbounds){}public void writeStatus(StatusMessage status){}
    static String safe(Profile profile,String value){String message=value==null?"":value;if(message.length()>16384)return "[слишком длинная запись скрыта]";message=ANSI.matcher(message).replaceAll("");
        if(profile!=null)try{message=redact(message,profile.config);}catch(Exception ignored){}
        message=PROFILE.matcher(message).replaceAll("[профиль скрыт]");message=URL.matcher(message).replaceAll("[URL скрыт]");message=JSON_PRIVATE.matcher(message).replaceAll("$1\"***\"");message=SECRET.matcher(message).replaceAll("$1***");message=UUID.matcher(message).replaceAll("[ID]");message=EMAIL.matcher(message).replaceAll("[почта скрыта]");message=CONTROL.matcher(message).replaceAll(" ").trim();
        return message.length()>1200?message.substring(0,1200)+"…":message;
    }
    private static String redact(String text,JSONObject object)throws JSONException{Iterator<String> keys=object.keys();while(keys.hasNext()){String key=keys.next();Object value=object.get(key);if(value instanceof JSONObject)text=redact(text,(JSONObject)value);else if(value instanceof JSONArray){JSONArray values=(JSONArray)value;for(int i=0;i<values.length();i++)if(values.optJSONObject(i)!=null)text=redact(text,values.getJSONObject(i));}else if(value instanceof String&&PROFILE_KEYS.contains(key.toLowerCase(Locale.ROOT))&&!((String)value).isEmpty())text=text.replace((String)value,"***");}return text;}
    static void drain(InputStream in,Consumer<String> output)throws IOException{ByteArrayOutputStream line=new ByteArrayOutputStream();byte[] buffer=new byte[4096];boolean dropped=false;int count;while((count=in.read(buffer))!=-1){for(int i=0;i<count;i++){int value=buffer[i]&255;if(value=='\n'){if(!dropped&&line.size()>0)output.accept(line.toString("UTF-8"));line.reset();dropped=false;}else if(line.size()<4096)line.write(value);else dropped=true;}}if(!dropped&&line.size()>0)output.accept(line.toString("UTF-8"));}
}
