package app.aster.vpn;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import android.util.Base64;
import android.os.SystemClock;
import org.json.*;
import java.time.Instant;

/** HTTPS subscription transport. Error messages never include the private URL or response body. */
public final class SubscriptionClient {
    private static final int MAX_BODY = 2 * 1024 * 1024;
    private static final int IO_TIMEOUT = 15000;
    private static final long REQUEST_BUDGET = 60000;
    public static final String USER_AGENT=AppInfo.USER_AGENT;
    public static final class Result{
        public List<Profile> profiles;public int skipped=0;public boolean usedMetadataApi=false;public String title="";public long uploaded=-1,downloaded=-1,total=-1,expires=0;
        public String announce="",webUrl="",supportUrl="";
        public int refreshHours=-1;
        public Result(List<Profile> profiles){this.profiles=profiles;}
    }
    public static final class DownloadProblem extends IOException {
        public DownloadProblem(String message) { super(message); }
    }
    public static List<Profile> fetch(String source) throws Exception {
        return fetch(source,"");
    }
    public static String userAgent(String requested) throws DownloadProblem {
        String value=requested==null?"":requested.trim();
        if(value.isEmpty()) return USER_AGENT;
        if(!value.matches("[\\x20-\\x7E]{1,256}")||requested.contains("\r")||requested.contains("\n")) throw new DownloadProblem("User-Agent должен состоять из одной строки латинских символов длиной до 256 знаков");
        return USER_AGENT;
    }
    public static List<Profile> fetch(String source,String requestedAgent) throws Exception {
        return fetchResult(source,requestedAgent).profiles;
    }
    public static Result fetchResult(String source,String requestedAgent) throws Exception {
        return fetchResult(source,requestedAgent,null);
    }
    public static Result fetchResult(String source,String requestedAgent,Proxy proxy) throws Exception {
        return fetchResult(source,requestedAgent,proxy,ClientIdentity.get(),(url,p)->(HttpsURLConnection)(p==null?url.openConnection():url.openConnection(p)));
    }
    interface ConnectionFactory{HttpsURLConnection open(URL url,Proxy proxy)throws IOException;}
    static Result fetchResult(String source,String requestedAgent,Proxy proxy,ClientIdentity identity,ConnectionFactory factory)throws Exception{
        return fetchResult(source,requestedAgent,proxy,identity,factory,REQUEST_BUDGET);
    }
    static Result fetchRecovery(android.content.Context context,String source,String agent)throws Exception{
        android.net.ConnectivityManager manager=context.getSystemService(android.net.ConnectivityManager.class);
        android.net.Network vpn=TunnelService.runningTun()?vpnNetwork(manager):null;
        try{
            return fetchResult(source,agent,null,ClientIdentity.get(),(url,p)->(HttpsURLConnection)url.openConnection(Proxy.NO_PROXY),vpn==null?6000:3000);
        }catch(DownloadProblem failure){
            if(vpn==null||failure.getMessage().contains("TLS")||failure.getMessage().contains("HTTP "))throw failure;
            android.net.Network route=vpn;
            return fetchResult(source,agent,null,ClientIdentity.get(),(url,p)->(HttpsURLConnection)route.openConnection(url,Proxy.NO_PROXY),3000);
        }
    }
    private static android.net.Network vpnNetwork(android.net.ConnectivityManager manager){
        if(manager==null)return null;
        android.net.Network active=manager.getActiveNetwork();
        android.net.NetworkCapabilities caps=active==null?null:manager.getNetworkCapabilities(active);
        if(caps!=null&&caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return active;
        for(android.net.Network network:manager.getAllNetworks()){
            caps=manager.getNetworkCapabilities(network);
            if(caps!=null&&caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return network;
        }
        return null;
    }
    private static Result fetchResult(String source,String requestedAgent,Proxy proxy,ClientIdentity identity,ConnectionFactory factory,long budget)throws Exception{
        long deadline = SystemClock.elapsedRealtime() + budget;
        Result original=new Result(new ArrayList<>());
        try{return fetchEndpoint(source,requestedAgent,proxy,identity,factory,original,deadline);}
        catch(Profile.SubscriptionNotice notice){
            String api=metadataApiUrl(source);if(api==null)throw notice;
            try{Result result=fetchEndpoint(api,requestedAgent,proxy,identity,factory,new Result(new ArrayList<>()),deadline);result.usedMetadataApi=true;
                if(result.title.isEmpty())result.title=original.title;if(result.announce.isEmpty())result.announce=original.announce;
                if(result.webUrl.isEmpty())result.webUrl=original.webUrl;if(result.supportUrl.isEmpty())result.supportUrl=original.supportUrl;
                if(result.uploaded<0)result.uploaded=original.uploaded;if(result.downloaded<0)result.downloaded=original.downloaded;if(result.total<0)result.total=original.total;if(result.expires==0)result.expires=original.expires;if(result.refreshHours<0)result.refreshHours=original.refreshHours;return result;}
            catch(Profile.SubscriptionDataException|Profile.SubscriptionAccessException missing){throw missing;}
            catch(DownloadProblem problem){throw problem;}
            catch(Exception failure){throw notice;}
        }
    }
    static String metadataApiUrl(String source){
        try{URL u=new URL(source);if(!u.getProtocol().equals("https")||u.getUserInfo()!=null||!u.getPath().matches("/sub/[A-Za-z0-9_-]{1,200}/?"))return null;
            return new URL(u,"/api"+u.getFile()).toExternalForm();
        }catch(Exception e){return null;}
    }
    private static Result fetchEndpoint(String source,String requestedAgent,Proxy proxy,ClientIdentity identity,ConnectionFactory factory,Result result,long deadline) throws Exception {
        String agent=userAgent(requestedAgent);
        URL origin = subscriptionUrl(null, source);
        URL target = origin;
        boolean sendIdentity=true;
        for(int redirects=0;redirects<=5;redirects++) {
            int timeout = remainingTimeout(deadline);
            sendIdentity=sendIdentity&&sameOrigin(origin,target);
            HttpsURLConnection connection = null;
            try {
                connection = factory.open(target,proxy);
                connection.setConnectTimeout(timeout);connection.setReadTimeout(timeout);connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);connection.setRequestProperty("Cache-Control","no-cache");connection.setRequestProperty("Pragma","no-cache");
                connection.setRequestProperty("User-Agent",agent);
                connection.setRequestProperty("Accept","*/*");
                connection.setRequestProperty("Accept-Language",Locale.getDefault().toLanguageTag());
                connection.setRequestProperty("x-client","ClickHide");
                connection.setRequestProperty("x-app-version",AppInfo.VERSION);
                if(sendIdentity){connection.setRequestProperty("x-hwid",identity.hwid);connection.setRequestProperty("x-device-os","Android");connection.setRequestProperty("x-ver-os",identity.osVersion);connection.setRequestProperty("x-device-model",identity.model);}
                int status=connection.getResponseCode();
                remainingTimeout(deadline);
                if(status==301||status==302||status==303||status==307||status==308) {
                    String location=connection.getHeaderField("Location");
                    if(location==null||location.trim().isEmpty()) throw new DownloadProblem("Сервер прислал перенаправление без адреса");
                    target=subscriptionUrl(target,location);continue;
                }
                if(enabled(connection.getHeaderField("x-hwid-max-devices-reached"))||enabled(connection.getHeaderField("x-hwid-limit")))throw new DownloadProblem("Достигнут лимит устройств подписки. Удалите старое устройство в кабинете провайдера.");
                if(enabled(connection.getHeaderField("x-hwid-not-supported")))throw new DownloadProblem("Сервис сообщает, что не получил HWID. Проверьте передачу заголовков на сервере подписки.");
                if(status==401||status==403||status==410)throw new Profile.SubscriptionAccessException("Сервер отклонил доступ к подписке (HTTP "+status+")");
                if(status!=200) throw new DownloadProblem("Сервер подписки вернул HTTP "+status);
                if (connection.getContentLengthLong() > MAX_BODY) throw new DownloadProblem("Размер подписки больше 2 МБ");
                String body;
                try(InputStream in=connection.getInputStream()) { body=read(in,deadline); }
                bodyMetadata(result,body);
                for(String key:METADATA_KEYS)parameter(result,key,connection.getHeaderField(key));jsonMetadata(result,body);
                Profile.ParsedSubscription parsed=Profile.parseSubscription(body);result.profiles=parsed.profiles;result.skipped=parsed.skipped;return result;
            } catch(SSLException e) { throw new DownloadProblem("Не удалось проверить TLS-сертификат сервера подписки"); }
            catch(SocketTimeoutException e) { throw new DownloadProblem("Сервер подписки не ответил вовремя"); }
            catch(UnknownHostException e) { throw new DownloadProblem("Не удалось определить адрес сервера подписки"); }
            catch(DownloadProblem problem) { throw problem; }
            catch(IOException e) { throw new DownloadProblem("Не удалось получить ответ сервера подписки. Проверьте сеть и повторите попытку."); }
            finally { if (connection != null) connection.disconnect(); }
        }
        throw new DownloadProblem("Сервер подписки прислал слишком много перенаправлений");
    }
    private static URL subscriptionUrl(URL base, String value) throws DownloadProblem {
        URL url;
        try { url = new URL(base, value); }
        catch (MalformedURLException failure) { throw new DownloadProblem("Некорректный адрес подписки или перенаправления"); }
        if (!url.getProtocol().equals("https") || url.getHost().isEmpty() || url.getUserInfo()!=null) {
            throw new DownloadProblem("Подписка и её перенаправления должны использовать HTTPS без логина в адресе");
        }
        return url;
    }
    private static int remainingTimeout(long deadline) throws DownloadProblem {
        if (Thread.currentThread().isInterrupted()) throw new DownloadProblem("Загрузка подписки прервана");
        long remaining = deadline - SystemClock.elapsedRealtime();
        if (remaining <= 0) throw new DownloadProblem("Истекло общее время загрузки подписки");
        return (int) Math.min(IO_TIMEOUT, remaining);
    }
    private static final String[] METADATA_KEYS={"profile-title","subscription-userinfo","announce","profile-web-page-url","support-url","profile-update-interval"};
    private static boolean sameOrigin(URL a,URL b){return a.getProtocol().equalsIgnoreCase(b.getProtocol())&&a.getHost().equalsIgnoreCase(b.getHost())&&(a.getPort()<0?a.getDefaultPort():a.getPort())==(b.getPort()<0?b.getDefaultPort():b.getPort());}
    private static boolean enabled(String s){return "true".equalsIgnoreCase(s)||"1".equals(s);}
    static String message(String value,int limit){if(value==null)return "";try{if(value.startsWith("base64:"))value=new String(Base64.decode(value.substring(7),Base64.DEFAULT),StandardCharsets.UTF_8);}catch(Exception invalid){return "";}value=value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","").trim();return value.length()>limit?value.substring(0,limit):value;}
    static String safeWebUrl(String value){if(value==null)return "";try{URL u=new URL(value.trim());return u.getProtocol().equals("https")&&!u.getHost().isEmpty()&&u.getUserInfo()==null&&value.length()<=2048?u.toExternalForm():"";}catch(Exception invalid){return "";}}
    static void parameter(Result result,String key,String value){if(value==null)return;switch(key.toLowerCase(Locale.ROOT)){
        case "profile-title":metadata(result,value,null);break;case "subscription-userinfo":metadata(result,null,value);break;
        case "announce":result.announce=message(value,4096);break;case "profile-web-page-url":result.webUrl=safeWebUrl(value);break;case "support-url":result.supportUrl=safeWebUrl(value);break;
        case "profile-update-interval":try{int n=Integer.parseInt(value.trim());if(n>=0&&n<=168)result.refreshHours=n;}catch(NumberFormatException ignored){}break;
    }}
    static void bodyMetadata(Result result,String raw){try{String decoded=Profile.decode(raw);if(decoded.startsWith("{")){JSONObject root=new JSONObject(decoded);for(String key:METADATA_KEYS)if(root.opt(key) instanceof String||root.opt(key) instanceof Number)parameter(result,key,root.get(key).toString());JSONObject headers=root.optJSONObject("headers");if(headers!=null){Iterator<String> keys=headers.keys();while(keys.hasNext()){String k=keys.next();if(headers.opt(k) instanceof String||headers.opt(k) instanceof Number)parameter(result,k,headers.get(k).toString());}}return;}
        for(String line:decoded.split("\\r?\\n")){line=line.trim();if(!line.startsWith("#"))continue;int split=line.indexOf(':');if(split>1)parameter(result,line.substring(1,split).trim(),line.substring(split+1).trim());}
    }catch(Exception ignored){}}
    static void jsonMetadata(Result result,String body){
        if(!body.trim().startsWith("{"))return;
        try{JSONObject root=new JSONObject(body);if(!root.has("links"))return;JSONObject user=root.optJSONObject("user");if(user==null)return;
            long used=user.optLong("trafficUsedBytes",-1),limit=user.optLong("trafficLimitBytes",-1);
            if(used>=0){result.uploaded=0;result.downloaded=used;}if(limit>=0)result.total=limit;
            Object expiry=user.opt("expiresAt");
            if(expiry instanceof Number){long n=((Number)expiry).longValue();if(n>0)result.expires=n>32000000000L?n/1000:n;}
            else if(expiry instanceof String){try{result.expires=Instant.parse((String)expiry).getEpochSecond();}catch(Exception ignored){}}
        }catch(JSONException ignored){}
    }
    public static void metadata(Result result,String title,String userinfo){
        if(title!=null){try{if(title.startsWith("base64:"))title=new String(Base64.decode(title.substring(7),Base64.DEFAULT),StandardCharsets.UTF_8);}catch(Exception e){title="";}title=title.replaceAll("[\\p{Cntrl}]","").trim();if(title.length()>200)title=title.substring(0,200);result.title=title;}
        if(userinfo==null)return;
        for(String part:userinfo.split(";")){String[] pair=part.trim().split("=",2);if(pair.length!=2)continue;try{long value=Long.parseLong(pair[1].trim());if(value<0)continue;switch(pair[0].trim()){case "upload":result.uploaded=value;break;case "download":result.downloaded=value;break;case "total":result.total=value;break;case "expire":result.expires=value>32000000000L?value/1000:value;break;}}catch(NumberFormatException ignored){}}
    }
    private static String read(InputStream in, long deadline) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
        while (true) {
            remainingTimeout(deadline);
            n = in.read(buffer);
            remainingTimeout(deadline);
            if (n == -1) break;
            if(out.size()+n>MAX_BODY) throw new DownloadProblem("Размер подписки больше 2 МБ");
            out.write(buffer,0,n);
        }
        return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
}
