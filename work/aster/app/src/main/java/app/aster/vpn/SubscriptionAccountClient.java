package app.aster.vpn;
import android.net.Uri;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Public subscription metadata plus an optional, token-authenticated website adapter. */
final class SubscriptionAccountClient {
    private static final int MAX_RESPONSE = 512 * 1024;
    private static final String BRIDGE_PATH = "/api/clickhide/v1/";
    interface Transport{HttpsURLConnection open(URL url)throws IOException;}
    static final Transport NETWORK=url->(HttpsURLConnection)url.openConnection();
    static String subscriptionId(Subscription sub)throws Exception{String api=SubscriptionClient.metadataApiUrl(sub.url);if(api==null)throw new IOException("Подробности этой подписки доступны в кабинете провайдера");String path=new URL(api).getPath();return path.replaceFirst("/$","").substring(path.replaceFirst("/$","").lastIndexOf('/')+1);}
    static String origin(String value)throws Exception{URL u=NetworkRules.webUrl(value,true);return new URL(u.getProtocol(),u.getHost(),u.getPort(),"").toExternalForm();}
    static JSONObject fetch(Subscription sub)throws Exception{return fetch(sub,ClientIdentity.get(),NETWORK);}
    static JSONObject fetch(Subscription sub,ClientIdentity identity,Transport transport)throws Exception{
        String id=subscriptionId(sub);JSONObject old=SubscriptionAccount.cached(sub);JSONObject fallback=old.optString("subscriptionId").equals(id)?new JSONObject(old.toString()):new JSONObject();fallback.remove("bridge");fallback.remove("accessToken");fallback.remove("portalUrl");fallback.put("stale",fallback.optInt("deviceCount",-1)>=0).put("schema",1).put("subscriptionId",id).put("nativeReady",false).put("expiresAt",sub.expires).put("deviceCount",fallback.optInt("deviceCount",-1)).put("deviceLimit",fallback.optInt("deviceLimit",-1));String website=sub.webUrl,token="";
        JSONObject data=null;try{data=request(SubscriptionClient.metadataApiUrl(sub.url),null,null,identity,transport);}catch(Exception problem){if(website.isEmpty())throw problem;}JSONObject user=data==null?null:data.optJSONObject("user");if(user!=null&&data.optBoolean("isFound",true)){
            if(user.has("shortUuid")&&!id.equals(user.optString("shortUuid")))throw new IOException("Сервис вернул данные другой подписки");
            long expiry=SubscriptionAccount.expiry(user.opt("expiresAt"));if(expiry>0)fallback.put("expiresAt",expiry);if(user.has("limitIp"))fallback.put("deviceLimit",Math.max(0,user.optInt("limitIp")));
            String username=SubscriptionLabels.clean(user.optString("username"),80);if(!username.isEmpty())fallback.put("username",username);token=user.optString("magicToken","");
        }
        if(website.isEmpty())return fallback;
        String base=origin(website);if(!token.isEmpty()&&token.matches("[A-Za-z0-9_+=/.-]{16,512}"))website=base+"/auth/magic/"+Uri.encode(token);fallback.put("portalUrl",website);
        if(token.isEmpty()){Uri u=Uri.parse(website);token=u.getQueryParameter("m");if(token==null&&u.getPath()!=null&&u.getPath().startsWith("/auth/magic/"))token=u.getLastPathSegment();}
        if(token==null||!token.matches("[A-Za-z0-9_+=/.-]{16,512}"))return fallback;
        String bridge=base+BRIDGE_PATH;
        try{JSONObject account=request(bridge+"account",token,new JSONObject().put("subscriptionId",id),identity,transport);if(account.optInt("schema")!=1||!id.equals(account.optString("subscriptionId")))throw new IOException("Не удалось проверить данные подписки");if(account.optLong("expiresAt")<=0)account.put("expiresAt",fallback.optLong("expiresAt"));if(account.optString("username").isEmpty()&&fallback.has("username"))account.put("username",fallback.getString("username"));return SubscriptionAccount.clean(account).put("nativeReady",true).put("stale",false).put("bridge",bridge).put("accessToken",token).put("portalUrl",website);}
        catch(Exception unavailable){return fallback;}
    }
    static JSONObject action(Subscription sub,JSONObject body)throws Exception{return action(sub,body,NETWORK);}
    static JSONObject action(Subscription sub,JSONObject body,Transport transport)throws Exception{
        String endpoint;
        switch (body.optString("action")) {
            case "removeDevice": endpoint = "devices/remove"; break;
            case "downgrade": endpoint = "limit"; break;
            case "renew": case "upgrade": endpoint = "checkout"; break;
            default: throw new IOException("Неизвестное действие в кабинете");
        }
        JSONObject account=SubscriptionAccount.cached(sub);
        String id=subscriptionId(sub), bridge=bridge(sub,account,id);
        body=new JSONObject(body.toString()).put("subscriptionId",id);
        return request(bridge+endpoint,account.getString("accessToken"),body,ClientIdentity.get(),transport);
    }
    private static String bridge(Subscription sub, JSONObject account, String id)throws Exception{
        if(!account.optBoolean("nativeReady"))throw new IOException("Действие доступно в личном кабинете");
        if (sub.webUrl.isEmpty() || !id.equals(account.optString("subscriptionId"))) throw new IOException("Данные кабинета устарели");
        String websiteOrigin = origin(sub.webUrl);
        String canonical = websiteOrigin + BRIDGE_PATH;
        if (!canonical.equals(account.optString("bridge")) || !websiteOrigin.equals(origin(account.getString("portalUrl")))) {
            throw new IOException("Адрес кабинета изменился. Обновите данные подписки");
        }
        return canonical;
    }
    static JSONObject reloadBridge(Subscription sub)throws Exception{JSONObject old=SubscriptionAccount.cached(sub);String id=subscriptionId(sub),bridge=bridge(sub,old,id);JSONObject fresh=request(bridge+"account",old.getString("accessToken"),new JSONObject().put("subscriptionId",id),ClientIdentity.get(),NETWORK);if(fresh.optInt("schema")!=1||!id.equals(fresh.optString("subscriptionId")))throw new IOException("Не удалось проверить данные подписки");if(fresh.optString("username").isEmpty()&&old.has("username"))fresh.put("username",old.getString("username"));return SubscriptionAccount.clean(fresh).put("nativeReady",true).put("stale",false).put("bridge",bridge).put("accessToken",old.getString("accessToken")).put("portalUrl",old.getString("portalUrl"));}
    static JSONObject request(String address,String token,JSONObject body,ClientIdentity identity,Transport transport)throws Exception{
        if(SettingsReset.inProgress||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        if (token != null && !token.matches("[A-Za-z0-9_+=/.-]{16,512}")) throw new IOException("Неверный токен кабинета");
        if (body != null && body.has("requestId") && !body.optString("requestId").matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IOException("Неверный идентификатор операции");
        }
        URL target=NetworkRules.webUrl(address,true);HttpsURLConnection c=transport.open(target);
        try{c.setConnectTimeout(10000);c.setReadTimeout(body==null?12000:body.has("requestId")?50000:25000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-store");c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent",SubscriptionClient.USER_AGENT);c.setRequestProperty("x-hwid",identity.hwid);c.setRequestProperty("x-device-os","Android");c.setRequestProperty("x-ver-os",identity.osVersion);c.setRequestProperty("x-device-model",identity.model);
            if(token!=null){if(!token.matches("[A-Za-z0-9_+=/.-]{16,512}"))throw new IOException("Неверный токен кабинета");c.setRequestProperty("Authorization","Bearer "+token);}if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=utf-8");if(body.has("requestId"))c.setRequestProperty("Idempotency-Key",body.getString("requestId"));byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            int code=c.getResponseCode();if(code>=300&&code<400)throw new IOException("Кабинет временно недоступен");
            if (c.getContentLengthLong() > MAX_RESPONSE) throw new IOException("Ответ кабинета слишком большой");
            InputStream stream=code==200?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();if(stream!=null)try(InputStream in=stream){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(SettingsReset.inProgress||Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(bytes.size()+n>MAX_RESPONSE)throw new IOException("Ответ кабинета слишком большой");bytes.write(b,0,n);}}JSONObject result;try{result=JsonLimits.object(bytes.toString("UTF-8"),MAX_RESPONSE);}catch(Exception invalid){throw new IOException("Кабинет временно недоступен");}if(code!=200||result.optBoolean("ok",true)==false)throw new IOException(SubscriptionClient.message(result.optString("error","Кабинет временно недоступен"),200));return result;
        }finally{c.disconnect();}
    }
}
