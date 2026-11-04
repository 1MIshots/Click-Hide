package app.aster.vpn;
import android.app.Service;
import android.content.Intent;
import android.os.*;
import io.nekohasekai.libbox.*;
import org.json.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

public final class HttpProbeService extends Service implements CommandServerHandler {
    private static final Handler idle=new Handler(Looper.getMainLooper());private static Runnable release;private static int instances;
    private final Set<SocksHttp.Cancellation> cancellations=ConcurrentHashMap.newKeySet();
    private volatile Messenger diagnostics;
    private final ExecutorService queue=Executors.newSingleThreadExecutor();private volatile boolean destroyed;
    private final Messenger requests=new Messenger(new Handler(Looper.getMainLooper(),message->{
        if(message.what!=1||message.replyTo==null )return false;if(destroyed){send(message.replyTo,3,"",0);return true;}Bundle data=new Bundle(message.getData());Messenger recipient=message.replyTo;
        queue.execute(()->{SocksHttp.Cancellation cancellation=new SocksHttp.Cancellation();cancellations.add(cancellation);if(destroyed)cancellation.cancel();Set<String> replied=new HashSet<>();List<Profile> profiles=new ArrayList<>();try{JSONArray list=new JSONArray(data.getString("profiles","[]"));if(list.length()>100)throw new IOException("Probe count");for(int i=0;i<list.length();i++)profiles.add(Profile.read(list.getJSONObject(i)));diagnostics=recipient;if(!destroyed)ProbeBatch.run(this,profiles,AppSettings.forProbe(new JSONObject(data.getString("settings"))),this,(id,value)->{replied.add(id);send(recipient,2,id,value);},cancellation);}catch(Exception ignored){}finally{diagnostics=null;cancellation.cancel();cancellations.remove(cancellation);for(Profile p:profiles)if(!replied.contains(p.id))send(recipient,2,p.id,-1);send(recipient,3,"",0);}});return true;
    }));
    private static void send(Messenger target,int what,String id,long latency){Message reply=Message.obtain(null,what);Bundle data=new Bundle();data.putString("id",id);data.putLong("latency",latency);reply.setData(data);try{target.send(reply);}catch(Exception ignored){}}
    @Override public void onCreate(){super.onCreate();instances++;if(release!=null){idle.removeCallbacks(release);release=null;}}
    @Override public IBinder onBind(Intent intent){return requests.getBinder();}
    @Override public boolean onUnbind(Intent intent){return false;}
    // A binding can be cancelled after process launch but before Service.onCreate. Arm
    // release from Application too; an actual service cancels it before handling work.
    static void releaseWhenIdle(){if(!AsterApplication.probeProcess||instances!=0)return;if(release!=null)idle.removeCallbacks(release);release=new Runnable(){public void run(){if(instances!=0||release!=this)return;release=null;android.os.Process.killProcess(android.os.Process.myPid());}};idle.postDelayed(release,1200);}
    @Override public void onDestroy(){destroyed=true;for(SocksHttp.Cancellation cancellation:cancellations)cancellation.cancel();queue.shutdownNow();instances--;releaseWhenIdle();super.onDestroy();}
    public int connectSSHAgent(){return -1;}public SystemProxyStatus getSystemProxyStatus(){return new SystemProxyStatus();}public void setSystemProxyEnabled(boolean enabled){}public void serviceReload(){}public void serviceStop(){}public void triggerNativeCrash()throws Exception{throw new IOException("Unavailable");}public void writeDebugMessage(String message){Messenger target=diagnostics;if(target==null)return;Message reply=Message.obtain(null,4);Bundle data=new Bundle();data.putString("detail",CoreLog.safe(null,message));reply.setData(data);try{target.send(reply);}catch(Exception ignored){}}
}
