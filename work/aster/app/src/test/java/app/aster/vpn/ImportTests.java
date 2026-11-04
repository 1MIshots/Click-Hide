package app.aster.vpn;
import android.content.*;
import android.graphics.Bitmap;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

final class ImportTests {
    private final List<String> checks=new ArrayList<>();private void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);checks.add("PASS "+label);}
    interface Action{void run()throws Exception;}private void rejects(Action action,String label)throws Exception{boolean blocked=false;try{action.run();}catch(Exception expected){blocked=true;}check(blocked,label);}
    static List<String> run(Context context)throws Exception{return new ImportTests().execute(context);}
    private List<String> execute(Context context)throws Exception{
        String url="https://EXAMPLE.com:443/sub/a8b77547-1193-4013-b19c-e7557a9aefc1?token=a%2Bb%26c";String encoded=android.net.Uri.encode(url);for(String value:Arrays.asList(url,"clickhide://import?url="+encoded,"clickhide://add/"+url,"clickhide://add/"+encoded,"happ://add/"+encoded,"incy://import?url="+encoded,"intent://import?url="+encoded+"#Intent;scheme=clickhide;package=app.aster.vpn;end"))check(ImportLink.parse(value).value.equals(url),"Import wrapper preserves the complete subscription URL: "+value.substring(0,Math.min(24,value.length())));
        rejects(()->ImportLink.parse("clickhide:opaque"),"Opaque deep link reports an error without crashing");rejects(()->ImportLink.parse("clickhide://erase?url="+encoded),"Unknown deep-link action is not executed");rejects(()->ImportLink.parse("intent://import#Intent;scheme=other;package=other;end"),"Foreign Android intent is rejected");rejects(()->ImportLink.parse("file:///data/private"),"QR cannot open a local file");rejects(()->ImportLink.parse("https://user:password@example.com/sub"),"Subscription credentials in authority are rejected");rejects(()->ImportLink.parse("happ://crypt/secret"),"Encrypted foreign app QR is rejected clearly");check(ImportLink.key("https://EXAMPLE.com:443/sub/id#label").equals(ImportLink.key("https://example.com/sub/id")),"Duplicate key normalizes host, default port and fragment");check(!ImportLink.key("https://example.com/sub/id?token=a").equals(ImportLink.key("https://example.com/sub/id?token=b")),"Different subscription tokens stay distinct");check(ImportLink.key("https://example.com/api/sub/a8b77547-1193-4013-b19c-e7557a9aefc1").equals(ImportLink.key("https://example.com/sub/a8b77547-1193-4013-b19c-e7557a9aefc1")),"Known sub/API representations of the same UUID are deduplicated");
        Bitmap qr=qr("clickhide://import?url="+encoded);try{check(QrDecoder.bitmap(qr).equals("clickhide://import?url="+encoded),"Offline QR image decode preserves encoded credentials");int w=qr.getWidth(),h=qr.getHeight();int[] pixels=new int[w*h];qr.getPixels(pixels,0,w,0,0,w,h);byte[] luma=new byte[w*h*3/2];for(int i=0;i<w*h;i++)luma[i]=(byte)(pixels[i]==android.graphics.Color.BLACK?0:255);check(QrDecoder.frame(luma,w,h).equals("clickhide://import?url="+encoded),"Camera NV21 luminance decoder reads the same QR payload");}finally{qr.recycle();}
        rejects(()->ImportLink.parse("clickhide://import?url="+encoded+"&url="+encoded),"Duplicate import query is rejected");
        rejects(()->ImportLink.parse("clickhide://import?url="+encoded+"&config="+encoded),"Conflicting import fields are rejected");
        rejects(()->ImportLink.parse("clickhide://other@import?url="+encoded),"Credentials in the wrapper authority are rejected");
        rejects(()->ImportLink.parse("intent://import?url="+encoded+"#Intent;other-scheme=clickhide;package=app.aster.vpn;end"),"Intent scheme field must match exactly");
        rejects(()->ImportLink.parse("intent://import?url="+encoded+"#Intent;scheme=clickhide;package=app.aster.vpn;package=other;end"),"Duplicate intent package field is rejected");
        String nestedUrl="HTTPS://example.com/sub/id?url=a%2Bb&token=c%26d";
        check(ImportLink.parse("clickhide://add/"+nestedUrl).value.equals(nestedUrl),
                "Legacy path wrappers preserve nested query names and escapes");
        ProfileStore store=new ProfileStore(context);ProfileStore.State before=store.loadState();String selected=store.selected();CountDownLatch release=new CountDownLatch(1);try{
            store.replaceState(new ProfileStore.State());Subscription sub=new Subscription();sub.url=url;sub.refreshHours=0;sub.followProvider=false;sub=store.addSubscription(sub);final Subscription managed=sub;rejects(()->{Subscription duplicate=new Subscription();duplicate.url="https://example.com/sub/a8b77547-1193-4013-b19c-e7557a9aefc1?token=a%2Bb%26c";store.addSubscription(duplicate);},"Equivalent URL cannot create another subscription");check(store.loadState().subscriptions.size()==1,"Duplicate attempt preserves the existing subscription");
            Profile p=Profile.parse("anytls://import-fixture@vpn.example:443#Original").get(0);store.completeSubscription(sub.id,sub.requestKey(),new SubscriptionClient.Result(Arrays.asList(p)),10);check(store.addCustom(Profile.parse("anytls://import-fixture@vpn.example:443#DifferentName"))==0,"A subscription server cannot be imported again as a custom duplicate");check(store.addCustom(Profile.parse("anytls://other-password@vpn.example:443#Other"))==1,"Different server credentials are still allowed");
            store.beginRefresh(sub.id,sub.requestKey(),"old",100);store.beginRefresh(sub.id,sub.requestKey(),"new",101);store.failRefresh(sub.id,sub.requestKey(),"old","Late failure",102);check(store.subscription(sub.id).lastError.isEmpty(),"Late failure cannot overwrite a newer refresh");check(!store.completeRefresh(sub.id,sub.requestKey(),"old",new SubscriptionClient.Result(Arrays.asList(p)),103),"Stale success cannot replace a newer request");check(store.completeRefresh(sub.id,sub.requestKey(),"new",new SubscriptionClient.Result(Arrays.asList(p)),104)&&store.subscription(sub.id).refreshToken.isEmpty(),"Current refresh commits its cache and clears pending state");
            store.recoverRefreshes();
            check(store.subscription(sub.id).lastUpdated == 104 && store.subscription(sub.id).lastAttempt == 104
                    && store.subscription(sub.id).lastError.isEmpty(), "Restart recovery preserves a completed refresh");
            AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1);SubscriptionRefresh.Fetcher fetch=(address,agent)->{calls.incrementAndGet();entered.countDown();if(!release.await(5,TimeUnit.SECONDS))throw new Exception("fixture timeout");return new SubscriptionClient.Result(Arrays.asList(p));};CompletableFuture<SubscriptionRefresh.Outcome> first=SubscriptionRefresh.start(context,managed,fetch);check(entered.await(2,TimeUnit.SECONDS),"Shared refresh starts its HTTP operation");CompletableFuture<SubscriptionRefresh.Outcome> second=SubscriptionRefresh.start(context,managed,fetch);check(first==second&&calls.get()==1,"Foreground and background callers join one download");release.countDown();check(first.get(5,TimeUnit.SECONDS).success&&!SubscriptionRefresh.running(sub.id),"Shared refresh completes without leaving the UI busy");
            store.beginRefresh(sub.id,sub.requestKey(),"interrupted",200);store.recoverRefreshes();check(store.subscription(sub.id).lastAttempt==0&&store.subscription(sub.id).refreshToken.isEmpty(),"Interrupted refresh becomes retryable after process restart");
            verifySupersededDownload(context, store, sub, p);
        }finally{release.countDown();store.replaceState(before);store.select(selected);}
        check(BugReport.compose(null, "fixture", false).getDataString().startsWith("mailto:clickhidevpn@gmail.com"),"Bug report remains an explicit email draft");return checks;
    }
    private void verifySupersededDownload(Context context, ProfileStore store, Subscription sub, Profile profile)
            throws Exception {
        Subscription other = new Subscription();
        other.url = "https://example.com/sub/other-fixture";
        other = store.addSubscription(other);
        CountDownLatch occupied = new CountDownLatch(2), unblock = new CountDownLatch(1);
        SubscriptionRefresh.Fetcher hold = (url, agent) -> {
            occupied.countDown();
            if (!unblock.await(5, TimeUnit.SECONDS)) throw new Exception("Fixture timeout");
            return new SubscriptionClient.Result(Arrays.asList(profile));
        };
        CompletableFuture<SubscriptionRefresh.Outcome> first = SubscriptionRefresh.start(context, sub, hold);
        CompletableFuture<SubscriptionRefresh.Outcome> second = SubscriptionRefresh.start(context, other, hold);
        try {
            check(occupied.await(3, TimeUnit.SECONDS), "Both download workers are occupied");
            Subscription edit = store.subscription(sub.id);
            edit.url = "https://example.com/sub/edited-fixture";
            edit = store.putSubscription(edit);
            AtomicInteger obsoleteCalls = new AtomicInteger();
            var obsolete = SubscriptionRefresh.start(context, edit, (url, agent) -> {
                obsoleteCalls.incrementAndGet();
                return new SubscriptionClient.Result(Arrays.asList(profile));
            });
            edit.url = sub.url;
            edit = store.putSubscription(edit);
            var latest = SubscriptionRefresh.start(context, edit,
                    (url, agent) -> new SubscriptionClient.Result(Arrays.asList(profile)));
            unblock.countDown();
            check(!obsolete.get(5, TimeUnit.SECONDS).success && obsoleteCalls.get() == 0
                    && !first.get(5, TimeUnit.SECONDS).success && latest.get(5, TimeUnit.SECONDS).success,
                    "A queued obsolete URL is never requested and only the latest refresh commits");
            second.get(5, TimeUnit.SECONDS);
        } finally {
            unblock.countDown();
        }
    }
    static Bitmap qr(String text)throws Exception{Map<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");BitMatrix matrix=new QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,600,600,hints);Bitmap bitmap=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888);int[] pixels=new int[600*600];for(int y=0;y<600;y++)for(int x=0;x<600;x++)pixels[y*600+x]=matrix.get(x,y)?android.graphics.Color.BLACK:android.graphics.Color.WHITE;bitmap.setPixels(pixels,0,600,0,0,600,600);return bitmap;}
}
