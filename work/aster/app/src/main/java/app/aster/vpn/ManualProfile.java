package app.aster.vpn;
import android.net.Uri;
import org.json.*;
import java.util.*;

/** Values from the manual editor. The same share-link parsers handle transports and Reality. */
public final class ManualProfile {
    public String protocol="vless",name="",server="",port="443",username="",password="",sni="",transport="grpc",security="reality";
    public String fingerprint="chrome",publicKey="",shortId="",flow="",serviceName="",mode="gun",path="/",httpHost="",extra="",obfs="",obfsPassword="";
    public Profile build()throws Exception{
        String host=Profile.dnsName(server.trim());if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
        if(host.isEmpty()||host.contains("/")||host.contains(" ")||host.contains("@"))throw new Exception("Укажите имя или IP-адрес сервера");
        String label=name.trim().isEmpty()?host:name.trim();String p=port.trim().isEmpty()?"443":port.trim();Profile profile;
        if(protocol.equals("vless")||protocol.equals("trojan")){
            Profile.validatePortRange(p);if(p.contains("-"))throw new Exception("Для VLESS/Trojan нужен один порт");
            String authority=(host.contains(":")?"["+host+"]":host)+":"+p;
            Uri.Builder link=new Uri.Builder().scheme(protocol).encodedAuthority(Uri.encode(password)+"@"+authority)
                .appendQueryParameter("type",transport).appendQueryParameter("security",security).appendQueryParameter("sni",sni.trim().isEmpty()?host:Profile.dnsName(sni.trim())).fragment(label);
            if(!fingerprint.isEmpty())link.appendQueryParameter("fp",fingerprint);
            if(protocol.equals("vless")){link.appendQueryParameter("encryption","none");if(!flow.isEmpty()&&(transport.equals("tcp")||transport.equals("raw")))link.appendQueryParameter("flow",flow);}
            if(security.equals("reality")){link.appendQueryParameter("pbk",publicKey.trim());link.appendQueryParameter("sid",shortId.trim());}
            if(transport.equals("grpc")){link.appendQueryParameter("serviceName",serviceName.trim());link.appendQueryParameter("mode",mode);}
            if(transport.equals("xhttp")||transport.equals("ws")||transport.equals("httpupgrade")){link.appendQueryParameter("path",path.trim().isEmpty()?"/":path.trim());if(!httpHost.trim().isEmpty())link.appendQueryParameter("host",Profile.dnsName(httpHost.trim()));}
            if(transport.equals("xhttp")){link.appendQueryParameter("mode",mode);if(!extra.trim().isEmpty())link.appendQueryParameter("extra",new JSONObject(extra).toString());}
            profile=Profile.parse(link.build().toString()).get(0);
        }else if(protocol.equals("mieru")){
            JSONArray bindings=new JSONArray();for(String range:p.split(",")){range=range.trim();Profile.validatePortRange(range);JSONObject b=new JSONObject().put("protocol",transport.equalsIgnoreCase("UDP")?"UDP":"TCP");if(range.contains("-"))b.put("portRange",range);else b.put("port",Integer.parseInt(range));bindings.put(b);}
            JSONObject nativeProfile=new JSONObject().put("profileName",label).put("user",new JSONObject().put("name",username).put("password",password))
                .put("servers",new JSONArray().put(new JSONObject().put("domainName",host).put("portBindings",bindings)));
            profile=new Profile(label,"mieru",host,new JSONObject().put("profiles",new JSONArray().put(nativeProfile)).put("activeProfile",label));
        }else{
            JSONObject out=new JSONObject().put("type",protocol).put("tag",label).put("server",host).put("password",password)
                .put("tls",new JSONObject().put("enabled",true).put("server_name",sni.trim().isEmpty()?host:Profile.dnsName(sni.trim())));
            if(protocol.equals("hysteria2")&&(p.contains("-")||p.contains(","))){JSONArray ranges=new JSONArray();for(String range:p.split(",")){range=range.trim();Profile.validatePortRange(range);ranges.put(range.contains("-")?range.replace('-',':'):range+":"+range);}out.put("server_ports",ranges);}
            else{Profile.validatePortRange(p);if(p.contains("-"))throw new Exception("Укажите один порт");out.put("server_port",Integer.parseInt(p));}
            if(protocol.equals("naive")){out.put("username",username);if(transport.equals("quic"))out.put("quic",true);}
            if(protocol.equals("hysteria2")&&!obfs.isEmpty()){if(obfsPassword.isEmpty())throw new Exception("Укажите пароль обфускации Salamander");out.put("obfs",new JSONObject().put("type",obfs).put("password",obfsPassword));}
            if(protocol.equals("tuic"))out.put("uuid",username.trim());
            if(!Arrays.asList("naive","anytls","hysteria2","tuic").contains(protocol))throw new Exception("Неизвестный протокол");profile=new Profile(label,protocol,host,out);
        }
        profile.validate();return profile;
    }
}
