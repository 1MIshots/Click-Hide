package app.aster.vpn;
import android.content.*;
import android.os.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

final class HttpProbeClient {
    private static final Set<Thread> requests=ConcurrentHashMap.newKeySet();
    static void cancelAll(){for(Thread thread:requests)thread.interrupt();}
    static long measure(Context context,Profile profile,AppSettings settings){final long[] value={-1};measureMany(context,Arrays.asList(profile),settings,(id,result)->value[0]=result);return value[0];}
    static void measureMany(Context context,List<Profile> profiles,AppSettings settings,BiConsumer<String,Long> callback){
        List<Profile> chunk=new ArrayList<>();int size=0;for(Profile profile:profiles){if(Thread.currentThread().isInterrupted())return;int length;try{length=profile.json().toString().length();}catch(Exception invalid){callback.accept(profile.id,-1L);continue;}if(length>128000){callback.accept(profile.id,-1L);continue;}if(!chunk.isEmpty()&&(size+length>128000||chunk.size()>=100)){request(context,chunk,settings,callback);chunk=new ArrayList<>();size=0;}chunk.add(profile);size+=length;}if(!chunk.isEmpty()&&!Thread.currentThread().isInterrupted())request(context,chunk,settings,callback);
    }
    private static void request(Context context,List<Profile> profiles,AppSettings settings,BiConsumer<String,Long> callback){
        if(IdleShutdown.suspended(context))return;Thread owner=Thread.currentThread();requests.add(owner);
        CountDownLatch connected=new CountDownLatch(1),finished=new CountDownLatch(1);Messenger[] remote={null};Set<String> received=ConcurrentHashMap.newKeySet();HandlerThread replies=new HandlerThread("http-probe-reply");replies.start();Messenger reply=new Messenger(new Handler(replies.getLooper(),message->{if(message.what==2){String id=message.getData().getString("id","");if(received.add(id))callback.accept(id,message.getData().getLong("latency",-1));}if(message.what==4)TunnelService.log("Пинг via Proxy "+(settings.pingMethod.equals("head")?"HEAD":"GET")+": "+CoreLog.safe(null,message.getData().getString("detail","")));if(message.what==3)finished.countDown();return true;}));
        ServiceConnection connection=new ServiceConnection(){public void onServiceConnected(ComponentName name,IBinder binder){remote[0]=new Messenger(binder);connected.countDown();}public void onServiceDisconnected(ComponentName name){connected.countDown();finished.countDown();}public void onBindingDied(ComponentName name){onServiceDisconnected(name);}public void onNullBinding(ComponentName name){onServiceDisconnected(name);}};boolean bound=false;
        try{bound=context.bindService(new Intent(context,HttpProbeService.class),connection,Context.BIND_AUTO_CREATE);if(!bound||!connected.await(15,TimeUnit.SECONDS)||remote[0]==null)return;JSONArray list=new JSONArray();for(Profile profile:profiles)list.put(profile.json());Message request=Message.obtain(null,1);request.replyTo=reply;Bundle data=new Bundle();data.putString("profiles",list.toString());data.putString("settings",settings.json().toString());request.setData(data);remote[0].send(request);int batches=(profiles.size()+ProbeBatch.PARALLELISM-1)/ProbeBatch.PARALLELISM;long timeout=Math.max(180000,15000L+batches*(30000L+settings.pingRounds*(SocksHttp.SETUP_TIMEOUT+2L*settings.proxyPingTimeout)));finished.await(timeout,TimeUnit.MILLISECONDS);}
        catch(Exception failure){if(failure instanceof InterruptedException)Thread.currentThread().interrupt();}finally{requests.remove(owner);if(bound)try{context.unbindService(connection);}catch(Exception ignored){}replies.quitSafely();for(Profile profile:profiles)if(received.add(profile.id))callback.accept(profile.id,-1L);}
    }
}
