using System.IO.Compression;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Windows.Media;
using ClickHide;

internal static partial class Tests
{
    static async Task FatalStartup()
    {
        Node mieru=Parser.Parse("mierus://fixture-user:fixture-secret@127.0.0.1?profile=qa&port=45321&protocol=TCP#Mieru")[0];
        await using(var local=new NativeSession(_=>{})){
            using var deadline=new CancellationTokenSource(TimeSpan.FromSeconds(25));
            await local.StartAsync(mieru,new(),false,deadline.Token,true);
            Check(local.Port>0&&!local.Fault.Task.IsCompleted,"Mieru and sing-box both acquire their own loopback listeners");
        }
        // A native bind failure is deterministic; TUN privileges depend on the host driver.
        using System.Net.Sockets.TcpListener occupied=new(System.Net.IPAddress.Loopback,0);occupied.Start();int port=((System.Net.IPEndPoint)occupied.LocalEndpoint).Port;
        Check(LoopbackListener.OwnedBy(port,Environment.ProcessId)&&!LoopbackListener.OwnedBy(port,0),
            "Readiness requires the expected process to own the loopback listener");
        await using NativeSession session=new(_=>{});Node node=Parser.Parse("anytls://fixture-secret@127.0.0.1:45321?sni=localhost#Startup-fixture")[0];
        using CancellationTokenSource timeout=new(TimeSpan.FromSeconds(30));
        try{await session.StartAsync(node,new(){RuDirect=false,TunnelMode="proxy",ProxyPort=port},false,timeout.Token);throw new Exception("Native core unexpectedly bound an occupied proxy port");}
        catch(System.IO.IOException error){Check(error.Message.Contains("sing-box.exe")&&error.Message.Contains("FATAL")&&!error.Message.Contains("fixture-secret"),"Native startup failure contains redacted FATAL and executable name");}
    }
    static async Task BrokerLifecycle()
    {
        string name="ClickHide.Tests."+Guid.NewGuid().ToString("N");
        using var server=new System.IO.Pipes.NamedPipeServerStream(name,System.IO.Pipes.PipeDirection.InOut,1,System.IO.Pipes.PipeTransmissionMode.Byte,System.IO.Pipes.PipeOptions.Asynchronous|System.IO.Pipes.PipeOptions.CurrentUserOnly);
        using var client=new System.IO.Pipes.NamedPipeClientStream(".",name,System.IO.Pipes.PipeDirection.InOut,System.IO.Pipes.PipeOptions.Asynchronous);
        Task connection=server.WaitForConnectionAsync();await client.ConnectAsync();await connection;
        using PipeChannel ui=new(server),worker=new(client);using CancellationTokenSource timeout=new(TimeSpan.FromSeconds(50));
        List<NativeSession> observed=new();Task<int> serve=Broker.Serve(worker,"test-nonce",false,timeout.Token,s=>observed.Add(s));Node node=Parser.Parse("anytls://fixture@127.0.0.1:45321?sni=localhost#Broker-fixture")[0];
        JsonObject Command(string command)=>new(){["command"]=command,["nonce"]="test-nonce",["profile"]=JsonSerializer.SerializeToNode(node,Product.Json),["settings"]=JsonSerializer.SerializeToNode(new Preferences{RuDirect=false,TunnelMode="proxy",ProxyPort=NativeSession.FreePort()},Product.Json)};
        async Task<JsonObject> Until(string kind){while(true){JsonObject m=await ui.Receive(timeout.Token);if(m.S("kind")==kind)return m;if(m.S("kind")=="error")throw new Exception(m.S("text"));}}
        for(int cycle=0;cycle<3;cycle++)
        {
            await ui.Send(Command("connect"));await Until("ready");Check(true,"Same broker starts connection cycle "+cycle);
            await ui.Send(new(){["command"]="disconnect"});await Until("idle");Check(!serve.IsCompleted,"Disconnect retains authorized broker cycle "+cycle);
        }
        await ui.Send(Command("connect"));await Until("ready");int previousPort=observed[^1].Port;
        // A known startup failure is reported, but a retry can reuse the same authorized worker.
        Node bad=Sample();bad.Config["streamSettings"]!["network"]="xhttp";
        var request=Command("connect");request["profile"]=JsonSerializer.SerializeToNode(bad,Product.Json);request["settings"]=JsonSerializer.SerializeToNode(new Preferences{MuxEnabled=true,TunnelMode="proxy"},Product.Json);
        await ui.Send(request);JsonObject failure=await Until("connect-error");Check(failure.S("text").Contains("Mux"),"Startup rejection includes its cause instead of losing the broker");
        using(var oldProxy=new System.Net.Sockets.TcpClient()){await oldProxy.ConnectAsync(System.Net.IPAddress.Loopback,previousPort,timeout.Token);Check(failure.B("kept")&&oldProxy.Connected,"Failed preparation keeps the previous VPN core listening");}
        await ui.Send(Command("connect"));await Until("ready");Check(!serve.IsCompleted,"Retry after startup rejection reuses the existing broker");
        using(var oldProxy=new System.Net.Sockets.TcpClient())await RejectAsync(async()=>await oldProxy.ConnectAsync(System.Net.IPAddress.Loopback,previousPort,timeout.Token),"Successful switch releases the previous core listener");
        await ui.Send(new(){["command"]="stop"});Check(await serve.WaitAsync(TimeSpan.FromSeconds(15))==0,"Application exit closes the retained broker and its children");
    }
    static void ReleaseUnit()
    {
        Preferences empty=JsonSerializer.Deserialize<Preferences>("{}")!;empty.Validate();Check(!empty.FragmentEnabled&&!empty.MuxEnabled&&!empty.NoiseEnabled,"Old settings keep all transport tweaks disabled");
        Node sample=Sample();Preferences enabled=new(){FragmentEnabled=true,MuxEnabled=true,MuxTcp=-1,MuxUdp=1024,MuxQuic="skip"};
        JsonObject config=Configuration.Xray(sample,enabled,34565,"test","secret");
        Check(config["outbounds"]![0]!["mux"]!["xudpProxyUDP443"]!.ToString()=="skip"&&config["outbounds"]![1]!["settings"]!["fragment"]!["maxSplit"]!.ToString()=="100-200","Fragment ranges and QUIC/Mux policy reach Xray JSON");
        Reject(()=>new Preferences{FragmentSplitMin=0}.Validate(),"Zero fragment split count rejected");Reject(()=>new Preferences{NoisePacket="0-8192"}.Validate(),"Zero-length random noise rejected");Reject(()=>new Preferences{MuxUdp=1025}.Validate(),"XUDP upper bound validated");
        Reject(()=>Configuration.Xray(sample,new(){NoiseEnabled=true},34565,"test","secret"),"TCP profiles cannot silently pretend to send UDP noise");
        sample.Config["streamSettings"]!["network"]="xhttp";Reject(()=>Configuration.Xray(sample,new(){MuxEnabled=true},34565,"test","secret"),"XHTTP cannot enable incompatible Mux");
        string temp=Path.Combine(Root,"installer-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(temp);
        try
        {
            foreach(string bad in new[]{"../escape","ClickHide/../escape","ClickHide/C:/escape","ClickHide/NUL.txt","ClickHide/hidden.","ClickHide/a/../../escape"})
            {
                using MemoryStream archive=new();using(var zip=new ZipArchive(archive,ZipArchiveMode.Create,true)){using StreamWriter writer=new(zip.CreateEntry(bad).Open());writer.Write("bad");}archive.Position=0;
                Reject(()=>Installer.Extract(archive,temp),"Installer rejects path "+bad);
            }
            using MemoryStream duplicate=new();using(var zip=new ZipArchive(duplicate,ZipArchiveMode.Create,true)){zip.CreateEntry("ClickHide/same");zip.CreateEntry("ClickHide/SAME");}duplicate.Position=0;Reject(()=>Installer.Extract(duplicate,temp),"Case-insensitive archive collisions rejected");
            string zipFile=Path.Combine(temp,"package.zip");using(var file=File.Create(zipFile))using(var zip=new ZipArchive(file,ZipArchiveMode.Create))foreach(string name in new[]{"ClickHide.exe","vendor/sing-box.exe","vendor/xray.exe","vendor/mieru.exe","vendor/wintun.dll","vendor/libcronet.dll","Assets/clickhide.ico","Assets/rules/geoip-ru.srs","Assets/rules/geosite-category-ru.srs"}){using Stream output=zip.CreateEntry("ClickHide/"+name).Open();output.Write(Encoding.ASCII.GetBytes("MZ synthetic installer fixture: "+name));}
            byte[] data=File.ReadAllBytes(zipFile);Release release=new(){Build=100,Size=data.Length,Sha256=Convert.ToHexString(SHA256.HashData(data))};
            string home=Path.Combine(temp,"Programs");string first=Installer.Install(zipFile,release,home);Check(File.Exists(first),"Complete verified release installs into its own version folder");
            string second=Installer.Install(zipFile,release,home);Check(first!=second&&File.Exists(first)&&File.Exists(second),"New version never overwrites the existing executable");
            File.AppendAllText(zipFile,"corrupt");Reject(()=>Installer.Install(zipFile,release,home),"Corrupt payload cannot alter the previous installation");Check(File.Exists(first)&&!Directory.EnumerateDirectories(Path.Combine(home,"versions"),"stage-*").Any(),"Failed extraction preserves working release and removes staging");
            Check(U.PingIcon(Brushes.White).Source is DrawingImage,"Ping action uses a vector speedometer rather than a font symbol");
        }
        finally{Directory.Delete(temp,true);}
    }
    [System.Runtime.InteropServices.DllImport("kernel32.dll",EntryPoint="FreeConsole")]static extern bool FreeConsoleForGuiTest();
    static async Task<int> IsolatedTun()
    {
        FreeConsoleForGuiTest();List<string> lines=new();int result=0;
        try
        {
            if(!Broker.Elevated)throw new Exception("The isolated TUN test needs an elevated token");
            foreach(string stack in new[]{"mixed","system","gvisor","mixed","system","gvisor"})
            {
                await using NativeSession session=new(line=>{lock(lines)lines.Add(line);},true);
                Preferences prefs=new(){RuDirect=false,Stack=stack,LogLevel="diagnostic"};
                Node node=Parser.Parse("vless://"+Id+"@127.0.0.1:45321?type=grpc&security=tls&sni=fixture.example#Local-TUN-QA")[0];
                using CancellationTokenSource timeout=new(TimeSpan.FromSeconds(30));
                try{await session.StartAsync(node,prefs,true,timeout.Token,false,true);lock(lines)lines.Add("PASS elevated protected runtime + isolated TUN stack="+stack);}
                catch(Exception error){lock(lines)lines.Add("FAIL stack="+stack+": "+error);result=1;}
            }
        }
        catch(Exception error){lines.Add(error.ToString());result=1;}
        File.WriteAllLines(Path.Combine(Root,"isolated-tun-result.txt"),lines);return result;
    }
}
