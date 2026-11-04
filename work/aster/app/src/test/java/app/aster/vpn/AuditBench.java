package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Identical synthetic fixture for before/after header and display-JSON CPU measurements. */
public final class AuditBench extends Instrumentation {
    private String label="sample";
    public void onCreate(Bundle args){super.onCreate(args);if(args!=null)label=args.getString("label","sample");start();}
    static Subscription fixture()throws Exception{Subscription s=new Subscription();s.id="audit-fixture-personal";s.url="https://provider.example/sub/audit-fixture-personal";s.name="Click&Hide Ускоритель";s.refreshHours=0;s.followProvider=false;s.lastUpdated=1800000000000L;s.uploaded=1000000000L;s.downloaded=273400000000L;s.total=0;s.accountUpdated=System.currentTimeMillis();s.announce="Если подключение не работает — обновите подписку.\nУправление сроком и устройствами доступно в приложении.\nВсе данные в этом примере синтетические.";JSONObject data=new JSONObject().put("username","Fixture Account").put("registration",new JSONObject().put("kind","telegram").put("username","fixture_user"));JSONArray devices=new JSONArray(),plans=new JSONArray();for(int i=0;i<200;i++){devices.put(new JSONObject().put("name","Fixture device "+i).put("description","Synthetic cached account device information "+i).put("id","opaque-fixture-"+i));plans.put(new JSONObject().put("id",i).put("name","Fixture plan "+i).put("price","499").put("days",30).put("deviceLimit",5));}data.put("devices",devices).put("plans",plans);s.account=data.toString();return s;}
    @Override public void onStart(){Bundle out=new Bundle();ProfileStore store=new ProfileStore(getTargetContext());ProfileStore.State old=null;String selected=store.selected();AppSettings settings=AppSettings.load(getTargetContext());MainActivity activity=null;try{
        old=store.loadState();AppSettings test=new AppSettings();test.updateAuto=false;test.backgroundUpdates=false;test.memoryMonitor=false;test.accent="blue";test.save(getTargetContext());Subscription s=fixture();ProfileStore.State state=new ProfileStore.State();state.subscriptions.add(s);String[] names={"Германия / Основной","Германия / Альтернативный","Германия / Экспресс","Нидерланды / Основной","Нидерланды / Экспресс","Сервер 6","Сервер 7","Сервер 8"};for(int i=0;i<names.length;i++){Profile p=Profile.parse("anytls://fixture@127.0.0.1:9#Fixture-"+i).get(0);p.name=names[i];p.subscriptionId=s.id;state.profiles.add(p);}store.replaceState(state);store.select(state.profiles.get(0).id);
        activity=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();Thread.sleep(400);final MainActivity screen=activity;double[] height={0};runOnMainSync(()->{View header=UiReleaseTest.desc(screen.getWindow().getDecorView(),"Сводка подписки "+SubscriptionLabels.title(s));height[0]=header.getHeight()/screen.getResources().getDisplayMetrics().density;});
        for(int i=0;i<10;i++)SubscriptionLabels.detail(s);long[] samples=new long[5];for(int n=0;n<samples.length;n++){long start=Debug.threadCpuTimeNanos();for(int i=0;i<30;i++)SubscriptionLabels.detail(s);samples[n]=(Debug.threadCpuTimeNanos()-start)/1000;}Arrays.sort(samples);
        File folder=getTargetContext().getExternalFilesDir("qa-audit");folder.mkdirs();Bitmap image=getUiAutomation().takeScreenshot();try(OutputStream stream=new FileOutputStream(new File(folder,label+"-home.png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();JSONObject result=new JSONObject().put("label",label).put("headerHeightDp",height[0]).put("identity30CallsCpuUsMedian",samples[2]).put("cachedAccountBytes",s.account.length()).put("screenWidthDp",getTargetContext().getResources().getDisplayMetrics().widthPixels/getTargetContext().getResources().getDisplayMetrics().density);
        out.putString("stream","AUDIT_BENCH "+result+"\n");
    }catch(Throwable error){out.putString("stream","AUDIT_BENCH_FAILED "+error+"\n");}finally{if(activity!=null){MainActivity owner=activity;runOnMainSync(owner::finish);}try{if(old!=null)store.replaceState(old);store.select(selected);settings.save(getTargetContext());}catch(Exception ignored){}}finish(-1,out);}
}
