package ru.clickhide.qa.tunnel;
import android.app.Instrumentation;
import android.os.Bundle;
import android.net.*;
import java.net.*;
import java.io.*;
public final class NetworkCheck extends Instrumentation {
    private boolean expected;private int port;
    public void onCreate(Bundle args){super.onCreate(args);expected=Boolean.parseBoolean(args.getString("expectedDirect"));port=Integer.parseInt(args.getString("port"));start();}
    public void onStart(){ConnectivityManager manager=(ConnectivityManager)getTargetContext().getSystemService("connectivity");NetworkCapabilities capabilities=manager.getNetworkCapabilities(manager.getActiveNetwork());boolean vpn=capabilities!=null&&capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),reached=false;
        try(Socket socket=new Socket()){socket.connect(new InetSocketAddress("10.0.2.2",port),2000);socket.setSoTimeout(2000);socket.getOutputStream().write("GET /government-path HTTP/1.0\r\nHost: fixture\r\n\r\n".getBytes("US-ASCII"));ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] data=new byte[1024];int count;while((count=socket.getInputStream().read(data))!=-1&&bytes.size()<4096){bytes.write(data,0,count);if(bytes.toString("US-ASCII").contains("ClickHide controlled direct-path fixture")){reached=true;break;}}}catch(Exception ignored){}
        Bundle result=new Bundle();result.putString("stream",(reached==expected?"PASS ":"FAILED ")+"QA_GOV_NETWORK reached="+reached+" expected="+expected+" vpnFlag="+vpn+" uid="+android.os.Process.myUid()+"\n");finish(reached==expected?-1:1,result);
    }
}
