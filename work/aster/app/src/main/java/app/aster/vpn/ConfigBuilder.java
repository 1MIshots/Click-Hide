package app.aster.vpn;

import org.json.*;

public final class ConfigBuilder {
    public static String build(Profile profile, int mieruPort, String mieruUser, String mieruPassword) throws Exception {
        return build(profile,mieruPort,mieruUser,mieruPassword,new AppSettings());
    }
    public static String build(Profile profile,int mieruPort,String mieruUser,String mieruPassword,AppSettings preferences)throws Exception{
        return build(profile,mieruPort,mieruUser,mieruPassword,preferences,null);
    }
    public static String build(Profile profile,int mieruPort,String mieruUser,String mieruPassword,AppSettings preferences,ProfileStore.ProxyIdentity identity)throws Exception{
        return build(profile,mieruPort,mieruUser,mieruPassword,preferences,identity,null);
    }
    static String build(Profile profile,int mieruPort,String mieruUser,String mieruPassword,AppSettings preferences,ProfileStore.ProxyIdentity identity,RussianRules.Installed ruleFiles)throws Exception{
        preferences.validate();
        profile.validate();
        boolean tunEnabled = !preferences.tunnelMode.equals("proxy");
        boolean forceVpnApps = tunEnabled && !preferences.appMode.equals("off")
                && !preferences.vpnPackages.isEmpty();
        boolean ru=preferences.ruDirect&&ruleFiles!=null&&ruleFiles.available();
        JSONObject proxy;
        if(profile.protocol.equals("mieru")||profile.protocol.equals("xray")) proxy=new JSONObject().put("type","socks").put("server","127.0.0.1").put("server_port",mieruPort)
            .put("version","5").put("username",mieruUser).put("password",mieruPassword);
        else proxy=new JSONObject(profile.config.toString());
        proxy.put("tag","proxy");
        JSONObject tls=new JSONObject().put("enabled",true).put("server_name",preferences.dnsName);
        JSONObject dns=new JSONObject().put("servers",new JSONArray()
            .put(new JSONObject().put("type","https").put("tag","remote").put("server",preferences.dnsIp).put("path","/dns-query").put("tls",tls).put("detour","proxy"))
            .put(directDns("bootstrap",preferences.secureDirectDns?preferences.dnsIp:preferences.bootstrapDns,preferences.dnsName,preferences.secureDirectDns)))
            .put("final","remote").put("strategy",preferences.dnsStrategy);
        if(ru){dns.getJSONArray("servers").put(directDns("ru-dns","77.88.8.8","common.dot.dns.yandex.net",preferences.secureDirectDns));dns.put("rules",new JSONArray().put(new JSONObject().put("domain_suffix",new JSONArray(RussianRules.directDomains(preferences))).put("action","route").put("server","ru-dns")).put(new JSONObject().put("rule_set",new JSONArray().put("geosite-category-ru")).put("action","route").put("server","ru-dns")));}
        if(forceVpnApps){
            JSONArray dnsRules=dns.optJSONArray("rules");if(dnsRules==null)dnsRules=new JSONArray();JSONArray ordered=new JSONArray();JSONObject rule=forcedVpnMatch(preferences).put("action","route").put("server","remote");ordered.put(rule);for(int i=0;i<dnsRules.length();i++)ordered.put(dnsRules.get(i));dns.put("rules",ordered);
        }
        JSONArray addresses=new JSONArray().put("172.19.0.1/30");if(preferences.ipv6)addresses.put("fdfe:dcba:9876::1/126");
        JSONObject tun=new JSONObject().put("type","tun").put("tag","tun-in").put("address",addresses)
            .put("mtu",preferences.mtu).put("auto_route",true).put("strict_route",preferences.strictRoute).put("stack",preferences.stack);
        if(preferences.udpTimeout>0)tun.put("udp_timeout",preferences.udpTimeout+"s");
        JSONArray rules=new JSONArray();if(preferences.sniff)rules.put(new JSONObject().put("action","sniff"));rules.put(new JSONObject().put("protocol","dns").put("action","hijack-dns"));if(preferences.blockUdp)rules.put(new JSONObject().put("network","udp").put("action","reject"));
        if(forceVpnApps)rules.put(forcedVpnMatch(preferences).put("action","route").put("outbound","proxy"));
        if(preferences.routingEnabled){if(!preferences.blockDomains.isEmpty())rules.put(domainRule(preferences.blockDomains,""));if(!preferences.proxyDomains.isEmpty())rules.put(domainRule(preferences.proxyDomains,"proxy"));if(!preferences.directDomains.isEmpty())rules.put(domainRule(preferences.directDomains,"direct"));}
        if(!preferences.excludedRoutes.isEmpty())rules.put(new JSONObject().put("ip_cidr",new JSONArray(preferences.excludedRoutes)).put("action","route").put("outbound","direct"));
        if(ru){rules.put(domainRule(RussianRules.directDomains(preferences),"direct"));rules.put(new JSONObject().put("rule_set",new JSONArray().put("geosite-category-ru").put("geoip-ru")).put("action","route").put("outbound","direct"));}
        if(preferences.bypassLan)rules.put(new JSONObject().put("ip_is_private",true).put("action","route").put("outbound","direct"));
        JSONObject route=new JSONObject().put("auto_detect_interface",true).put("default_domain_resolver","bootstrap")
            .put("rules",rules)
            .put("final","proxy");
        if(ru)route.put("rule_set",new JSONArray().put(localRules("geoip-ru",ruleFiles.geoip)).put(localRules("geosite-category-ru",ruleFiles.geosite)));
        JSONArray inbounds=new JSONArray();if(tunEnabled)inbounds.put(tun);
        if(!preferences.tunnelMode.equals("tun")){if(identity==null)throw new Exception("Не заданы данные локального прокси");String listen=preferences.proxyBindLan?"0.0.0.0":"127.0.0.1";inbounds.put(localInbound("socks",listen,preferences.socksPort,preferences.socksAuth,identity));inbounds.put(localInbound("http",listen,preferences.httpPort,preferences.httpAuth,identity));}
        JSONObject logging=new JSONObject().put("level",preferences.logLevel.equals("diagnostic")?"debug":"warn");if(preferences.logLevel.equals("none"))logging.put("disabled",true);
        return new JSONObject().put("log",logging).put("dns",dns).put("inbounds",inbounds)
            .put("outbounds",new JSONArray().put(proxy).put(new JSONObject().put("type","direct").put("tag","direct"))).put("route",route).toString();
    }
    private static JSONObject forcedVpnMatch(AppSettings preferences) throws JSONException {
        JSONObject match = new JSONObject().put("inbound", new JSONArray().put("tun-in"));
        if (!preferences.appMode.equals("include")) {
            match.put("package_name", new JSONArray(preferences.vpnPackages));
        }
        return match;
    }
    // Numeric endpoints need no domain resolver of their own: no bootstrap cycle or proxy detour.
    private static JSONObject directDns(String tag,String ip,String tlsName,boolean secure)throws JSONException{
        JSONObject server=new JSONObject().put("type",secure?"https":"udp").put("tag",tag).put("server",ip);
        if(secure)server.put("path","/dns-query").put("tls",new JSONObject().put("enabled",true).put("server_name",tlsName));
        return server;
    }
    private static JSONObject localRules(String tag,java.io.File file)throws JSONException{return new JSONObject().put("type","local").put("tag",tag).put("format","binary").put("path",file.getAbsolutePath());}
    private static JSONObject domainRule(java.util.Set<String> domains,String outbound)throws Exception{JSONArray normalized=new JSONArray();for(String domain:domains)normalized.put(NetworkRules.domain(domain));JSONObject rule=new JSONObject().put("domain_suffix",normalized).put("action",outbound.isEmpty()?"reject":"route");if(!outbound.isEmpty())rule.put("outbound",outbound);return rule;}
    private static JSONObject localInbound(String type,String host,int port,boolean auth,ProfileStore.ProxyIdentity identity)throws Exception{JSONObject inbound=new JSONObject().put("type",type).put("tag",type+"-local").put("listen",host).put("listen_port",port);if(auth)inbound.put("users",new JSONArray().put(new JSONObject().put("username",identity.user).put("password",identity.password)));return inbound;}
    static String probe(Profile profile,Sidecar sidecar,int port,String user,String password)throws Exception{
        return probe(profile,sidecar,port,user,password,new AppSettings());
    }
    static String probe(Profile profile,Sidecar sidecar,int port,String user,String password,AppSettings preferences)throws Exception{
        preferences.validate();
        profile.validate();JSONObject proxy=sidecar==null?new JSONObject(profile.config.toString()):new JSONObject().put("type","socks").put("server","127.0.0.1").put("server_port",sidecar.port).put("version","5").put("username",sidecar.username).put("password",sidecar.password);proxy.put("tag","proxy");
        return new JSONObject().put("log",new JSONObject().put("disabled",true)).put("inbounds",new JSONArray().put(new JSONObject().put("type","socks").put("listen","127.0.0.1").put("listen_port",port).put("users",new JSONArray().put(new JSONObject().put("username",user).put("password",password)))))
            .put("outbounds",new JSONArray().put(proxy).put(new JSONObject().put("type","direct").put("tag","direct"))).put("dns",new JSONObject().put("servers",new JSONArray().put(directDns("bootstrap",preferences.secureDirectDns?preferences.dnsIp:"1.1.1.1",preferences.dnsName,preferences.secureDirectDns))))
            .put("route",new JSONObject().put("default_domain_resolver","bootstrap").put("final","proxy")).toString();
    }
    static String probes(java.util.List<ProbeBatch.Node> nodes,AppSettings settings,String bootstrap)throws Exception{
        JSONArray inbounds=new JSONArray(),outbounds=new JSONArray(),rules=new JSONArray();int index=0;
        for(ProbeBatch.Node node:nodes){Profile profile=node.profile;profile.validate();String inbound="probe-"+index,outbound="proxy-"+index++;JSONObject proxy=node.sidecar==null?new JSONObject(profile.config.toString()):new JSONObject().put("type","socks").put("server","127.0.0.1").put("server_port",node.sidecar.port).put("version","5").put("username",node.sidecar.username).put("password",node.sidecar.password);proxy.put("tag",outbound);outbounds.put(proxy);
            inbounds.put(new JSONObject().put("type","socks").put("tag",inbound).put("listen","127.0.0.1").put("listen_port",node.port).put("users",new JSONArray().put(new JSONObject().put("username",node.user).put("password",node.password))));
            rules.put(new JSONObject().put("inbound",new JSONArray().put(inbound)).put("action","route").put("outbound",outbound));
        }
        return new JSONObject().put("log",new JSONObject().put("disabled",true)).put("inbounds",inbounds).put("outbounds",outbounds)
            .put("dns",new JSONObject().put("strategy",settings.dnsStrategy).put("servers",new JSONArray().put(new JSONObject().put("type","udp").put("tag","bootstrap").put("server",bootstrap))))
            .put("route",new JSONObject().put("auto_detect_interface",true).put("default_domain_resolver","bootstrap").put("rules",rules).put("final",outbounds.getJSONObject(0).getString("tag"))).toString();
    }
}
