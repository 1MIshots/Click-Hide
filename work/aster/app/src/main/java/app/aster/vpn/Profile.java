package app.aster.vpn;

import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A profile contains a single outbound or a native Mieru client configuration. */
public final class Profile {
    public static final class SubscriptionNotice extends Exception {
        public SubscriptionNotice() { super("Провайдер вернул сообщение «Приложение не поддерживается» вместо серверов. Эта ссылка не выдала конфигурации для ClickHide. Нужна обычная подписка для стороннего клиента или экспорт конфигурации из работающего клиента."); }
    }
    public static final String DEVICE_LIMIT_MESSAGE="Превышен лимит устройств подписки. Удалите неиспользуемое устройство в личном кабинете или увеличьте лимит, затем обновите подписку.";
    public static final class SubscriptionAccessException extends Exception {public SubscriptionAccessException(String message){super(message);}}
    public static final class SubscriptionDataException extends Exception {
        public SubscriptionDataException(String message){super(message);}
    }
    public String id, name, protocol, host, source = "", sourceUserAgent = "", subscriptionId="";
    public boolean userRenamed=false,favorite=false;
    public JSONObject config;
    public Profile(String name, String protocol, String host, JSONObject config) {
        this.id = UUID.randomUUID().toString(); this.name = name; this.protocol = protocol;
        this.host = host; this.config = config;
    }
    public JSONObject json() throws JSONException {
        return new JSONObject().put("id", id).put("name", name).put("protocol", protocol)
            .put("host", host).put("source", source).put("sourceUserAgent",sourceUserAgent).put("subscriptionId",subscriptionId).put("userRenamed",userRenamed).put("favorite",favorite).put("config", config);
    }
    public static Profile read(JSONObject o) throws JSONException {
        Profile p = new Profile(o.getString("name"), o.getString("protocol"), o.getString("host"), o.getJSONObject("config"));
        p.id = o.getString("id"); p.source = o.optString("source"); p.sourceUserAgent=o.optString("sourceUserAgent");p.subscriptionId=o.optString("subscriptionId");p.userRenamed=o.optBoolean("userRenamed");p.favorite=o.optBoolean("favorite",false);return p;
    }
    public static List<Profile> parse(String raw) throws Exception {
        String s = decode(raw);if(s.startsWith("{")||s.startsWith("["))JsonLimits.check(s,4*1024*1024);
        List<Profile> result = new ArrayList<>();
        boolean providerNotice=false;
        if (s.startsWith("{")) {
            try { collect(new JSONObject(s),result,0); } catch(SubscriptionNotice notice) { providerNotice=true; }
        } else if (s.startsWith("[")) {
            JSONArray nodes = new JSONArray(s);
            for (int i=0;i<nodes.length();i++) {
                try { collect(nodes.getJSONObject(i),result,0); } catch(SubscriptionNotice notice) { providerNotice=true; }
            }
        } else {
            int lineNumber = 0;
            for (String line : s.split("\\r?\\n")) {
                lineNumber++; line = normalizeLink(line);
                if (line.isEmpty() || line.startsWith("#")) continue;
                try {
                    Uri uri=Uri.parse(line);
                    if(uri.getPort()==1 && unsupportedName(uri.getFragment())) { providerNotice=true; continue; }
                    result.add(link(line));
                }
                catch (Exception e) { throw new Exception("Строка " + lineNumber + ": " + e.getMessage()); }
            }
        }
        if (result.isEmpty()) { if(providerNotice) throw new SubscriptionNotice(); throw new Exception("Нет поддерживаемых профилей"); }
        if (result.size()>1000) throw new Exception("В одной подписке допускается до 1000 профилей");
        for (Profile p:result) p.validate();
        return result;
    }
    static String decode(String raw)throws Exception {
        String s=raw==null?"":raw.trim().replace("\uFEFF", "");
        if(s.startsWith("<")&&s.endsWith(">")&&!s.contains("\n")&&s.contains("://"))s=s.substring(1,s.length()-1);
        if (s.isEmpty()) throw new Exception("Вставьте ссылку или JSON-конфигурацию");
        if (s.length()>2*1024*1024) throw new Exception("Размер подписки больше 2 МБ");
        if (s.startsWith("<")) throw new Exception("Сервер вернул веб-страницу вместо конфигурации подписки");
        if (!s.startsWith("{") && !s.startsWith("[") && !s.contains("://")) {
            try {
                int flags=s.indexOf('-')>=0||s.indexOf('_')>=0?Base64.URL_SAFE:Base64.DEFAULT;
                s = new String(Base64.decode(s, flags), StandardCharsets.UTF_8).trim();
            }
            catch (IllegalArgumentException e) {
                try { s = new String(Base64.decode(s, Base64.URL_SAFE), StandardCharsets.UTF_8).trim(); }
                catch (IllegalArgumentException badBase64) { throw new Exception("Неизвестный формат подписки"); }
            }
        }
        if(s.startsWith("<"))throw new Exception("Сервер вернул веб-страницу вместо конфигурации подписки");return s;
    }
    public static String normalizeLink(String text){
        String s=text.trim();if(s.startsWith("`")&&s.endsWith("`"))s=s.substring(1,s.length()-1);if(s.startsWith("<")&&s.endsWith(">"))s=s.substring(1,s.length()-1);
        return s.replaceFirst("^([A-Za-z][A-Za-z0-9+.-]*)\\\\://","$1://");
    }
    public static String dnsName(String name){return name==null?null:name.replace("\\.",".");}
    public static final class ParsedSubscription{
        public final List<Profile> profiles=new ArrayList<>();public int skipped=0;private boolean notice=false;private String accessError="";
    }
    public static ParsedSubscription parseSubscription(String raw)throws Exception{
        String s=decode(raw);if(s.startsWith("{")||s.startsWith("["))JsonLimits.check(s,4*1024*1024);ParsedSubscription result=new ParsedSubscription();
        if(s.startsWith("[")){JSONArray a=new JSONArray(s);for(int i=0;i<a.length();i++){try{subscriptionItem(a.get(i),result);}catch(Exception e){result.skipped++;}}}
        else if(s.startsWith("{"))subscriptionItem(new JSONObject(s),result);
        else for(String line:s.split("\\r?\\n")){line=normalizeLink(line);if(!line.isEmpty()&&!line.startsWith("#"))subscriptionItem(line,result);}
        if(!result.accessError.isEmpty())throw new SubscriptionAccessException(result.accessError);
        if(result.profiles.isEmpty()){if(result.notice)throw new SubscriptionNotice();throw new SubscriptionDataException("Подписка не содержит поддерживаемых серверов. Пропущено записей: "+result.skipped);}
        if(result.profiles.size()>1000)throw new Exception("В одной подписке допускается до 1000 серверов");return result;
    }
    private static void subscriptionItem(Object item,ParsedSubscription result)throws Exception{
        if(item instanceof JSONObject){
            JSONObject o=(JSONObject)item;String label=o.optString("remarks",o.optString("remark",o.optString("name","")));
            if(o.has("isFound")&&!o.optBoolean("isFound"))throw new SubscriptionDataException("Сервис не нашёл эту подписку");
            if(o.has("links")){
                Object links=o.get("links");
                if(links instanceof JSONArray){JSONArray a=(JSONArray)links;for(int i=0;i<a.length();i++){Object value=a.get(i);if(value instanceof String)parseSubscriptionPart((String)value,result);else result.skipped++;}}
                else if(links instanceof String){for(String line:((String)links).split("\\r?\\n"))if(!line.trim().isEmpty())parseSubscriptionPart(line,result);}
                else throw new SubscriptionDataException("Сервис вернул некорректный список ссылок");
                return;
            }
            if(unsupportedName(label)){result.notice=true;return;}
            if(o.has("outbounds")){
                JSONArray nodes=o.getJSONArray("outbounds");
                for(int i=0;i<nodes.length();i++){
                    JSONObject node=nodes.optJSONObject(i);if(node==null){result.skipped++;continue;}
                    if(!supportedOutbound(node)){String kind=node.optString("type",node.optString("protocol"));if(!Arrays.asList("direct","freedom","blackhole","block","dns","selector","urltest").contains(kind))result.skipped++;continue;}
                    parseSubscriptionPart(new JSONObject().put("remarks",label).put("outbounds",new JSONArray().put(node)).toString(),result);
                }
                return;
            }
            if(o.has("profiles")){JSONArray ps=o.getJSONArray("profiles");for(int i=0;i<ps.length();i++)parseSubscriptionPart(new JSONObject().put("profiles",new JSONArray().put(ps.get(i))).toString(),result);return;}
        }
        parseSubscriptionPart(item.toString(),result);
    }
    private static void parseSubscriptionPart(String part,ParsedSubscription result){
        try{String decoded=decode(part);if(!decoded.startsWith("{")&&!decoded.startsWith("["))for(String line:decoded.split("\\r?\\n")){Uri uri=Uri.parse(normalizeLink(line));String name=uri.getFragment();if(uri.getPort()==1&&name!=null){String label=name.toLowerCase(Locale.ROOT);if(label.contains("превышен лимит устройств")||label.contains("лимит устройств исчерпан")||label.contains("device limit reached")||label.contains("device limit exceeded")){result.accessError=DEVICE_LIMIT_MESSAGE;return;}}}}catch(Exception ignored){}
        try{result.profiles.addAll(parse(part));}catch(SubscriptionNotice e){result.notice=true;}catch(Exception e){result.skipped++;}
    }
    private static boolean unsupportedName(String name) {
        if(name==null) return false;
        String value=name.toLowerCase(Locale.ROOT);
        return value.contains("приложение не поддерживается")||value.contains("application not supported")||value.contains("app not supported")||value.contains("unsupported client");
    }
    private static boolean supportedOutbound(JSONObject node) {
        return Arrays.asList("naive","anytls","hysteria2","tuic").contains(node.optString("type"))
            || Arrays.asList("vless","trojan").contains(node.optString("protocol"));
    }
    private static void collect(JSONObject o,List<Profile> result,int depth) throws Exception {
        if(depth>8) throw new Exception("Слишком глубокая вложенность JSON");
        if(o.has("isFound")&&!o.optBoolean("isFound"))throw new SubscriptionDataException("Сервис не нашёл эту подписку");
        if(o.has("links")){
            Object links=o.get("links");
            if(links instanceof JSONArray){JSONArray a=(JSONArray)links;for(int i=0;i<a.length();i++)result.addAll(parse(a.getString(i)));}
            else if(links instanceof String)result.addAll(parse((String)links));
            else throw new SubscriptionDataException("Сервис вернул некорректный список ссылок");
            return;
        }
        String label=o.optString("remarks",o.optString("remark",o.optString("name","")));
        if(unsupportedName(label)) throw new SubscriptionNotice();
        if(o.has("profiles")) {
            JSONArray profiles=o.getJSONArray("profiles");
            for(int i=0;i<profiles.length();i++) {
                JSONObject p=new JSONObject(profiles.getJSONObject(i).toString());
                String name=p.optString("profileName","Mieru");
                JSONObject client=new JSONObject().put("profiles",new JSONArray().put(p)).put("activeProfile",name);
                JSONObject server=p.getJSONArray("servers").getJSONObject(0);
                String host=server.optString("domainName"); if(host.isEmpty()) host=server.optString("ipAddress");
                result.add(new Profile(name,"mieru",host,client));
            }
        } else if(o.has("outbounds")) {
            JSONArray nodes=o.getJSONArray("outbounds");
            List<JSONObject> supported=new ArrayList<>();
            for(int i=0;i<nodes.length();i++) if(supportedOutbound(nodes.getJSONObject(i))) supported.add(nodes.getJSONObject(i));
            for(JSONObject node:supported) {
                Profile p=outbound(node);
                if(!label.trim().isEmpty()) p.name=supported.size()==1?label:label+" · "+p.name;
                result.add(p);
            }
        } else result.add(outbound(o));
    }
    private static Profile outbound(JSONObject o) throws Exception {
        o = new JSONObject(o.toString());
        if(o.has("protocol")) return XrayProfile.outbound(o);
        String type = o.getString("type");
        if (!Arrays.asList("naive","anytls","hysteria2","tuic").contains(type)) throw new Exception("Неизвестный тип outbound");
        String host = o.getString("server");
        return new Profile(o.optString("tag",host),type,host,o);
    }
    private static Profile link(String s) throws Exception {
        Uri u = Uri.parse(s);
        String scheme = u.getScheme();
        if("vless".equals(scheme)||"trojan".equals(scheme)) return XrayProfile.link(u);
        if("hy2".equals(scheme)||"hysteria2".equals(scheme)) return hysteria(u);
        if("tuic".equals(scheme))return tuic(u);
        if ("mieru".equals(scheme)) return new Profile("Mieru · импорт", "mieru", "Из полной ссылки", new JSONObject().put("importLink",s));
        if (!Arrays.asList("naive+https","naive+quic","anytls","mierus").contains(scheme)) throw new Exception("Неизвестный протокол ссылки");
        String host = dnsName(u.getHost());
        if (host == null || host.trim().isEmpty()) throw new Exception("Не указан адрес сервера");
        String name = u.getFragment(); if (name==null || name.trim().isEmpty()) name=host;
        String rawInfo=u.getEncodedUserInfo(); if (rawInfo==null) rawInfo="";
        String[] parts=rawInfo.split(":",2);
        String user=Uri.decode(parts[0]), pass=parts.length==2?Uri.decode(parts[1]):"";
        int port=u.getPort(); if(port<0) port=443;
        if ("mierus".equals(scheme)) {
            if (parts.length!=2) throw new Exception("Mieru: нужны имя пользователя и пароль");
            List<String> ports=u.getQueryParameters("port"), transports=u.getQueryParameters("protocol");
            if(ports.isEmpty() && u.getPort()>0) { ports=Arrays.asList(String.valueOf(port)); transports=Arrays.asList("TCP"); }
            if(ports.isEmpty() || ports.size()!=transports.size()) throw new Exception("Mieru: для каждого port нужен protocol=TCP или UDP");
            JSONArray bindings=new JSONArray();
            for(int i=0;i<ports.size();i++) {
                String range=ports.get(i); validatePortRange(range);
                String transport=transports.get(i).toUpperCase(Locale.ROOT);
                if(!transport.equals("TCP") && !transport.equals("UDP")) throw new Exception("Mieru: транспорт TCP или UDP");
                JSONObject b=new JSONObject().put("protocol",transport);
                if(range.contains("-")) b.put("portRange",range); else b.put("port",Integer.parseInt(range));
                bindings.put(b);
            }
            String profile=u.getQueryParameter("profile"); if(profile==null || profile.trim().isEmpty()) profile=name;
            JSONObject p=new JSONObject().put("profileName",profile).put("user",new JSONObject().put("name",user).put("password",pass))
                .put("servers",new JSONArray().put(new JSONObject().put("domainName",host).put("portBindings",bindings)));
            if(u.getQueryParameter("mtu")!=null) p.put("mtu",Integer.parseInt(u.getQueryParameter("mtu")));
            if(u.getQueryParameter("multiplexing")!=null) p.put("multiplexing",new JSONObject().put("level",u.getQueryParameter("multiplexing")));
            if(u.getQueryParameter("handshake-mode")!=null) p.put("handshakeMode",u.getQueryParameter("handshake-mode"));
            if(u.getQueryParameter("traffic-pattern")!=null) return new Profile(name,"mieru",host,new JSONObject().put("importLink",s));
            return new Profile(name,"mieru",host,new JSONObject().put("profiles",new JSONArray().put(p)).put("activeProfile",profile));
        }
        String type=scheme.equals("anytls")?"anytls":"naive";
        String sni=dnsName(u.getQueryParameter("sni")); if(sni==null || sni.trim().isEmpty()) sni=dnsName(u.getQueryParameter("peer"));
        JSONObject o=new JSONObject().put("type",type).put("server",host).put("server_port",port).put("tag",name)
            .put("tls",new JSONObject().put("enabled",true).put("server_name",sni==null?host:sni));
        if(type.equals("anytls")) {
            o.put("password",parts.length==2 && user.isEmpty()?pass:Uri.decode(rawInfo));
            for(String k:Arrays.asList("insecure","allowInsecure","allow_insecure")) {
                String v=u.getQueryParameter(k); if("1".equals(v)||"true".equalsIgnoreCase(v)) throw new Exception("Проверка TLS-сертификата должна быть включена");
            }
        } else {
            if(parts.length==1) { pass=user; user=""; }
            o.put("username",user).put("password",pass);
            if(scheme.equals("naive+quic")) o.put("quic",true);
            String headers=u.getQueryParameter("extra-headers");
            if(headers!=null) {
                JSONObject hs=new JSONObject();
                for(String h:headers.split("\\r?\\n")) { int c=h.indexOf(':'); if(c>0) hs.put(h.substring(0,c).trim(),h.substring(c+1).trim()); }
                o.put("extra_headers",hs);
            }
        }
        return new Profile(name,type,host,o);
    }
    public static void validatePortRange(String value) throws Exception {
        String[] ends=value.split("-",-1); if(ends.length>2) throw new Exception("Некорректный диапазон портов");
        int first=Integer.parseInt(ends[0]), last=ends.length==2?Integer.parseInt(ends[1]):first;
        if(first<1||last>65535||last<first) throw new Exception("Порт должен быть в диапазоне 1–65535");
    }
    private static Profile hysteria(Uri u) throws Exception {
        String host=u.getHost(); if(host==null||host.trim().isEmpty()) throw new Exception("HY2: укажите сервер");
        String sni=u.getQueryParameter("sni"); if(sni==null) sni=host;
        String insecure=u.getQueryParameter("insecure"); if("1".equals(insecure)||"true".equalsIgnoreCase(insecure)) throw new Exception("HY2: проверка сертификата должна быть включена");
        String name=u.getFragment(); if(name==null||name.trim().isEmpty()) name=host;
        JSONObject o=new JSONObject().put("type","hysteria2").put("server",host).put("server_port",u.getPort()<0?443:u.getPort())
            .put("password",u.getUserInfo()==null?"":u.getUserInfo()).put("tls",new JSONObject().put("enabled",true).put("server_name",sni));
        String obfs=u.getQueryParameter("obfs");
        if(obfs!=null&&!obfs.isEmpty()) o.put("obfs",new JSONObject().put("type",obfs).put("password",u.getQueryParameter("obfs-password")));
        String mport=u.getQueryParameter("mport");
        if(mport!=null) {
            JSONArray ports=new JSONArray(); for(String range:mport.split(",")) { validatePortRange(range); ports.put(range.contains("-")?range.replace('-',':'):range+":"+range); }
            o.put("server_ports",ports); o.remove("server_port");
        }
        return new Profile(name,"hysteria2",host,o);
    }
    private static Profile tuic(Uri u)throws Exception {
        String host=dnsName(u.getHost());if(host==null||host.trim().isEmpty())throw new Exception("TUIC: укажите сервер");
        String[] credentials=(u.getEncodedUserInfo()==null?"":u.getEncodedUserInfo()).split(":",2);
        if(credentials.length!=2)throw new Exception("TUIC v5: нужны UUID и пароль");
        String uuid=Uri.decode(credentials[0]),password=Uri.decode(credentials[1]);
        for(String key:Arrays.asList("insecure","allowInsecure","allow_insecure","skip-cert-verify"))if("1".equals(u.getQueryParameter(key))||"true".equalsIgnoreCase(u.getQueryParameter(key)))throw new Exception("TUIC: проверка сертификата должна быть включена");
        if("1".equals(u.getQueryParameter("disable_sni")))throw new Exception("TUIC: требуется TLS-имя сервера");
        String sni=u.getQueryParameter("sni");if(sni==null||sni.isEmpty())sni=u.getQueryParameter("peer");if(sni==null||sni.isEmpty())sni=host;
        String name=u.getFragment();if(name==null||name.isEmpty())name=host;
        JSONObject tls=new JSONObject().put("enabled",true).put("server_name",dnsName(sni));
        String alpn=u.getQueryParameter("alpn");if(alpn!=null&&!alpn.isEmpty())tls.put("alpn",new JSONArray(Arrays.asList(alpn.split(","))));
        JSONObject o=new JSONObject().put("type","tuic").put("server",host).put("server_port",u.getPort()<0?443:u.getPort()).put("uuid",uuid).put("password",password).put("tls",tls);
        for(String key:Arrays.asList("congestion_control","udp_relay_mode")){String value=u.getQueryParameter(key);if(value==null)value=u.getQueryParameter(key.replace('_','-'));if(value!=null&&!value.isEmpty())o.put(key,value);}
        return new Profile(name,"tuic",host,o);
    }
    public void validate() throws Exception {
        if(name.trim().isEmpty() || name.length()>200) throw new Exception("Название: от 1 до 200 символов");
        if(protocol.equals("xray")) { XrayProfile.validate(config); return; }
        if(protocol.equals("mieru")) {
            if(config.has("importLink")) return;
            JSONObject p=config.getJSONArray("profiles").getJSONObject(0);
            if(p.getJSONObject("user").optString("name").isEmpty()||p.getJSONObject("user").optString("password").isEmpty()) throw new Exception("Mieru: укажите имя пользователя и пароль");
            JSONArray servers=p.getJSONArray("servers");
            for(int i=0;i<servers.length();i++) {
                JSONObject server=servers.getJSONObject(i);
                if(server.optString("domainName").isEmpty()&&server.optString("ipAddress").isEmpty()) throw new Exception("Mieru: укажите сервер");
                JSONArray bs=server.getJSONArray("portBindings"); if(bs.length()==0) throw new Exception("Mieru: укажите порт");
                for(int j=0;j<bs.length();j++) {
                    JSONObject b=bs.getJSONObject(j); validatePortRange(b.has("portRange")?b.getString("portRange"):String.valueOf(b.getInt("port")));
                    if(!Arrays.asList("TCP","UDP").contains(b.getString("protocol"))) throw new Exception("Mieru: транспорт TCP или UDP");
                }
            }
            return;
        }
        if (!Arrays.asList("naive", "anytls", "hysteria2", "tuic").contains(protocol)
                || !protocol.equals(config.optString("type"))) {
            throw new Exception("Тип настроек не соответствует протоколу профиля");
        }
        if(host.trim().isEmpty()) throw new Exception("Не указан сервер");
        if(config.has("server_ports")) {
            JSONArray ports=config.getJSONArray("server_ports"); if(ports.length()==0) throw new Exception("Пустой диапазон портов");
            for(int i=0;i<ports.length();i++) validatePortRange(ports.getString(i).replace(':','-'));
        } else validatePortRange(String.valueOf(config.getInt("server_port")));
        JSONObject tls=config.optJSONObject("tls");
        if(tls==null||!tls.optBoolean("enabled")||tls.optBoolean("insecure")) throw new Exception("Нужен TLS с проверкой сертификата");
        JSONObject ech = tls.optJSONObject("ech");
        if (tls.has("certificate_path") || tls.has("client_certificate_path") || tls.has("client_key_path")
                || tls.has("key_path") || (ech != null && (ech.has("config_path") || ech.has("key_path")))) {
            throw new Exception("Профиль TLS должен содержать сертификаты и ключи в самом JSON");
        }
        if(protocol.equals("tuic")){try{String uuid=config.getString("uuid");if(!UUID.fromString(uuid).toString().equalsIgnoreCase(uuid))throw new Exception();}catch(Exception invalid){throw new Exception("TUIC v5: некорректный UUID");}if(!Arrays.asList("cubic","new_reno","bbr").contains(config.optString("congestion_control","cubic"))||!Arrays.asList("native","quic").contains(config.optString("udp_relay_mode","native")))throw new Exception("TUIC: проверьте congestion control и UDP relay");}
        if(config.optString("password").isEmpty()) throw new Exception("Укажите пароль сервера");
        if(config.has("detour")||config.has("bind_interface")) throw new Exception("Удалите detour/bind_interface из одиночного профиля");
    }
    public String label() {
        if(protocol.equals("xray")) {
            JSONObject stream=config.optJSONObject("streamSettings");
            String transport=stream==null?"tcp":stream.optString("network","tcp");
            return config.optString("protocol","VLESS").toUpperCase(Locale.ROOT)+" · "+(transport.equals("grpc")?"gRPC":transport.equals("xhttp")?"XHTTP":transport.toUpperCase(Locale.ROOT));
        }
        if(protocol.equals("tuic"))return "TUIC";
        return protocol.equals("naive")?"NaiveProxy":protocol.equals("anytls")?"AnyTLS":protocol.equals("hysteria2")?"Hysteria 2":"Mieru";
    }
    public String description(){if(protocol.equals("tuic"))return "TUIC / QUIC / TLS";if(protocol.equals("xray")){JSONObject stream=config.optJSONObject("streamSettings");String network=stream==null?"tcp":stream.optString("network","tcp"),security=stream==null?"none":stream.optString("security","none");return config.optString("protocol","VLESS").toUpperCase(Locale.ROOT)+" / "+(network.equals("grpc")?"gRPC":network.equals("xhttp")?"XHTTP":network.equals("ws")?"WebSocket":network.toUpperCase(Locale.ROOT))+" / "+(security.equals("reality")?"Reality":security.equals("tls")?"TLS":"Без TLS");}if(protocol.equals("naive"))return "NaiveProxy / "+(config.optBoolean("quic")?"QUIC":"HTTPS")+" / TLS";if(protocol.equals("hysteria2"))return "Hysteria 2 / QUIC / TLS";if(protocol.equals("anytls"))return "AnyTLS / TCP / TLS";try{return "Mieru / "+config.getJSONArray("profiles").getJSONObject(0).getJSONArray("servers").getJSONObject(0).getJSONArray("portBindings").getJSONObject(0).getString("protocol");}catch(Exception ignored){return "Mieru";}}
}
