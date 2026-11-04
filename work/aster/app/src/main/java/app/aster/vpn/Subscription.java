package app.aster.vpn;
import org.json.*;
import java.net.URL;
import java.util.UUID;

/** Encrypted subscription metadata and the status of its cached servers. */
public final class Subscription {
    public String id=UUID.randomUUID().toString(),name="",url="",userAgent="",lastError="";
    public String announce="",customNote="",webUrl="",supportUrl="";
    public String refreshToken="";
    public String account="",accountError="";public long accountUpdated=0,accountAttempt=0;
    public boolean providerName=true,followProvider=true;
    public int refreshHours=1,providerRefreshHours=-1;
    public long lastAttempt=0,lastUpdated=0,uploaded=-1,downloaded=-1,total=-1,expires=0;
    public void validate() throws Exception {
        URL parsed;try{parsed=new URL(url.trim());}catch(Exception e){throw new Exception("Укажите полный HTTPS-адрес подписки");}
        if(!parsed.getProtocol().equals("https")||parsed.getHost().isEmpty()||parsed.getUserInfo()!=null)throw new Exception("Нужна HTTPS-ссылка подписки без логина и пароля в адресе");
        url=ImportLink.subscriptionUrl(url);if(name.trim().isEmpty())name=parsed.getHost();if(name.length()>200)throw new Exception("Название подписки: до 200 символов");
        SubscriptionClient.userAgent(userAgent);if(refreshHours<0||refreshHours>168||providerRefreshHours< -1||providerRefreshHours>168)throw new Exception("Интервал обновления: 0–168 часов");
    }
    public String host(){try{return new URL(url).getHost();}catch(Exception e){return "Подписка";}}
    public boolean due(long now){return refreshHours>0&&now-lastAttempt>=refreshHours*3600000L;}
    public String requestKey(){return url+"\n"+userAgent;}
    String accountRequestKey(){return requestKey()+"\n"+webUrl;}
    public JSONObject json()throws JSONException{return new JSONObject().put("account",account).put("accountAttempt",accountAttempt).put("accountUpdated",accountUpdated).put("accountError",accountError).put("refreshToken",refreshToken).put("id",id).put("name",name).put("url",url).put("userAgent",userAgent).put("announce",announce).put("customNote",customNote).put("webUrl",webUrl).put("supportUrl",supportUrl).put("providerName",providerName).put("refreshHours",refreshHours).put("followProvider",followProvider).put("providerRefreshHours",providerRefreshHours).put("lastAttempt",lastAttempt).put("lastUpdated",lastUpdated).put("lastError",lastError).put("uploaded",uploaded).put("downloaded",downloaded).put("total",total).put("expires",expires);}
    public static Subscription read(JSONObject o){Subscription s=new Subscription();s.account=o.optString("account");s.accountAttempt=o.optLong("accountAttempt");s.accountUpdated=o.optLong("accountUpdated");s.accountError=o.optString("accountError");s.id=o.optString("id",s.id);s.refreshToken=o.optString("refreshToken");s.name=o.optString("name");s.url=o.optString("url");s.userAgent=o.optString("userAgent");s.announce=o.optString("announce");s.customNote=o.optString("customNote");s.webUrl=o.optString("webUrl");s.supportUrl=o.optString("supportUrl");s.providerName=o.optBoolean("providerName",true);s.refreshHours=o.optInt("refreshHours",1);s.followProvider=o.optBoolean("followProvider",s.refreshHours==12||!o.has("refreshHours"));s.providerRefreshHours=o.optInt("providerRefreshHours",-1);if(!o.has("followProvider")&&s.refreshHours==12)s.refreshHours=1;s.lastAttempt=o.optLong("lastAttempt");s.lastUpdated=o.optLong("lastUpdated");s.lastError=o.optString("lastError");s.uploaded=o.optLong("uploaded",-1);s.downloaded=o.optLong("downloaded",-1);s.total=o.optLong("total",-1);s.expires=o.optLong("expires");return s;}
}
