package app.aster.vpn;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.*;

/** Time to HTTP headers after establishing the SOCKS and TLS session. */
final class SocksHttp {
    private static final ThreadLocal<String> failure=new ThreadLocal<>();
    static String lastFailure(){String value=failure.get();failure.remove();return value==null?"HTTP-ответ не получен":value;}
    static final class Cancellation {
        private final Set<Socket> sockets=new HashSet<>();private final Set<Sidecar> sidecars=new HashSet<>();private boolean cancelled;
        synchronized void track(Socket socket)throws IOException{if(cancelled){socket.close();throw new InterruptedIOException();}sockets.add(socket);}
        synchronized void track(Sidecar sidecar)throws IOException{if(cancelled){sidecar.abort();throw new InterruptedIOException();}sidecars.add(sidecar);}
        synchronized void release(Sidecar sidecar){sidecars.remove(sidecar);}
        synchronized void release(Socket socket){sockets.remove(socket);}
        synchronized void cancel(){cancelled=true;for(Socket socket:sockets)try{socket.close();}catch(IOException ignored){}sockets.clear();for(Sidecar sidecar:sidecars)sidecar.abort();sidecars.clear();}
    }

    static final int SETUP_TIMEOUT=12000;
    static long get(int port,String user,String password,String target,int timeout)throws Exception{
        try(Session session=new Session(port,user,password,target,Math.max(SETUP_TIMEOUT,timeout))){return session.get(timeout);}
    }
    static long measure(int port,String user,String password,String target,int timeout,int rounds)throws Exception{return measure(port,user,password,target,timeout,rounds,null);}
    static long measure(int port,String user,String password,String target,int timeout,int rounds,Cancellation cancellation)throws Exception{
        return measure(port,user,password,target,timeout,rounds,cancellation,(SSLSocketFactory)SSLSocketFactory.getDefault());
    }
    static long measure(int port,String user,String password,String target,int timeout,int rounds,Cancellation cancellation,SSLSocketFactory factory)throws Exception{
        return measure(port,user,password,target,timeout,rounds,cancellation,factory,"GET");
    }
    static long measure(int port,String user,String password,String target,int timeout,int rounds,Cancellation cancellation,SSLSocketFactory factory,String method)throws Exception{
        if(!method.equals("GET")&&!method.equals("HEAD"))throw new IOException("HTTP method");
        failure.remove();
        List<Long> samples=new ArrayList<>();
        for(int i=0;i<rounds&&!Thread.currentThread().isInterrupted();i++){
            long started=System.nanoTime();
            try(Session session=new Session(port,user,password,target,timeout,factory,cancellation)){
                samples.add(session.request(method,remaining(started,timeout)));
            }catch(Exception failed){failure.set(CoreLog.safe(null,failed.getClass().getSimpleName()+": "+String.valueOf(failed.getMessage())));}
        }
        if(samples.isEmpty())return -1;Collections.sort(samples);return samples.get(samples.size()/2);
    }
    static boolean authenticate(DataInputStream in, OutputStream out, String user, String password) throws IOException {
        byte[] username = user.getBytes(StandardCharsets.UTF_8);
        byte[] secret = password.getBytes(StandardCharsets.UTF_8);
        if (username.length == 0 || username.length > 255 || secret.length == 0 || secret.length > 255) {
            throw new IOException("SOCKS credentials");
        }
        out.write(new byte[]{5, 1, 2});
        out.flush();
        if (in.readUnsignedByte() != 5 || in.readUnsignedByte() != 2) throw new IOException("SOCKS method");
        out.write(1);
        out.write(username.length);
        out.write(username);
        out.write(secret.length);
        out.write(secret);
        out.flush();
        if (in.readUnsignedByte() != 1) throw new IOException("SOCKS authentication version");
        return in.readUnsignedByte() == 0;
    }

    static final class Session implements Closeable {
        private Socket socket,tracked;private Cancellation cancellation;private final URL url;private final String host;final boolean secure;
        private InputStream input;private OutputStream output;
        Session(int port,String user,String password,String target,int setupTimeout)throws Exception{this(port,user,password,target,setupTimeout,(SSLSocketFactory)SSLSocketFactory.getDefault());}
        Session(int port,String user,String password,String target,int setupTimeout,SSLSocketFactory tlsFactory)throws Exception{this(port,user,password,target,setupTimeout,tlsFactory,null);}
        Session(int port,String user,String password,String target,int setupTimeout,SSLSocketFactory tlsFactory,Cancellation cancellation)throws Exception{
            this.cancellation=cancellation;
            url=NetworkRules.webUrl(target,false);String name=url.getHost();host=name.startsWith("[")&&name.endsWith("]")?name.substring(1,name.length()-1):name;secure=url.getProtocol().equals("https");int remotePort=url.getPort()<0?url.getDefaultPort():url.getPort();long start=System.nanoTime();Socket raw=new Socket();socket=raw;tracked=raw;
            try{if(cancellation!=null)cancellation.track(raw);raw.connect(new InetSocketAddress("127.0.0.1",port),setupTimeout);raw.setSoTimeout(remaining(start,setupTimeout));DataInputStream in=new DataInputStream(raw.getInputStream());OutputStream out=raw.getOutputStream();if(!authenticate(in,out,user,password))throw new IOException("SOCKS authentication");
                byte[] address=host.contains(":")?InetAddress.getByName(host).getAddress():IDN.toASCII(host).getBytes(StandardCharsets.US_ASCII);if(address.length>255)throw new IOException("Host length");out.write(new byte[]{5,1,0,(byte)(host.contains(":")?4:3)});if(!host.contains(":"))out.write(address.length);out.write(address);out.write(remotePort>>8);out.write(remotePort&255);out.flush();int version=in.readUnsignedByte(),status=in.readUnsignedByte();in.readUnsignedByte();int type=in.readUnsignedByte();if(version!=5||status!=0)throw new IOException("SOCKS connection");int size=type==1?4:type==4?16:type==3?in.readUnsignedByte():-1;if(size<0)throw new IOException("SOCKS address");in.readFully(new byte[size+2]);
                if(secure){SSLSocket tls=(SSLSocket)tlsFactory.createSocket(raw,host,remotePort,true);socket=tls;SSLParameters parameters=tls.getSSLParameters();parameters.setEndpointIdentificationAlgorithm("HTTPS");tls.setSSLParameters(parameters);tls.setSoTimeout(remaining(start,setupTimeout));tls.startHandshake();}
                input=new BufferedInputStream(socket.getInputStream());output=socket.getOutputStream();
            }catch(Exception failure){close();throw failure;}
        }
        long get(int timeout)throws Exception{return request("GET",timeout);}
        long request(String method,int timeout)throws Exception{
            if(!method.equals("GET")&&!method.equals("HEAD"))throw new IOException("HTTP method");
            long start=System.nanoTime();socket.setSoTimeout(timeout);String authority=host.contains(":")?"["+host+"]":IDN.toASCII(host);int port=url.getPort()<0?url.getDefaultPort():url.getPort();if(port!=url.getDefaultPort())authority+=":"+port;String path=url.getFile().isEmpty()?"/":url.getFile();
            output.write((method+" "+path+" HTTP/1.1\r\nHost: "+authority+"\r\nUser-Agent: "+SubscriptionClient.USER_AGENT+"\r\nAccept: */*\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));output.flush();String status=line(start,timeout,1024);long elapsed=(System.nanoTime()-start)/1000000;
            if(!status.matches("HTTP/1\\.[01] [23][0-9]{2}(?: .*)?"))throw new IOException("HTTP response");
            return Math.max(1,elapsed);
        }
        private String line(long start,int timeout,int maximum)throws Exception{ByteArrayOutputStream line=new ByteArrayOutputStream();int b;while(true){socket.setSoTimeout(remaining(start,timeout));b=input.read();if(b<0)throw new EOFException();if(b=='\n')break;if(line.size()>=maximum)throw new IOException("HTTP line size");if(b!='\r')line.write(b);}return line.toString("US-ASCII");}
        public void close(){if(socket!=null)try{socket.close();}catch(Exception ignored){}if(cancellation!=null)cancellation.release(tracked);}
    }
    private static int remaining(long start,int timeout)throws SocketTimeoutException{int left=timeout-(int)((System.nanoTime()-start)/1000000);if(left<=0)throw new SocketTimeoutException();return left;}
}
