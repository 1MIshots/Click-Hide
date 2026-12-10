using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json.Nodes;

namespace ClickHide;
internal static class Configuration
{
    internal static string PhysicalDns(string fallback)
    {
        try
        {
            foreach(NetworkInterface nic in NetworkInterface.GetAllNetworkInterfaces())
            {
                if(nic.OperationalStatus!=OperationalStatus.Up||nic.Name.Equals("ClickHide",StringComparison.OrdinalIgnoreCase)||nic.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel)continue;
                IPInterfaceProperties info=nic.GetIPProperties();
                if(!info.GatewayAddresses.Any(g=>g.Address.AddressFamily==AddressFamily.InterNetwork&&!g.Address.Equals(IPAddress.Any)))continue;
                IPAddress? dns=info.DnsAddresses.FirstOrDefault(a=>a.AddressFamily==AddressFamily.InterNetwork&&!IPAddress.IsLoopback(a)&&!a.Equals(IPAddress.Any));
                if(dns!=null)return dns.ToString();
            }
        }
        catch(NetworkInformationException){}catch(System.Security.SecurityException){}
        return fallback;
    }
    public static JsonArray Array(params string[] strings)=>new(strings.Select(x=>(JsonNode?)JsonValue.Create(x)).ToArray());
    private static JsonObject Pick(JsonObject? source,params string[] keys){JsonObject result=new();if(source!=null)foreach(string key in keys)if(source[key]!=null)result[key]=source[key]!.DeepClone();return result;}
    // Reconstruct privileged sidecar configs from allowed data, not arbitrary imported JSON.
    public static JsonObject XrayOutbound(Node node){JsonObject source=node.Config,stream=source["streamSettings"]!.AsObject();string protocol=source.S("protocol"),network=stream.S("network","tcp"),security=stream.S("security");JsonObject server=source["settings"]![protocol=="vless"?"vnext":"servers"]![0]!.AsObject();JsonObject remote=Pick(server,"address","port");if(protocol=="vless")remote["users"]=new JsonArray(Pick(server["users"]![0]!.AsObject(),"id","encryption","flow"));else remote["password"]=server.S("password");JsonObject transport=new(){["network"]=network,["security"]=security};if(security=="tls")transport["tlsSettings"]=Pick(stream["tlsSettings"] as JsonObject,"serverName","fingerprint","alpn");if(security=="tls"&&stream["tlsSettings"]?["certificates"] is JsonArray certs){transport["tlsSettings"]!["certificates"]=new JsonArray(certs.Select(c=>(JsonNode?)new JsonObject{["usage"]="verify",["certificate"]=c?["certificate"]?.DeepClone()}).ToArray());}else if(security!="tls") transport["realitySettings"]=Pick(stream["realitySettings"] as JsonObject,"serverName","fingerprint","publicKey","password","shortId","spiderX");
        if(network=="kcp")transport["kcpSettings"]=Pick(stream["kcpSettings"] as JsonObject,"mtu","tti","uplinkCapacity","downlinkCapacity","cwndMultiplier","maxSendingWindow");
        if(network=="grpc")transport["grpcSettings"]=Pick(stream["grpcSettings"] as JsonObject,"serviceName","multiMode","authority");
        if(network=="xhttp"){JsonObject? x=stream["xhttpSettings"] as JsonObject;JsonObject clean=Pick(x,"host","path","mode");if(x?["extra"] is JsonObject extra){if(extra["downloadSettings"]!=null)throw new Exception("Отдельный downloadSettings XHTTP пока не поддерживается в Windows-бете");clean["extra"]=Pick(extra,"headers","xPaddingBytes","noGRPCHeader","noSSEHeader","scMaxEachPostBytes","scMinPostsIntervalMs","scMaxBufferedPosts","scStreamUpServerSecs","xmux");}transport["xhttpSettings"]=clean;}
        if(network=="ws")transport["wsSettings"]=Pick(stream["wsSettings"] as JsonObject,"path","headers","maxEarlyData","earlyDataHeaderName");if(network=="httpupgrade")transport["httpupgradeSettings"]=Pick(stream["httpupgradeSettings"] as JsonObject,"host","path");
        return new(){["protocol"]=protocol,["tag"]="proxy",["settings"]=new JsonObject{[protocol=="vless"?"vnext":"servers"]=new JsonArray(remote)},["streamSettings"]=transport};
    }
    public static JsonObject Xray(Node node,Preferences settings,int port,string user,string password)
    {
        settings.Validate();JsonObject outbound=XrayOutbound(node),stream=outbound["streamSettings"]!.AsObject();JsonArray outbounds=new(outbound);
        if(settings.MuxEnabled)
        {
            string flow=outbound["settings"]?["vnext"]?[0]?["users"]?[0]?["flow"]?.ToString()??"";
            if(stream.S("network")=="xhttp"||flow.Length>0)throw new Exception("Mux не применяется к XHTTP и XTLS Flow. Выключите Mux для этого сервера.");
            outbound["mux"]=new JsonObject{["enabled"]=true,["concurrency"]=settings.MuxTcp,["xudpConcurrency"]=settings.MuxUdp,["xudpProxyUDP443"]=settings.MuxQuic};
        }
        if(settings.NoiseEnabled&&stream.S("network")!="kcp")throw new Exception("Шумы Xray требуют UDP-транспорта mKCP. Для TCP, gRPC и XHTTP выключите шумы; HY2/TUIC используют другое ядро.");
        if(settings.FragmentEnabled||settings.NoiseEnabled)
        {
            if(settings.FragmentEnabled&&stream.S("network")=="kcp")throw new Exception("TCP-фрагментация не применяется к UDP-транспорту");
            JsonObject sockopt=stream["sockopt"] as JsonObject??new();stream["sockopt"]=sockopt;sockopt["dialerProxy"]="fragment";
            JsonObject options=new();
            if(settings.FragmentEnabled)options["fragment"]=new JsonObject{["packets"]=settings.FragmentPackets,["length"]=settings.FragmentMin+"-"+settings.FragmentMax,["interval"]=settings.FragmentDelayMin+"-"+settings.FragmentDelayMax,["maxSplit"]=settings.FragmentSplitMin+"-"+settings.FragmentSplitMax};
            if(settings.NoiseEnabled)options["noises"]=new JsonArray(new JsonObject{["type"]=settings.NoiseType,["packet"]=settings.NoisePacket,["delay"]=settings.NoiseDelayMin+"-"+settings.NoiseDelayMax,["applyTo"]="ip"});
            outbounds.Add(new JsonObject{["protocol"]="freedom",["tag"]="fragment",["settings"]=options});
        }
        return new(){["log"]=new JsonObject{["access"]=settings.LogLevel=="diagnostic"?"":"none",["loglevel"]=settings.LogLevel=="none"?"none":settings.LogLevel=="diagnostic"?"debug":"error"},["inbounds"]=new JsonArray(new JsonObject{["listen"]="127.0.0.1",["port"]=port,["protocol"]="socks",["settings"]=new JsonObject{["auth"]="password",["udp"]=true,["accounts"]=new JsonArray(new JsonObject{["user"]=user,["pass"]=password})}}),["outbounds"]=outbounds};
    }
    public static JsonObject Mieru(Node node,int port,string user,string password){JsonArray profiles=new();foreach(var item in node.Config["profiles"]!.AsArray()){JsonObject original=item!.AsObject();JsonArray servers=new();foreach(var server in original["servers"]!.AsArray()){JsonObject clean=Pick(server!.AsObject(),"domainName","ipAddress");clean["portBindings"]=new JsonArray(server["portBindings"]!.AsArray().Select(x=>(JsonNode?)Pick(x!.AsObject(),"port","portRange","protocol")).ToArray());servers.Add(clean);}JsonObject profile=Pick(original,"profileName","mtu","handshakeMode","multiplexing","trafficPattern");profile["user"]=Pick(original["user"]!.AsObject(),"name","password","hashedPassword");profile["servers"]=servers;profiles.Add(profile);}return new(){["profiles"]=profiles,["activeProfile"]=node.Config.S("activeProfile",profiles[0]!["profileName"]!.ToString()),["rpcPort"]=0,["socks5Port"]=port,["socks5ListenLAN"]=false,["socks5Authentication"]=new JsonArray(new JsonObject{["user"]=user,["password"]=password}),["loggingLevel"]="ERROR"};}
    public static JsonObject DirectOutbound(Node node){JsonObject clean=Pick(node.Config,"type","server","server_port","server_ports","username","password","obfs","quic","extra_headers","insecure_concurrency","up_mbps","down_mbps","uuid","congestion_control","udp_relay_mode","udp_over_stream","zero_rtt_handshake","heartbeat");clean["tag"]="proxy";clean["tls"]=Pick(node.Config["tls"] as JsonObject,"enabled","server_name","certificate","alpn");return clean;}
    public static JsonObject Sing(Node node,Preferences settings,int listen,string user,string password,string rulesRoot,string vendorRoot,int sidecar=0,string sideUser="",string sidePassword="",bool tun=true,bool probe=false)
    {
        settings.Validate();Parser.Validate(node);JsonObject proxy=sidecar>0?new(){["type"]="socks",["tag"]="proxy",["version"]="5",["server"]="127.0.0.1",["server_port"]=sidecar,["username"]=sideUser,["password"]=sidePassword}:DirectOutbound(node);
        tun=tun&&(probe||settings.TunEnabled);
        string ip=settings.Dns=="google"?"8.8.8.8":settings.Dns=="quad9"?"9.9.9.9":"1.1.1.1",sni=settings.Dns=="google"?"dns.google":settings.Dns=="quad9"?"dns.quad9.net":"cloudflare-dns.com";
        JsonObject DirectDns(string tag,string address,string name)=>settings.SecureDirectDns&&!probe?new(){["type"]="https",["tag"]=tag,["server"]=address,["path"]="/dns-query",["tls"]=new JsonObject{["enabled"]=true,["server_name"]=name}}:new(){["type"]="udp",["tag"]=tag,["server"]=address};
        JsonObject dns=new(){["servers"]=new JsonArray(new JsonObject{["type"]="https",["tag"]="remote",["server"]=ip,["path"]="/dns-query",["tls"]=new JsonObject{["enabled"]=true,["server_name"]=sni},["detour"]="proxy"},DirectDns("bootstrap",probe?PhysicalDns(ip):ip,sni)),["final"]="remote",["strategy"]=settings.Ipv6?"prefer_ipv4":"ipv4_only"};
        JsonArray routeRules=new();
        if(!probe)
        {
            // A probe's outer UDP/TLS transport must leave through the physical network,
            // before sniffing, DNS interception or IPv6 filtering of user traffic.
            if(tun)routeRules.Add(new JsonObject{["process_path"]=Array(new[]{"xray.exe","mieru.exe","sing-box.exe"}.SelectMany(exe=>new[]{Path.Combine(vendorRoot,exe),Path.Combine(Product.Base,"vendor",exe)}).Distinct(StringComparer.OrdinalIgnoreCase).ToArray()),["action"]="route",["outbound"]="direct"});
            routeRules.Add(new JsonObject{["action"]="sniff"});routeRules.Add(new JsonObject{["protocol"]="dns",["action"]="hijack-dns"});
            if(tun&&!settings.Ipv6)routeRules.Add(new JsonObject{["ip_version"]=6,["action"]="reject"});
        }

        JsonObject route=new(){["auto_detect_interface"]=true,["default_domain_resolver"]="bootstrap",["rules"]=routeRules,["final"]="proxy"};
        bool appRouting=!probe&&tun&&settings.AppRouting;
        var appRules=appRouting?new[]{
            (Paths:AppRules.Executables(settings.DirectApps,settings.VpnApps),Outbound:"direct",Dns:"bootstrap"),
            (Paths:AppRules.Executables(settings.VpnApps,settings.DirectApps),Outbound:"proxy",Dns:"remote")
        }:null;
        if(appRules!=null){
            foreach(var entry in appRules)if(entry.Paths.Length>0)routeRules.Add(new JsonObject{
                ["process_path_regex"]=Array(entry.Paths.Select(AppRules.MatchPath).ToArray()),["action"]="route",["outbound"]=entry.Outbound});
            if(settings.DefaultAppRoute=="direct")route["final"]="direct";
        }
        bool ru=!probe&&settings.RuDirect&&File.Exists(Path.Combine(rulesRoot,"geoip-ru.srs"))&&File.Exists(Path.Combine(rulesRoot,"geosite-category-ru.srs"));
        if(ru){string[] domains=new[]{"ru","xn--p1ai"}.Concat(settings.Domains()).Distinct().ToArray();routeRules.Add(new JsonObject{["domain_suffix"]=Array(domains),["action"]="route",["outbound"]="direct"});routeRules.Add(new JsonObject{["rule_set"]=Array("geosite-category-ru","geoip-ru"),["action"]="route",["outbound"]="direct"});route["rule_set"]=new JsonArray(new JsonObject{["type"]="local",["tag"]="geoip-ru",["format"]="binary",["path"]=Path.Combine(rulesRoot,"geoip-ru.srs")},new JsonObject{["type"]="local",["tag"]="geosite-category-ru",["format"]="binary",["path"]=Path.Combine(rulesRoot,"geosite-category-ru.srs")});dns["servers"]!.AsArray().Add(DirectDns("ru-dns","77.88.8.8","common.dot.dns.yandex.net"));dns["rules"]=new JsonArray(new JsonObject{["domain_suffix"]=Array(domains),["action"]="route",["server"]="ru-dns"},new JsonObject{["rule_set"]=Array("geosite-category-ru"),["action"]="route",["server"]="ru-dns"});}
        if(appRules!=null){JsonArray list=new();foreach(var entry in appRules)if(entry.Paths.Length>0)list.Add(new JsonObject{["process_path_regex"]=Array(entry.Paths.Select(AppRules.MatchPath).ToArray()),["action"]="route",["server"]=entry.Dns});if(dns["rules"] is JsonArray oldRules)foreach(JsonNode? rule in oldRules)list.Add(rule?.DeepClone());dns["rules"]=list;if(settings.DefaultAppRoute=="direct")dns["final"]="bootstrap";}
        if(!probe&&settings.LanDirect)routeRules.Add(new JsonObject{["ip_is_private"]=true,["action"]="route",["outbound"]="direct"});
        JsonArray inbounds=new();if(tun){JsonArray addresses=Array("172.31.255.1/30","fdfe:dcba:9876::1/126");inbounds.Add(new JsonObject{["type"]="tun",["tag"]="tun-in",["interface_name"]="ClickHide",["address"]=addresses,["mtu"]=settings.Mtu,["auto_route"]=true,["strict_route"]=true,["stack"]=settings.Stack});}
        if(probe||!tun||settings.ProxyEnabled)inbounds.Add(new JsonObject{["type"]="mixed",["tag"]="local",["listen"]="127.0.0.1",["listen_port"]=listen,["users"]=new JsonArray(new JsonObject{["username"]=user,["password"]=password})});
        JsonObject logging=probe||settings.LogLevel=="none"?new(){["disabled"]=true}:new(){["level"]=settings.LogLevel=="diagnostic"?"debug":"warn"};
        return new(){["log"]=logging,["dns"]=dns,["inbounds"]=inbounds,["outbounds"]=new JsonArray(proxy,new JsonObject{["type"]="direct",["tag"]="direct"}),["route"]=route};
    }
}


