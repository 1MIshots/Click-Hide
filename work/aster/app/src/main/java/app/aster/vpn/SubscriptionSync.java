package app.aster.vpn;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Replacement is scoped to one group and keeps unchanged server IDs and user names. */
public final class SubscriptionSync {
    public static String identity(Profile p)throws Exception{
        JSONObject o=new JSONObject(p.config.toString());o.remove("tag");byte[] bytes=MessageDigest.getInstance("SHA-256").digest((p.protocol+"|"+canonical(o)).getBytes(StandardCharsets.UTF_8));
        StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    private static String canonical(Object value)throws JSONException{
        if(value instanceof JSONObject){JSONObject o=(JSONObject)value;List<String> keys=new ArrayList<>();Iterator<String> it=o.keys();while(it.hasNext())keys.add(it.next());Collections.sort(keys);StringBuilder out=new StringBuilder("{");for(String key:keys){if(out.length()>1)out.append(',');out.append(JSONObject.quote(key)).append(':').append(canonical(o.get(key)));}return out.append('}').toString();}
        if(value instanceof JSONArray){JSONArray a=(JSONArray)value;StringBuilder out=new StringBuilder("[");for(int i=0;i<a.length();i++){if(i>0)out.append(',');out.append(canonical(a.get(i)));}return out.append(']').toString();}
        return value instanceof String?JSONObject.quote((String)value):String.valueOf(value);
    }
    public static List<Profile> merge(List<Profile> current,Subscription s,List<Profile> incoming)throws Exception{
        if(incoming.isEmpty())throw new Exception("Подписка не содержит рабочих серверов");Map<String,Profile> old=new LinkedHashMap<>();List<Profile> merged=new ArrayList<>();
        for(Profile p:current){if(p.subscriptionId.equals(s.id))old.put(identity(p),p);else merged.add(p);}Set<String> seen=new HashSet<>();
        for(Profile p:incoming){p.validate();String key=identity(p);if(!seen.add(key))continue;Profile previous=old.get(key);Profile next=Profile.read(p.json());next.subscriptionId=s.id;next.source=s.url;next.sourceUserAgent=s.userAgent;next.favorite=previous!=null&&previous.favorite;if(previous!=null)next.id=previous.id;next.userRenamed=false;merged.add(next);}return merged;
    }
}
