package app.aster.vpn;

import android.content.Context;
import android.util.Base64;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.*;
import org.json.*;

/** Exercises the real HTTPS request code with deterministic response connections. */
final class SubscriptionTransportTests {
    private final List<String> checks=new ArrayList<>();
    private void check(boolean ok,String name)throws Exception{if(!ok)throw new Exception(name);checks.add("PASS "+name);}
    private static String encoded(String value){return "base64:"+Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);}
    private static final String LINK="anytls://fixture@vpn.example:443#Fixture";
    private static final class Response extends HttpsURLConnection {
        final String body;final int status;final Map<String,String> headers=new HashMap<>();
        int bodyReads;
        Response(String url,int status,String body)throws Exception{super(new URL(url));this.status=status;this.body=body;}
        Response header(String key,String value){headers.put(key.toLowerCase(Locale.ROOT),value);return this;}
        public int getResponseCode(){return status;}
        public String getHeaderField(String key){return headers.get(key.toLowerCase(Locale.ROOT));}
        public InputStream getInputStream(){bodyReads++;return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));}
        public long getContentLengthLong(){String length=getHeaderField("Content-Length");return length==null?-1:Long.parseLong(length);}
        public void disconnect(){}public boolean usingProxy(){return false;}public void connect(){}
        public String getCipherSuite(){return "TEST";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
    }
    private static final class Queue implements SubscriptionClient.ConnectionFactory {
        final List<Response> responses;int calls=0;
        Queue(Response...rs){responses=Arrays.asList(rs);}
        public HttpsURLConnection open(URL url,Proxy proxy)throws IOException{if(calls>=responses.size())throw new IOException("Unexpected request");Response response=responses.get(calls++);if(!response.getURL().toString().equals(url.toString()))throw new IOException("Unexpected endpoint");return response;}
    }
    static List<String> run(Context context)throws Exception{return new SubscriptionTransportTests().runChecks(context);}
    private List<String> runChecks(Context context)throws Exception{
        ClientIdentity identity=ClientIdentity.initialize(context);
        check(identity.hwid.matches("[a-zA-Z0-9=-]{10,64}")&&identity.hwid.equals(context.getSharedPreferences("aster.device",0).getString("installationId","")),"HWID is a persisted valid installation ID");
        check(ClientIdentity.initialize(context).hwid.equals(identity.hwid),"Repeated initialization retains HWID");
        check(ClientIdentity.header("Phone\r\nInjected: yes\u0001").equals("PhoneInjected: yes"),"Device metadata cannot inject HTTP headers");
        android.content.SharedPreferences identityFixture=context.getSharedPreferences("qa.identity",0);
        try{
            String legacy="db14e243-d62f-4945-85ec-d7b2455061d4";identityFixture.edit().clear().putString("installationId",legacy).commit();
            check(ClientIdentity.loadOrCreate(identityFixture,"0123456789abcdef").equals(legacy),"Upgrade preserves a registered legacy random HWID");
            identityFixture.edit().clear().commit();String stable=ClientIdentity.loadOrCreate(identityFixture,"0123456789abcdef");identityFixture.edit().clear().commit();
            check(ClientIdentity.loadOrCreate(identityFixture,"0123456789ABCDEF").equals(stable),"New HWID is stable after clearing stored identity with the same app-scoped Android ID");
            identityFixture.edit().clear().commit();check(!ClientIdentity.loadOrCreate(identityFixture,"fedcba9876543210").equals(stable),"A different app-scoped Android identity produces a different HWID");
            identityFixture.edit().clear().commit();String fallback=ClientIdentity.loadOrCreate(identityFixture,null);check(fallback.matches("[a-f0-9-]{36}")&&ClientIdentity.loadOrCreate(identityFixture,null).equals(fallback),"Missing Android ID uses a persisted valid fallback");
        }finally{context.deleteSharedPreferences("qa.identity");}
        String url="https://provider.example/sub/fixture";
        Response direct=new Response(url,200,LINK);SubscriptionClient.fetchResult(url,"",null,identity,new Queue(direct));
        check(SubscriptionClient.USER_AGENT.equals(direct.getRequestProperty("User-Agent"))&&"ClickHide".equals(direct.getRequestProperty("x-client")),"HTTPS request sends the genuine ClickHide User-Agent");
        check(identity.hwid.equals(direct.getRequestProperty("x-hwid"))&&"Android".equals(direct.getRequestProperty("x-device-os"))&&identity.model.equals(direct.getRequestProperty("x-device-model"))&&identity.osVersion.equals(direct.getRequestProperty("x-ver-os")),"HTTPS request transmits HWID, model and Android version");
        Response custom=new Response(url,200,LINK);SubscriptionClient.fetchResult(url,"ProviderClient/1.0",null,identity,new Queue(custom));
        check(SubscriptionClient.USER_AGENT.equals(custom.getRequestProperty("User-Agent"))&&identity.hwid.equals(custom.getRequestProperty("x-hwid")),"Legacy User-Agent override is ignored and installation HWID is retained");
        String announcement="Обновите подписку\nПоддержка доступна в кабинете";
        String notice="vless://a8b77547-1193-4013-b19c-e7557a9aefc1@notice.example:1?security=none&type=tcp#"+android.net.Uri.encode("Приложение не поддерживается");
        Response original=new Response(url,200,notice).header("profile-title",encoded("Моя подписка")).header("announce",encoded(announcement)).header("profile-web-page-url","https://provider.example/account").header("support-url","https://t.me/example").header("profile-update-interval","1");
        Response api=new Response("https://provider.example/api/sub/fixture",200,new JSONObject().put("links",new JSONArray().put(LINK)).toString());
        SubscriptionClient.Result fallback=SubscriptionClient.fetchResult(url,"",null,identity,new Queue(original,api));
        check(fallback.usedMetadataApi&&identity.hwid.equals(api.getRequestProperty("x-hwid"))&&identity.hwid.equals(original.getRequestProperty("x-hwid")),"Original subscription and JSON API receive the same HWID");
        check(fallback.title.equals("Моя подписка")&&fallback.announce.equals(announcement)&&fallback.webUrl.equals("https://provider.example/account")&&fallback.supportUrl.equals("https://t.me/example"),"JSON fallback retains announcement, title and provider links from the original response");
        check(fallback.refreshHours==1,"JSON fallback preserves the provider one-hour HTTP update interval");
        String same="https://provider.example/final";Response redirect=new Response(url,302,"").header("location",same),redirected=new Response(same,200,LINK);
        SubscriptionClient.fetchResult(url,"",null,identity,new Queue(redirect,redirected));
        check(identity.hwid.equals(redirected.getRequestProperty("x-hwid")),"Same-origin HTTPS redirect retains HWID");
        String other="https://other.example/final";Response cross=new Response(url,302,"").header("location",other),crossed=new Response(other,200,LINK);
        SubscriptionClient.fetchResult(url,"",null,identity,new Queue(cross,crossed));
        check(crossed.getRequestProperty("x-hwid")==null&&crossed.getRequestProperty("x-device-model")==null,"Cross-origin redirect does not disclose device identity");
        Response returned = new Response(same, 200, LINK);
        SubscriptionClient.fetchResult(url, "", null, identity, new Queue(
                new Response(url, 302, "").header("location", other),
                new Response(other, 307, "").header("location", same), returned));
        check(returned.getRequestProperty("x-hwid") == null, "Redirect returning to the original origin stays anonymous");
        Response oversized = new Response(url, 200, LINK).header("Content-Length", "2097153");
        check(problem(url, identity, new Queue(oversized)).contains("2 МБ") && oversized.bodyReads == 0,
                "Oversized declared subscription is rejected before reading its body");
        Response streamed = new Response(url, 200, "x".repeat(2097153));
        check(problem(url, identity, new Queue(streamed)).contains("2 МБ") && streamed.bodyReads == 1,
                "Oversized streamed subscription is rejected without a length header");
        check(problem(url, identity, new Queue(new Response(url, 304, ""))).contains("HTTP 304"),
                "HTTP 304 is not treated as a redirect");
        check(problem(url, identity, (target, proxy) -> { throw new UnknownHostException(target.toString()); })
                .equals("Не удалось определить адрес сервера подписки"), "Opening failure hides the private subscription URL");
        Queue interrupted = new Queue(new Response(url, 200, LINK));
        Thread.currentThread().interrupt();
        try {
            check(problem(url, identity, interrupted).contains("прервана") && interrupted.calls == 0,
                    "Interrupted subscription refresh does not open a connection");
        } finally { Thread.interrupted(); }
        Queue limit=new Queue(new Response(url,200,notice).header("x-hwid-max-devices-reached","true"));boolean blocked=false;try{SubscriptionClient.fetchResult(url,"",null,identity,limit);}catch(SubscriptionClient.DownloadProblem expected){blocked=expected.getMessage().contains("лимит устройств");}
        check(blocked&&limit.calls==1,"Device-limit response stops import before API fallback");
        String limitBody=Base64.encodeToString(("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@notice.example:1?security=none&type=tcp#"+android.net.Uri.encode("🇦🇱 Превышен лимит устройств")+"\n"+"vless://a8b77547-1193-4013-b19c-e7557a9aefc1@notice.example:1?security=none&type=tcp#"+android.net.Uri.encode("🇦🇱 Увеличьте или удалите 👇🏻")).getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);
        Queue bodyLimit=new Queue(new Response(url,200,limitBody),new Response("https://provider.example/api/sub/fixture",200,new JSONObject().put("links",new JSONArray().put(LINK)).toString()));blocked=false;try{SubscriptionClient.fetchResult(url,"",null,identity,bodyLimit);}catch(Profile.SubscriptionAccessException expected){blocked=expected.getMessage().contains("лимит устройств");}check(blocked&&bodyLimit.calls==1,"Body-only device limit is explicit and never falls through to a metadata API");
        String englishLimit="vless://a8b77547-1193-4013-b19c-e7557a9aefc1@notice.example:1?security=none&type=tcp#Device%20limit%20exceeded";blocked=false;try{Profile.parseSubscription(englishLimit);}catch(Profile.SubscriptionAccessException expected){blocked=true;}check(blocked,"English provider device-limit placeholder is recognized");
        check(Profile.parseSubscription("anytls://fixture@vpn.example:443#Device%20limit%20exceeded").profiles.size()==1,"A real server name cannot be mistaken for a device-limit placeholder");
        Queue missing=new Queue(new Response(url,200,notice).header("x-hwid-not-supported","true"));blocked=false;try{SubscriptionClient.fetchResult(url,"",null,identity,missing);}catch(SubscriptionClient.DownloadProblem expected){blocked=expected.getMessage().contains("HWID");}
        check(blocked&&missing.calls==1,"Provider missing-HWID response is reported clearly");
        SubscriptionClient.Result body=new SubscriptionClient.Result(new ArrayList<>());
        String text="#profile-title: "+encoded("Название")+"\n#announce: "+encoded(announcement)+"\n#support-url: https://t.me/example\n"+LINK;
        SubscriptionClient.bodyMetadata(body,Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP));
        check(body.title.equals("Название")&&body.announce.equals(announcement)&&body.supportUrl.equals("https://t.me/example"),"Base64 body metadata preserves multiline announcements and links");
        SubscriptionClient.Result json=new SubscriptionClient.Result(new ArrayList<>());SubscriptionClient.bodyMetadata(json,new JSONObject().put("links",new JSONArray().put(LINK)).put("headers",new JSONObject().put("Announce",encoded(announcement))).toString());
        check(json.announce.equals(announcement),"JSON metadata recognizes case-insensitive announce headers");
        check(SubscriptionClient.safeWebUrl("javascript:alert(1)").isEmpty()&&SubscriptionClient.safeWebUrl("https://user:pass@example.com").isEmpty(),"Provider actions require safe HTTPS links");
        check(SubscriptionClient.message(encoded(announcement),4096).equals(announcement)&&SubscriptionClient.message("A\u0000B",4096).equals("AB")&&SubscriptionClient.message("abc",2).equals("ab"),"Announcement decoding, control cleanup and length limit");
        check(MainActivity.duration(0).equals("00:00:00")&&MainActivity.duration(3661).equals("01:01:01")&&MainActivity.duration(360001).equals("100:00:01"),"Connection duration formats hours, minutes and seconds without wrapping");
        ProfileStore store=new ProfileStore(context);ProfileStore.State before=store.loadState();String selected=store.selected();try{
            store.replaceState(new ProfileStore.State());Subscription sub=new Subscription();sub.url=url;sub.customNote="Моя заметка";sub=store.putSubscription(sub);store.completeSubscription(sub.id,sub.requestKey(),fallback,1234);
            Subscription saved=store.subscription(sub.id);check(saved.announce.equals(announcement)&&saved.customNote.equals("Моя заметка")&&saved.webUrl.equals(fallback.webUrl)&&saved.supportUrl.equals(fallback.supportUrl),"Encrypted subscription stores provider announcement, custom note and links");
            saved.name="Новое название";store.putSubscription(saved);store.failSubscription(saved.id,saved.requestKey(),"Offline",1300);
            check(store.subscription(saved.id).announce.equals(announcement)&&store.subscription(saved.id).customNote.equals("Моя заметка"),"Settings edits and failed refresh preserve subscription text");
        }finally{store.replaceState(before);store.select(selected);}
        return checks;
    }
    private static String problem(String url, ClientIdentity identity, SubscriptionClient.ConnectionFactory factory)
            throws Exception {
        try { SubscriptionClient.fetchResult(url, "", null, identity, factory); }
        catch (SubscriptionClient.DownloadProblem failure) { return failure.getMessage(); }
        throw new Exception("Expected subscription transport failure");
    }
}
