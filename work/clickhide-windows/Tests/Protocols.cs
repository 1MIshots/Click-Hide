using System.Diagnostics;
using System.Net;
using System.Net.Sockets;
using System.Net.Security;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using ClickHide;

internal static partial class Tests
{
    static string Cert="",Key="";
    static JsonArray Lines(string text)=>Configuration.Array(text.Trim().Split('\n').Select(s=>s.TrimEnd('\r')).ToArray());
    sealed class HttpEndpoint:IAsyncDisposable
    {
        readonly TcpListener listener=new(IPAddress.Any,0);readonly CancellationTokenSource stop=new();
        public int Count;public readonly System.Collections.Concurrent.ConcurrentBag<string> Methods=new();public int Port{get;}
        public HttpEndpoint(){listener.Start();Port=((IPEndPoint)listener.LocalEndpoint).Port;_=Accept();}
        async Task Accept(){try{while(!stop.IsCancellationRequested){TcpClient client=await listener.AcceptTcpClientAsync(stop.Token);_=Serve(client);}}catch(OperationCanceledException){}catch(ObjectDisposedException){}}
        async Task Serve(TcpClient client){using(client)try{using var deadline=CancellationTokenSource.CreateLinkedTokenSource(stop.Token);deadline.CancelAfter(5000);Stream s=client.GetStream();using StreamReader reader=new(s,Encoding.ASCII,false,1024,true);string? request=await reader.ReadLineAsync(deadline.Token);if(request==null)return;while(await reader.ReadLineAsync(deadline.Token) is {Length:>0}){}Methods.Add(request.Split(' ')[0]);Interlocked.Increment(ref Count);await Task.Delay(75,deadline.Token);await s.WriteAsync(Encoding.ASCII.GetBytes(request.StartsWith("HEAD ")?"HTTP/1.1 200 OK\r\nContent-Length: 9999\r\nConnection: close\r\n\r\n":"HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"),deadline.Token);}catch{}}
        public ValueTask DisposeAsync(){stop.Cancel();listener.Stop();stop.Dispose();return ValueTask.CompletedTask;}
    }
    static async Task<string> Run(ProcessGroup group,string exe,params string[] args){NativeChild child=group.Start(Path.Combine(Product.Base,"vendor",exe),args,Path.Combine(Product.Base,"vendor"));Task<string> read=child.Output.ReadToEndAsync();await child.Process.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(20));string output=await read;if(child.Process.ExitCode!=0)throw new Exception(exe+": "+output);return output;}
    static async Task<(NativeChild Child,StringBuilder Log)> Server(ProcessGroup group,string exe,JsonObject config,string name)
    {
        string path=Path.Combine(Root,name+".json");File.WriteAllText(path,config.ToJsonString());
        NativeChild child=group.Start(Path.Combine(Product.Base,"vendor",exe),new[]{"run",exe=="xray.exe"?"-config":"-c",path},Path.Combine(Product.Base,"vendor"));StringBuilder logs=new();_=Task.Run(async()=>{while(await child.Output.ReadLineAsync() is string line)lock(logs)if(logs.Length<16000)logs.AppendLine(line);});await Task.Delay(450);Check(child.Alive,name+" server starts: "+(child.Alive?"":logs.ToString()));return(child,logs);
    }
    static async Task TestProfile(Node node,HttpEndpoint target,string label,string host="127.0.0.1",bool wrong=true,Preferences? custom=null)
    {
        Preferences settings=custom??new(){LogLevel="diagnostic",NoiseEnabled=node.Config["streamSettings"]?["network"]?.ToString()=="kcp",NoisePacket="1-32",NoiseDelayMin=0,NoiseDelayMax=0};List<string> logs=new();int before=target.Count;
        foreach(string method in new[]{"GET","HEAD"})for(int cycle=0;cycle<2;cycle++)
        {
            NativeSession session=new(s=>logs.Add(s));int port=0;
            try{await session.StartAsync(node,settings,false,CancellationToken.None,true);port=session.Port;long elapsed=await Probe.Get(port,session.User,session.Password,host,target.Port,"/fixture",7000,CancellationToken.None,false,method);Check(elapsed>=70,label+" carries Proxy "+method+" including server response (cycle "+(cycle+1)+")");await RejectAsync(async()=>await Probe.Get(port,session.User,"wrong-local-secret",host,target.Port,"/forbidden",600,CancellationToken.None,false),label+" refuses unauthenticated access to its loopback proxy");}
            catch{Console.WriteLine(string.Join('\n',logs));throw;}
            finally{await session.DisposeAsync();}
            bool closed=false;for(int retry=0;retry<20;retry++){using TcpClient client=new();try{await client.ConnectAsync(IPAddress.Loopback,port);await Task.Delay(50);}catch(SocketException){closed=true;break;}}Check(closed,label+" releases its listener and owned children after disconnect");
        }
        Check(target.Count==before+4,label+" delivers requests through the protocol, with no direct fallback");
        if(wrong)
        {
            Node bad=JsonSerializer.Deserialize<Node>(JsonSerializer.Serialize(node))!;
            if(bad.Kind=="xray"){JsonObject server=bad.Config["settings"]![bad.Config.S("protocol")=="vless"?"vnext":"servers"]![0]!.AsObject();if(bad.Config.S("protocol")=="vless")server["users"]![0]!["id"]=Guid.NewGuid().ToString();else server["password"]="wrong-fixture-secret";}
            else if(bad.Kind=="mieru")bad.Config["profiles"]![0]!["user"]!["password"]="wrong-fixture-secret";
            else bad.Config["password"]="wrong-fixture-secret";
            before=target.Count;await using NativeSession invalid=new(_=>{});await invalid.StartAsync(bad,settings,false,CancellationToken.None,true);
            await RejectAsync(async()=>await Probe.Get(invalid.Port,invalid.User,invalid.Password,host,target.Port,"/bad-auth",900,CancellationToken.None,false),label+" rejects wrong remote credentials");Check(target.Count==before,label+" failed authentication never reaches the target");
        }
    }
    static async Task Protocols()
    {
        using RSA rsa=RSA.Create(2048);CertificateRequest request=new("CN=localhost",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
        request.CertificateExtensions.Add(new X509BasicConstraintsExtension(true,false,0,true));request.CertificateExtensions.Add(new X509KeyUsageExtension(X509KeyUsageFlags.DigitalSignature|X509KeyUsageFlags.KeyCertSign|X509KeyUsageFlags.KeyEncipherment,true));SubjectAlternativeNameBuilder san=new();san.AddDnsName("localhost");san.AddIpAddress(IPAddress.Loopback);request.CertificateExtensions.Add(san.Build());
        using X509Certificate2 certificate=request.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-1),DateTimeOffset.UtcNow.AddDays(3));Cert=certificate.ExportCertificatePem();Key=rsa.ExportPkcs8PrivateKeyPem();
        await using HttpEndpoint endpoint=new();using ProcessGroup fixtures=new();
        try
        {
            JsonObject tls=new(){["enabled"]=true,["certificate"]=Lines(Cert),["key"]=Lines(Key)};JsonArray ins=new();List<Node> profiles=new();
            foreach(string kind in new[]{"anytls","hysteria2","tuic","naive","naive-quic"})
            {
                int port=NativeSession.FreePort();bool naive=kind.StartsWith("naive");JsonObject inbound=new(){["type"]=naive?"naive":kind,["listen"]="127.0.0.1",["listen_port"]=port,["tls"]=tls.Copy()};
                inbound["users"]=new JsonArray(kind=="tuic"?new JsonObject{["uuid"]=Id,["password"]="fixture-secret"}:naive?new JsonObject{["username"]="fixture",["password"]="fixture-secret"}:new JsonObject{["name"]="fixture",["password"]="fixture-secret"});if(naive)inbound["network"]=kind=="naive-quic"?"udp":"tcp";
                ins.Add(inbound);string scheme=kind=="naive-quic"?"naive+quic":kind=="naive"?"naive+https":kind;
                Node n=Parser.Parse(scheme+"://"+(kind=="tuic"?Id+":":naive?"fixture:":"")+"fixture-secret@127.0.0.1:"+port+"?sni="+(kind=="naive-quic"?"127.0.0.1":"localhost")+"#"+kind)[0];n.Config["tls"]!["certificate"]=Lines(Cert);profiles.Add(n);
            }
            var native=await Server(fixtures,"sing-box.exe",new(){["log"]=new JsonObject{["level"]="warn"},["inbounds"]=ins,["outbounds"]=new JsonArray(new JsonObject{["type"]="direct"})},"native-fixtures");
            foreach(Node node in profiles.Where(n=>Family=="all"||Family=="native"))try{await TestProfile(node,endpoint,node.Name);}catch{Console.WriteLine(native.Log);throw;}
            JsonArray xins=new();List<Node> xrays=new();foreach(string protocol in new[]{"vless","trojan"})foreach(string transport in new[]{"tcp","grpc","xhttp","kcp"})
            {
                int port=NativeSession.FreePort();JsonObject stream=new(){["network"]=transport,["security"]="tls",["tlsSettings"]=new JsonObject{["certificates"]=new JsonArray(new JsonObject{["certificate"]=Lines(Cert),["key"]=Lines(Key)})}};
                if(transport=="kcp")stream["kcpSettings"]=new JsonObject();if(transport=="grpc")stream["grpcSettings"]=new JsonObject{["serviceName"]="fixture"};if(transport=="xhttp")stream["xhttpSettings"]=new JsonObject{["path"]="/fixture"};
                JsonObject settings=new(){["clients"]=new JsonArray(protocol=="vless"?new JsonObject{["id"]=Id}:new JsonObject{["password"]="fixture-secret"})};if(protocol=="vless")settings["decryption"]="none";
                xins.Add(new JsonObject{["listen"]="127.0.0.1",["port"]=port,["protocol"]=protocol,["settings"]=settings,["streamSettings"]=stream});
                Node node=Parser.Parse(protocol+"://"+(protocol=="vless"?Id:"fixture-secret")+"@127.0.0.1:"+port+"?security=tls&sni=localhost&type="+transport+(transport=="grpc"?"&serviceName=fixture":transport=="xhttp"?"&path=%2Ffixture&mode=packet-up":"")+"#"+protocol+"-"+transport)[0];
                node.Config["streamSettings"]!["tlsSettings"]!["certificates"]=new JsonArray(new JsonObject{["usage"]="verify",["certificate"]=Lines(Cert)});xrays.Add(node);
            }
            JsonObject direct=new(){["protocol"]="freedom",["settings"]=new JsonObject{["finalRules"]=new JsonArray(new JsonObject{["action"]="allow",["network"]="tcp",["ip"]=Configuration.Array("127.0.0.1/32"),["port"]=endpoint.Port.ToString()})}};
            var xray=await Server(fixtures,"xray.exe",new(){["log"]=new JsonObject{["loglevel"]="warning"},["inbounds"]=xins,["outbounds"]=new JsonArray(direct)},"xray-fixtures");
            foreach(Node node in xrays.Where(n=>Family=="all"||Family=="xray"))try{await TestProfile(node,endpoint,node.Name);}catch{Console.WriteLine(xray.Log);throw;}
            if(Family=="all"||Family=="xray")
            {
                await TestProfile(xrays.First(n=>n.Name=="vless-tcp"),endpoint,"TLS with fragmentation",custom:new(){FragmentEnabled=true,LogLevel="diagnostic"});
                await TestProfile(xrays.First(n=>n.Name=="vless-grpc"),endpoint,"gRPC with Mux",custom:new(){MuxEnabled=true,LogLevel="diagnostic"});
            }
            foreach(Node node in profiles.Concat(xrays).Where(n=>Family=="all"||Family=="config"))foreach(bool ru in new[]{false,true})foreach(bool ipv6 in new[]{false,true})
            {
                JsonObject config=Configuration.Sing(node,new(){RuDirect=ru,Ipv6=ipv6},NativeSession.FreePort(),"user","secret",Path.Combine(Product.Base,"Assets","rules"),Path.Combine(Product.Base,"vendor"),node.Kind=="xray"?23456:0,"side","side-secret",true);
                string path=Path.Combine(Root,"config-check.json");File.WriteAllText(path,config.ToJsonString());await Run(fixtures,"sing-box.exe","check","-c",path);Check(true,node.Name+" TUN config check: RU="+ru+" IPv6="+ipv6);
            }
            if(Family=="all"||Family=="reality")await Reality(fixtures,endpoint,certificate);
            if(Family=="all"||Family=="mieru")await MieruFixture();
        }
        finally{await fixtures.StopAsync();foreach(string file in Directory.EnumerateFiles(Root,"*fixtures.json"))File.Delete(file);File.Delete(Path.Combine(Root,"config-check.json"));}
    }
    static async Task Reality(ProcessGroup fixtures,HttpEndpoint endpoint,X509Certificate2 certificate)
    {
        string generated=await Run(fixtures,"xray.exe","x25519");string privateKey="",publicKey="";foreach(string line in generated.Split('\n')){if(line.StartsWith("PrivateKey:"))privateKey=line.Split(':',2)[1].Trim();if(line.StartsWith("Password (PublicKey):"))publicKey=line.Split(':',2)[1].Trim();}
        Check(privateKey.Length>0&&publicKey.Length>0,"Reality ephemeral fixture key generation");
        int port=NativeSession.FreePort();
        await Server(fixtures,"sing-box.exe",new(){["log"]=new JsonObject{["level"]="error"},["inbounds"]=new JsonArray(new JsonObject{["type"]="anytls",["listen"]="127.0.0.1",["listen_port"]=port,["users"]=new JsonArray(new JsonObject{["name"]="target",["password"]="target-secret"}),["tls"]=new JsonObject{["enabled"]=true,["alpn"]=Configuration.Array("h2","http/1.1"),["certificate"]=Lines(Cert),["key"]=Lines(Key)}}),["outbounds"]=new JsonArray(new JsonObject{["type"]="direct"})},"reality-target-fixtures");
        JsonArray ins=new();List<Node> profiles=new();foreach(string transport in new[]{"grpc","xhttp"})
        {
            int listen=NativeSession.FreePort();JsonObject stream=new(){["network"]=transport,["security"]="reality",["realitySettings"]=new JsonObject{["target"]="127.0.0.1:"+port,["serverNames"]=Configuration.Array("localhost"),["privateKey"]=privateKey,["shortIds"]=Configuration.Array("0123456789abcdef")}};if(transport=="kcp")stream["kcpSettings"]=new JsonObject();if(transport=="grpc")stream["grpcSettings"]=new JsonObject{["serviceName"]="fixture"};else stream["xhttpSettings"]=new JsonObject{["path"]="/fixture"};ins.Add(new JsonObject{["listen"]="127.0.0.1",["port"]=listen,["protocol"]="vless",["settings"]=new JsonObject{["decryption"]="none",["clients"]=new JsonArray(new JsonObject{["id"]=Id})},["streamSettings"]=stream});profiles.Add(Parser.Parse("vless://"+Id+"@127.0.0.1:"+listen+"?security=reality&sni=localhost&fp=chrome&pbk="+publicKey+"&sid=0123456789abcdef&type="+transport+(transport=="grpc"?"&serviceName=fixture":"&path=%2Ffixture&mode=packet-up")+"#Reality-"+transport)[0]);
        }
        try{var fixture=await Server(fixtures,"xray.exe",new(){["log"]=new JsonObject{["loglevel"]="warning"},["inbounds"]=ins,["outbounds"]=new JsonArray(new JsonObject{["protocol"]="freedom",["settings"]=new JsonObject{["finalRules"]=new JsonArray(new JsonObject{["action"]="allow",["network"]="tcp",["ip"]=Configuration.Array("127.0.0.1/32"),["port"]=endpoint.Port.ToString()})}})},"reality-fixtures");foreach(Node n in profiles)try{await TestProfile(n,endpoint,n.Name);}catch{Console.WriteLine(fixture.Log);throw;}}finally{}
    }
    static async Task MieruFixture()
    {
        string info=Path.Combine(Root,"mita-info.json"),counter=Path.Combine(Root,"mita-count.txt");
        if(!File.Exists(info)){Console.WriteLine("SKIP Mieru live server: run Tests/mita_fixture.py in WSL first");return;}
        JsonObject data=JsonNode.Parse(File.ReadAllText(info))!.AsObject();string host=data.S("host");
        foreach(string transport in new[]{"TCP","UDP"})
        {
            Node node=Parser.Parse("mierus://fixture-user:fixture-secret@"+host+"?profile=qa&port="+data.I(transport.ToLowerInvariant())+"&protocol="+transport+"#Mieru-"+transport)[0];
            int before=int.Parse(File.ReadAllText(counter));
            foreach(string method in new[]{"GET","HEAD"})for(int cycle=0;cycle<2;cycle++)
            {
                List<string> logs=new();await using NativeSession session=new(s=>logs.Add(s));
                try{await session.StartAsync(node,new(){LogLevel="diagnostic"},false,CancellationToken.None,true);long delay=await Probe.Get(session.Port,session.User,session.Password,host,data.I("http"),"/fixture",7000,CancellationToken.None,false,method);Check(delay>=70,"Mieru "+transport+" carries Proxy "+method+" via Linux Mita (cycle "+(cycle+1)+")");}
                catch{Console.WriteLine(string.Join('\n',logs));throw;}
            }
            Check(int.Parse(File.ReadAllText(counter))==before+4,"Mieru "+transport+" endpoint receives all GET and HEAD requests");
            node.Config["profiles"]![0]!["user"]!["password"]="wrong-fixture-secret";before=int.Parse(File.ReadAllText(counter));
            await using NativeSession invalid=new(_=>{});await invalid.StartAsync(node,new(),false,CancellationToken.None,true);
            await RejectAsync(async()=>await Probe.Get(invalid.Port,invalid.User,invalid.Password,host,data.I("http"),"/wrong",900,CancellationToken.None,false),"Mieru "+transport+" rejects wrong credentials");Check(int.Parse(File.ReadAllText(counter))==before,"Mieru "+transport+" does not fall back to direct");
        }
    }

}



