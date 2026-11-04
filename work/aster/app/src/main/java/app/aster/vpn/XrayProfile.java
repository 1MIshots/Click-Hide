package app.aster.vpn;

import android.net.Uri;
import org.json.*;
import java.util.*;

public final class XrayProfile {
    public static Profile link(Uri u) throws Exception {
        String host=Profile.dnsName(u.getHost()); if(host==null||host.trim().isEmpty()) throw new Exception("Укажите сервер");
        String protocol=u.getScheme(), credential=u.getUserInfo();
        if(credential==null||credential.isEmpty()) throw new Exception("Укажите UUID или пароль");
        if(protocol.equals("vless")) UUID.fromString(credential);
        String name=u.getFragment(); if(name==null||name.trim().isEmpty()) name=host;
        String transport=value(u,"type","tcp"); if(transport.equals("splithttp")) transport="xhttp";
        if(!Arrays.asList("tcp","raw","grpc","xhttp","ws","httpupgrade","kcp").contains(transport)) throw new Exception("Транспорт не поддерживается: "+transport);
        String security=value(u,"security","tls");
        JSONObject stream=new JSONObject().put("network",transport).put("security",security);
        String sni=Profile.dnsName(value(u,"sni",value(u,"peer",host)));
        if(value(u,"allowInsecure","0").equals("1")||value(u,"insecure","0").equals("1")) throw new Exception("Проверка TLS должна быть включена");
        if(security.equals("reality")) {
            stream.put("realitySettings",new JSONObject().put("serverName",sni).put("fingerprint",value(u,"fp","chrome"))
                .put("publicKey",value(u,"pbk","")).put("shortId",value(u,"sid","")).put("spiderX",value(u,"spx","/")));
        } else if(security.equals("tls")) {
            JSONObject tls=new JSONObject().put("serverName",sni).put("allowInsecure",false);
            if(u.getQueryParameter("fp")!=null) tls.put("fingerprint",u.getQueryParameter("fp"));
            if(u.getQueryParameter("alpn")!=null) tls.put("alpn",new JSONArray(Arrays.asList(u.getQueryParameter("alpn").split(","))));
            stream.put("tlsSettings",tls);
        } else throw new Exception("Для VLESS/Trojan необходим TLS или Reality");
        if(transport.equals("kcp")){if(!security.equals("tls"))throw new Exception("mKCP требует TLS");if(!value(u,"seed","").isEmpty()||!value(u,"headerType","none").equals("none"))throw new Exception("Старые seed/header mKCP удалены в установленном Xray");stream.put("kcpSettings",new JSONObject());}
        if(transport.equals("grpc")) stream.put("grpcSettings",new JSONObject().put("serviceName",value(u,"serviceName",value(u,"service_name",""))).put("multiMode",value(u,"mode","").equals("multi")));
        if(transport.equals("xhttp")) {
            JSONObject x=new JSONObject().put("path",value(u,"path","/")).put("host",value(u,"host","")).put("mode",value(u,"mode","auto"));
            String extra=u.getQueryParameter("extra"); if(extra!=null&&!extra.trim().isEmpty()) x.put("extra",new JSONObject(extra));
            stream.put("xhttpSettings",x);
        }
        if(transport.equals("ws")) stream.put("wsSettings",new JSONObject().put("path",value(u,"path","/")).put("headers",new JSONObject().put("Host",value(u,"host",host))));
        if(transport.equals("httpupgrade")) stream.put("httpupgradeSettings",new JSONObject().put("path",value(u,"path","/")).put("host",value(u,"host",host)));
        JSONObject server=new JSONObject().put("address",host).put("port",u.getPort()<0?443:u.getPort());
        JSONObject settings=new JSONObject();
        if(protocol.equals("vless")) {
            JSONObject user=new JSONObject().put("id",credential).put("encryption",value(u,"encryption","none"));
            String flow=value(u,"flow",""); if(!flow.isEmpty()) user.put("flow",flow);
            server.put("users",new JSONArray().put(user)); settings.put("vnext",new JSONArray().put(server));
        } else { server.put("password",credential); settings.put("servers",new JSONArray().put(server)); }
        return new Profile(name,"xray",host,new JSONObject().put("protocol",protocol).put("settings",settings).put("streamSettings",stream));
    }
    public static Profile outbound(JSONObject out) throws Exception {
        String protocol=out.getString("protocol"); if(!Arrays.asList("vless","trojan").contains(protocol)) throw new Exception("Xray: поддерживаются VLESS и Trojan");
        JSONObject server=out.getJSONObject("settings").getJSONArray(protocol.equals("vless")?"vnext":"servers").getJSONObject(0);
        return new Profile(out.optString("tag",server.getString("address")),"xray",server.getString("address"),out);
    }
    public static void validate(JSONObject o) throws Exception {
        String protocol=o.getString("protocol");
        if(!Arrays.asList("vless","trojan").contains(protocol)) throw new Exception("Xray: поддерживаются VLESS и Trojan");
        JSONObject server=o.getJSONObject("settings").getJSONArray(protocol.equals("vless")?"vnext":"servers").getJSONObject(0);
        if(server.getString("address").trim().isEmpty()) throw new Exception("Xray: укажите сервер");
        Profile.validatePortRange(String.valueOf(server.getInt("port")));
        JSONObject stream=o.getJSONObject("streamSettings"); String security=stream.getString("security");
        if(!Arrays.asList("tls","reality").contains(security)) throw new Exception("Необходим TLS или Reality");
        if (security.equals("tls")) {
            JSONObject tls = stream.getJSONObject("tlsSettings");
            if (tls.optBoolean("allowInsecure")) throw new Exception("Проверка TLS должна быть включена");
            JSONArray certificates = tls.optJSONArray("certificates");
            if (certificates != null) {
                for (int i = 0; i < certificates.length(); i++) {
                    JSONObject certificate = certificates.getJSONObject(i);
                    if (certificate.has("certificateFile") || certificate.has("keyFile")) {
                        throw new Exception("Профиль TLS должен содержать сертификаты и ключи в самом JSON");
                    }
                }
            }
        }
        if(security.equals("reality")) {
            JSONObject reality=stream.getJSONObject("realitySettings");
            if(reality.optString("publicKey",reality.optString("password")).isEmpty()) throw new Exception("Reality: укажите публичный ключ pbk");
        }
        if(o.has("proxySettings")||o.has("sendThrough")) throw new Exception("Удалите proxySettings/sendThrough из одиночного outbound");
    }
    private static String value(Uri u,String key,String fallback) { String v=u.getQueryParameter(key); return v==null?fallback:v; }
}
