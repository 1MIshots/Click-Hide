package app.aster.vpn;
import java.net.*;
import java.util.*;
import org.json.*;

/** TCP reachability of the server endpoint, without claiming a full proxy handshake. */
public final class LatencyProbe {
    static int port(Profile p){try{if(p.protocol.equals("xray")){JSONObject s=p.config.getJSONObject("settings");JSONArray a=s.optJSONArray("vnext");if(a==null)a=s.getJSONArray("servers");return a.getJSONObject(0).getInt("port");}if(p.config.has("server_port"))return p.config.getInt("server_port");if(p.config.has("server_ports"))return Integer.parseInt(p.config.getJSONArray("server_ports").getString(0).split(":")[0]);if(p.protocol.equals("mieru")){JSONObject binding=p.config.getJSONArray("profiles").getJSONObject(0).getJSONArray("servers").getJSONObject(0).getJSONArray("portBindings").getJSONObject(0);if(binding.has("port"))return binding.getInt("port");return Integer.parseInt(binding.getString("portRange").split("-")[0]);}}catch(Exception ignored){}return 0;}
    interface SocketOpener{Socket open()throws java.io.IOException;}
    static long tcp(String host,int port,int timeout,int rounds){return tcp(host,port,timeout,rounds,new SocksHttp.Cancellation(),Socket::new);}
    static long tcp(String host,int port,int timeout,int rounds,SocksHttp.Cancellation cancellation,SocketOpener opener){if(port<1||port>65535)return -1;List<Long> samples=new ArrayList<>();for(int i=0;i<rounds&&!Thread.currentThread().isInterrupted();i++){Socket socket=null;try{socket=opener.open();cancellation.track(socket);InetSocketAddress remote=new InetSocketAddress(host,port);if(Thread.currentThread().isInterrupted())break;long start=System.nanoTime();socket.connect(remote,timeout);samples.add(Math.max(1,(System.nanoTime()-start)/1000000));}catch(Exception ignored){}finally{if(socket!=null){cancellation.release(socket);try{socket.close();}catch(Exception ignored){}}}}if(samples.isEmpty())return -1;Collections.sort(samples);return samples.get(samples.size()/2);}
    static long measure(Profile p,AppSettings settings,SocksHttp.Cancellation cancellation){return tcp(p.host,port(p),settings.pingTimeout,settings.pingRounds,cancellation,Socket::new);}
    public static long measure(Profile p,AppSettings settings){return tcp(p.host,port(p),settings.pingTimeout,settings.pingRounds);}
    static boolean usesHttp(Profile p,AppSettings settings){if(settings.pingMethod.equals("http")||settings.pingMethod.equals("head")||p.protocol.equals("tuic")||p.protocol.equals("hysteria2")||p.protocol.equals("naive")&&p.config.optBoolean("quic"))return true;if(p.protocol.equals("mieru"))try{JSONArray bindings=p.config.getJSONArray("profiles").getJSONObject(0).getJSONArray("servers").getJSONObject(0).getJSONArray("portBindings");boolean udp=false;for(int i=0;i<bindings.length();i++){String protocol=bindings.getJSONObject(i).optString("protocol");if(protocol.equalsIgnoreCase("TCP"))return false;if(protocol.equalsIgnoreCase("UDP"))udp=true;}return udp;}catch(Exception ignored){}return false;}
    public static long measure(android.content.Context context,Profile p,AppSettings settings){return usesHttp(p,settings)?HttpProbeClient.measure(context,p,settings):measure(p,settings);}
}
