package app.aster.vpn;

import android.content.Context;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.*;

/** Optional network regression check using a server explicitly supplied at test runtime. */
final class SubscriptionRouteProbe {
    static SubscriptionClient.Result fetch(Context context,String serverLink,String url)throws Exception{
        Profile profile=Profile.parse(serverLink).get(0);if(!profile.protocol.equals("xray"))throw new Exception("This test expects a VLESS/Trojan server");
        Sidecar sidecar=new Sidecar(context);String phase="start";
        try{
            sidecar.start(profile);URL target=new URL(url);if(!target.getProtocol().equals("https"))throw new IOException("HTTPS required");
            String host=target.getHost();int port=target.getPort()<0?443:target.getPort();
            try(Socket socket=new Socket()){
                socket.connect(new InetSocketAddress("127.0.0.1",sidecar.port),8000);socket.setSoTimeout(15000);DataInputStream in=new DataInputStream(socket.getInputStream());OutputStream out=socket.getOutputStream();
                phase="socks-auth";out.write(new byte[]{5,1,2});out.flush();if(in.readUnsignedByte()!=5||in.readUnsignedByte()!=2)throw new IOException("SOCKS auth method");
                byte[] user=sidecar.username.getBytes(StandardCharsets.UTF_8),pass=sidecar.password.getBytes(StandardCharsets.UTF_8);out.write(1);out.write(user.length);out.write(user);out.write(pass.length);out.write(pass);out.flush();if(in.readUnsignedByte()!=1||in.readUnsignedByte()!=0)throw new IOException("SOCKS auth result");
                phase="connect";byte[] domain=IDN.toASCII(host).getBytes(StandardCharsets.US_ASCII);out.write(new byte[]{5,1,0,3,(byte)domain.length});out.write(domain);out.write(port>>8);out.write(port&255);out.flush();
                int version=in.readUnsignedByte(),status=in.readUnsignedByte();in.readUnsignedByte();int type=in.readUnsignedByte();if(version!=5||status!=0)throw new IOException("SOCKS reply "+status);
                int addressLength=type==1?4:type==4?16:type==3?in.readUnsignedByte():-1;if(addressLength<0)throw new IOException("SOCKS address");in.readFully(new byte[addressLength+2]);
                phase="tls";SSLSocket tls=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(socket,host,port,true);SSLParameters parameters=tls.getSSLParameters();parameters.setEndpointIdentificationAlgorithm("HTTPS");tls.setSSLParameters(parameters);tls.setSoTimeout(15000);tls.startHandshake();
                phase="http";String path=target.getFile();if(path.isEmpty())path="/";if(path.contains("\r")||path.contains("\n"))throw new IOException("Invalid path");
                String request="GET "+path+" HTTP/1.1\r\nHost: "+host+(port==443?"":":"+port)+"\r\nUser-Agent: "+SubscriptionClient.USER_AGENT+"\r\nAccept: */*\r\nAccept-Encoding: identity\r\nx-client: Aster\r\nx-app-version: 0.4.1\r\nx-device-os: Android\r\nConnection: close\r\n\r\n";
                tls.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));tls.getOutputStream().flush();DataInputStream response=new DataInputStream(tls.getInputStream());String statusLine=line(response);if(statusLine==null||!statusLine.matches("HTTP/1\\.[01] 200.*"))throw new IOException("HTTP status");
                Map<String,String> headers=new HashMap<>();String header;while((header=line(response))!=null&&!header.isEmpty()){int colon=header.indexOf(':');if(colon>0)headers.put(header.substring(0,colon).toLowerCase(Locale.ROOT),header.substring(colon+1).trim());}
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                if("chunked".equalsIgnoreCase(headers.get("transfer-encoding"))){while(true){String size=line(response);if(size==null)throw new EOFException();int n=Integer.parseInt(size.split(";",2)[0].trim(),16);if(n==0)break;if(n<0||body.size()+n>2*1024*1024)throw new IOException("Body size");byte[] chunk=new byte[n];response.readFully(chunk);body.write(chunk);line(response);}}
                else{byte[] buffer=new byte[8192];int n;while((n=response.read(buffer))!=-1){if(body.size()+n>2*1024*1024)throw new IOException("Body size");body.write(buffer,0,n);}}
                tls.close();phase="parse";Profile.ParsedSubscription parsed=Profile.parseSubscription(new String(body.toByteArray(),StandardCharsets.UTF_8));SubscriptionClient.Result result=new SubscriptionClient.Result(parsed.profiles);result.skipped=parsed.skipped;SubscriptionClient.metadata(result,headers.get("profile-title"),headers.get("subscription-userinfo"));return result;
            }
        }catch(Profile.SubscriptionNotice e){throw e;}catch(Exception e){throw new IOException("probe_"+phase+"_"+e.getClass().getSimpleName());}finally{sidecar.close();}
    }
    private static String line(DataInputStream in)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();int b;while((b=in.read())!=-1){if(b==10)break;if(out.size()>16384)throw new IOException("Header size");if(b!=13)out.write(b);}return b==-1&&out.size()==0?null:new String(out.toByteArray(),StandardCharsets.ISO_8859_1);}
}
