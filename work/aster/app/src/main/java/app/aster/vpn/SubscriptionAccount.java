package app.aster.vpn;
import org.json.*;
import java.time.Instant;
import java.util.Locale;

/** Account information is cached inside the encrypted profile store, never preferences or logs. */
final class SubscriptionAccount {
    static JSONObject cached(Subscription sub){try{return clean(JsonLimits.object(sub.account,1024*1024));}catch(Exception missing){return new JSONObject();}}
    static JSONObject clean(JSONObject data)throws JSONException{for(String key:new String[]{"devices","plans","upgrades","downgrades","paymentMethods"}){JSONArray source=data.optJSONArray(key);if(source==null){data.remove(key);continue;}JSONArray kept=new JSONArray();for(int i=0;i<Math.min(200,source.length());i++){JSONObject row=source.optJSONObject(i);if(row==null)continue;if(row.has("methods")){JSONArray methods=row.optJSONArray("methods"),valid=new JSONArray();if(methods!=null)for(int m=0;m<Math.min(20,methods.length());m++){JSONObject method=methods.optJSONObject(m);if(method!=null&&method.optString("id").matches("yookassa|platega|yoomoney|wata|wata2"))valid.put(method);}row.put("methods",valid);}if(key.equals("paymentMethods")&&!row.optString("id").matches("yookassa|platega|yoomoney|wata|wata2"))continue;kept.put(row);}data.put(key,kept);}return data;}
    static long expiry(Object value){try{if(value instanceof Number){long n=((Number)value).longValue();return n>32000000000L?n/1000:Math.max(0,n);}return Instant.parse(String.valueOf(value)).getEpochSecond();}catch(Exception invalid){return 0;}}
    static long days(long expires,long now){return expires<=now?0:1+(expires-now-1)/86400;}
    static String plural(long count,String one,String few,String many){long n=Math.abs(count)%100;return n>=11&&n<=14?many:n%10==1?one:n%10>=2&&n%10<=4?few:many;}
    static String remaining(long expires,long now){if(expires<=0)return "Срок не указан";if(expires<=now)return "Подписка истекла";long n=days(expires,now);return n+" "+plural(n,"день","дня","дней");}
    static String devices(int count,int limit){String used=count<0?"—":String.valueOf(count);return limit<0?(count<0?"Нет данных":used+" "+plural(count,"устройство","устройства","устройств")):used+" / "+(limit==0?"∞":String.valueOf(limit));}
    static String deviceName(JSONObject device){if(device==null)return "Устройство";for(String key:new String[]{"name","custom_name","model","os"}){String value=SubscriptionClient.message(device.optString(key),100);if(!value.isEmpty())return value;}return "Устройство";}
    static String planLabel(JSONObject plan){if(plan==null)return "Тариф недоступен";int days=plan.optInt("days");int limit=plan.optInt("deviceLimit",-1);return (days>0?days+" "+plural(days,"день","дня","дней"):SubscriptionClient.message(plan.optString("name"),80))+" · "+SubscriptionClient.message(plan.optString("price"),32)+" "+SubscriptionClient.message(plan.optString("currency","RUB"),8)+(limit>=0?" · "+(limit==0?"∞":limit)+" устр.":"");}
    static String price(String value,String currency){try{java.math.BigDecimal n=new java.math.BigDecimal(value);if(n.signum()<0)return "Сумма уточняется";java.text.DecimalFormat format=new java.text.DecimalFormat("#,##0.##",java.text.DecimalFormatSymbols.getInstance(new Locale("ru","RU")));return format.format(n)+" "+(currency.equalsIgnoreCase("RUB")?"₽":SubscriptionClient.message(currency,8));}catch(Exception invalid){return "Сумма уточняется";}}
    static String duration(long count){return count>0?count+" "+plural(count,"день","дня","дней"):"Срок по тарифу";}
    static String deviceLimit(int count){return count<0?"Лимит не указан":count==0?"Безлимит устройств":count+" "+plural(count,"устройство","устройства","устройств");}
    static boolean paymentExpired(JSONObject data,long now){JSONObject p=data.optJSONObject("payment");return p!=null&&p.optLong("expiresAt")>0&&now>=p.optLong("expiresAt");}
    static boolean reusablePayment(JSONObject data,String kind,int option,String method,long now){JSONObject p=data.optJSONObject("payment");return p!=null&&!SubscriptionClient.safeWebUrl(data.optString("paymentUrl")).isEmpty()&&p.optLong("expiresAt")>now&&p.optString("kind").equals(kind)&&p.optInt("optionId",-1)==option&&p.optString("method").equals(method);}
    static boolean paymentFulfilled(JSONObject old,JSONObject fresh){JSONObject p=old.optJSONObject("payment");if(p!=null&&p.optString("kind").equals("upgrade")){int target=p.optInt("deviceLimit",-1),limit=fresh.optInt("deviceLimit",-1);return target>0&&(limit==0||limit>=target);}return fresh.optLong("expiresAt")>old.optLong("expiresAt");}
}
