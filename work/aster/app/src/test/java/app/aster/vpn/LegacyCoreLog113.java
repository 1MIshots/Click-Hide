package app.aster.vpn;

import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Bounded native diagnostics; profile credentials and URL tokens never reach the journal. */
final class LegacyCoreLog113 implements CommandClientHandler {
    private final Profile profile;private final Consumer<String> output;private final boolean verbose;private CommandClient client;
    LegacyCoreLog113(Profile profile,boolean verbose,Consumer<String> output){this.profile=profile;this.verbose=verbose;this.output=output;}
    void start()throws Exception{CommandClientOptions options=new CommandClientOptions();options.addCommand(Libbox.CommandLog);client=new CommandClient(this,options);client.connect();}
    void close(){if(client!=null){try{client.disconnect();}catch(Exception ignored){}client=null;}}
    public void writeLogs(LogIterator logs){int count=0;while(logs.hasNext()&&count++<100){String message=safe(profile,logs.next().getMessage());if(verbose||!message.matches("(?s)^(?:TRACE|DEBUG|INFO)\\b.*"))output.accept(message);}}
    public void clearLogs(){}public void connected(){}public void disconnected(String reason){}public void initializeClashMode(StringIterator modes,String current){}public void setDefaultLogLevel(int level){}public void updateClashMode(String mode){}public void writeConnectionEvents(ConnectionEvents events){}public void writeGroups(OutboundGroupIterator groups){}public void writeOutbounds(OutboundGroupItemIterator outbounds){}public void writeStatus(StatusMessage status){}
    static String safe(Profile profile,String value){String message=value==null?"":value;message=message.replaceAll("\u001b\\[[0-9;]*[a-zA-Z]","");
        if(profile!=null)try{message=redact(message,profile.config);}catch(Exception ignored){}
        message=message.replaceAll("(?i)(?:vless|trojan|anytls|hysteria2|hy2|naive(?:\\+https)?|mieru[s]?)://[^\\s]+","[профиль скрыт]")
            .replaceAll("https?://[^\\s]+","[URL скрыт]")
            .replaceAll("(?i)(authorization\\s*[:=]\\s*).*","$1***")
            .replaceAll("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}","[ID]")
            .replaceAll("(?i)((?:password|authorization|token|secret|uuid|private_key)\\s*[:=]\\s*)[^\\s,;]+","$1***")
            .replaceAll("[\\p{Cntrl}&&[^\\t]]"," ").trim();
        return message.length()>1200?message.substring(0,1200)+"…":message;
    }
    private static String redact(String text,JSONObject object)throws JSONException{Iterator<String> keys=object.keys();while(keys.hasNext()){String key=keys.next();Object value=object.get(key);if(value instanceof JSONObject)text=redact(text,(JSONObject)value);else if(value instanceof JSONArray){JSONArray values=(JSONArray)value;for(int i=0;i<values.length();i++)if(values.optJSONObject(i)!=null)text=redact(text,values.getJSONObject(i));}else if(value instanceof String&&Arrays.asList("password","uuid","id","importLink","pass","private_key","privateKey","secret","token").contains(key)&&!((String)value).isEmpty())text=text.replace((String)value,"***");}return text;}
    static void drain(InputStream in,Consumer<String> output)throws IOException{ByteArrayOutputStream line=new ByteArrayOutputStream();boolean dropped=false;int value;while((value=in.read())!=-1){if(value=='\n'){if(!dropped&&line.size()>0)output.accept(line.toString("UTF-8"));line.reset();dropped=false;}else if(line.size()<4096)line.write(value);else dropped=true;}if(!dropped&&line.size()>0)output.accept(line.toString("UTF-8"));}
}
