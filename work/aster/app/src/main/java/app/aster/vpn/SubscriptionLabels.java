package app.aster.vpn;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Short, stable account labels never expose a subscription URL, token or full identifier. */
final class SubscriptionLabels {
    private static final java.util.regex.Pattern CONTROL=java.util.regex.Pattern.compile("[\\p{Cntrl}\\p{Cf}]"),SPACE=java.util.regex.Pattern.compile("\\s+");
    static String clean(String value,int limit){if(value==null)return "";value=SPACE.matcher(CONTROL.matcher(value).replaceAll(" ")).replaceAll(" ").trim();return value.length()>limit?value.substring(0,limit):value;}
    static String title(Subscription sub){String name=clean(sub.name,200),host=sub.host();if(name.isEmpty()||name.contains("://"))return "Подписка";if(!host.isEmpty()&&!host.equals("Подписка"))name=name.replaceAll("(?i)"+java.util.regex.Pattern.quote(host),"Подписка");return name;}
    static String shortId(Subscription sub){try{String key=sub.id.isEmpty()?sub.url:sub.id;byte[] digest=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));char[] hex="0123456789ABCDEF".toCharArray(),result=new char[8];for(int i=0;i<4;i++){int value=digest[i]&255;result[i*2]=hex[value>>>4];result[i*2+1]=hex[value&15];}return new String(result);}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    // Display labels only need a few scalar fields; do not clean/copy every device and plan array.
    private static JSONObject data(Subscription sub){try{return JsonLimits.object(sub.account,1024*1024);}catch(Exception missing){return new JSONObject();}}
    private static String account(Subscription sub,JSONObject data){String name=clean(data.optString("username"),80);if(name.isEmpty()){JSONObject user=data.optJSONObject("user");if(user!=null)name=clean(user.optString("username"),80);}String host=sub.host();if(!host.isEmpty()&&!host.equals("Подписка"))name=name.replaceAll("(?i)"+java.util.regex.Pattern.quote(host),"…");return name;}
    static String account(Subscription sub){return account(sub,data(sub));}
    private static String contact(JSONObject data){JSONObject registration=data.optJSONObject("registration");if(registration==null)return "";String kind=registration.optString("kind");if(kind.equals("website")){String email=clean(registration.optString("email"),254);return email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")?"Почта: "+email:"";}if(kind.equals("telegram")){String username=clean(registration.optString("username"),64).replaceFirst("^@","");return username.matches("[A-Za-z0-9_]{1,64}")?"Telegram: @"+username:"Telegram: имя пользователя не задано";}return "";}
    static String contact(Subscription sub){return contact(data(sub));}
    static final class Info{final String title,account,contact,id,detail;Info(Subscription sub){JSONObject data=data(sub);title=title(sub);account=account(sub,data);contact=contact(data);id=shortId(sub);detail=(account.isEmpty()?"":"Аккаунт: "+account+" · ")+"ID "+id+(contact.isEmpty()?"":"\n"+contact);}}
    static Info prepare(Subscription sub){return new Info(sub);}
    static String detail(Subscription sub){return prepare(sub).detail;}
}
