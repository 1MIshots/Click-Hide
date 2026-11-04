package app.aster.vpn;
import android.content.Context;
import go.Seq;
import io.nekohasekai.libbox.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** One isolated libbox core, bounded batches of three independent profile tests. */
final class ProbeBatch {
    static final int PARALLELISM=3;
    static final class Node {
        final Profile profile;final int port;final String user=UUID.randomUUID().toString(),password=UUID.randomUUID().toString();
        Sidecar sidecar;File directory;
        Node(Profile p,int port){profile=p;this.port=port;}
    }
    static void run(Context context,List<Profile> profiles,AppSettings settings,CommandServerHandler handler,BiConsumer<String,Long> result)throws Exception{run(context,profiles,settings,handler,result,new SocksHttp.Cancellation());}
    static void run(Context context,List<Profile> profiles,AppSettings settings,CommandServerHandler handler,BiConsumer<String,Long> result,SocksHttp.Cancellation cancellation)throws Exception{
        settings.validate();File root=new File(context.getNoBackupFilesDir(),"http-probe");if(!root.exists()&&!root.mkdirs())throw new IOException("Probe directory");Seq.setContext(context.getApplicationContext());SetupOptions setup=new SetupOptions();setup.setBasePath(root.getAbsolutePath());setup.setWorkingPath(root.getAbsolutePath());setup.setTempPath(root.getAbsolutePath());setup.setFixAndroidStack(true);setup.setLogMaxLines(0);try(ServerSocket free=new ServerSocket(0)){setup.setCommandServerListenPort(free.getLocalPort());}setup.setCommandServerSecret(UUID.randomUUID().toString());Libbox.setup(setup);
        ExecutorService workers=Executors.newFixedThreadPool(PARALLELISM);List<Node> allocated=new ArrayList<>();CommandServer core=new CommandServer(handler,new ProbePlatform(context));
        try{core.start();for(int offset=0;offset<profiles.size()&&!Thread.currentThread().isInterrupted();offset+=PARALLELISM){
            List<Node> nodes=new ArrayList<>();List<Future<Boolean>> prepared=new ArrayList<>();
            try{for(Profile profile:profiles.subList(offset,Math.min(profiles.size(),offset+PARALLELISM))){int port;try(ServerSocket free=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=free.getLocalPort();}Node node=new Node(profile,port);nodes.add(node);allocated.add(node);prepared.add(workers.submit(()->{try{profile.validate();if(profile.protocol.equals("xray")||profile.protocol.equals("mieru")){node.directory=new File(root,UUID.randomUUID().toString());if(!node.directory.mkdir())throw new IOException("Probe directory");node.sidecar=new Sidecar(context,node.directory);cancellation.track(node.sidecar);node.sidecar.start(profile,settings);}if(Thread.currentThread().isInterrupted()){if(node.sidecar!=null)node.sidecar.close();return false;}return true;}catch(Exception failed){if(node.sidecar!=null)node.sidecar.close();return false;}}));}
                List<Node> ready=new ArrayList<>();for(int i=0;i<nodes.size();i++){if(prepared.get(i).get()){try{Libbox.checkConfig(ConfigBuilder.probes(Collections.singletonList(nodes.get(i)),settings,ProbePlatform.bootstrap(context,settings.bootstrapDns)));ready.add(nodes.get(i));}catch(Exception invalid){result.accept(nodes.get(i).profile.id,-1L);}}else result.accept(nodes.get(i).profile.id,-1L);}if(ready.isEmpty())continue;
                String config=ConfigBuilder.probes(ready,settings,ProbePlatform.bootstrap(context,settings.bootstrapDns));Libbox.checkConfig(config);core.startOrReloadService(config,new OverrideOptions());CompletionService<NodeResult> completed=new ExecutorCompletionService<>(workers);
                for(Node node:ready)completed.submit(()->{long value=-1;try{value=SocksHttp.measure(node.port,node.user,node.password,settings.pingUrl,settings.proxyPingTimeout,settings.pingRounds,cancellation,(javax.net.ssl.SSLSocketFactory)javax.net.ssl.SSLSocketFactory.getDefault(),settings.pingMethod.equals("head")?"HEAD":"GET");if(value<0)handler.writeDebugMessage(node.profile.description()+" · "+CoreLog.safe(node.profile,SocksHttp.lastFailure()));}catch(Exception ignored){}return new NodeResult(node.profile.id,value);});
                for(int i=0;i<ready.size();i++){NodeResult value=completed.take().get();result.accept(value.id,value.latency);}
            }catch(Exception failure){cancellation.cancel();workers.shutdownNow();throw failure;}finally{for(Future<?> startup:prepared)startup.cancel(true);try{core.closeService();}catch(Exception ignored){}for(Node node:nodes){if(node.sidecar!=null){node.sidecar.close();cancellation.release(node.sidecar);}if(node.directory!=null)node.directory.delete();}}
        }}finally{cancellation.cancel();workers.shutdownNow();try{core.closeService();}catch(Exception ignored){}core.close();workers.shutdownNow();boolean interrupted=Thread.interrupted();for(;;){try{if(workers.awaitTermination(1,TimeUnit.SECONDS))break;}catch(InterruptedException cancelled){interrupted=true;}}for(Node node:allocated){if(node.sidecar!=null){node.sidecar.close();cancellation.release(node.sidecar);}if(node.directory!=null)node.directory.delete();}if(interrupted)Thread.currentThread().interrupt();}
    }
    private static final class NodeResult {final String id;final long latency;NodeResult(String id,long value){this.id=id;latency=value;}}
}
