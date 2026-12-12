using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace ClickHide;
internal sealed class NativeSession:IAsyncDisposable
{
    private readonly Dictionary<NativeChild,StartupOutput> startup=new();
    private readonly ProcessGroup group=new();private readonly RuntimeFiles files;private readonly Action<string> log;private bool stopping;
    public int Port{get;private set;}public string User{get;}=Guid.NewGuid().ToString("N");public string Password{get;}=Guid.NewGuid().ToString("N");
    public readonly TaskCompletionSource<string> Fault=new(TaskCreationOptions.RunContinuationsAsynchronously);
    public NativeSession(Action<string> log,bool elevated=false,RuntimeFiles? shared=null){this.log=log;try{files=new(elevated,shared);}catch{group.Dispose();throw;}}
    public static int FreePort(){TcpListener socket=new(IPAddress.Loopback,0);socket.Start();int port=((IPEndPoint)socket.LocalEndpoint).Port;socket.Stop();return port;}
    private string tunInterface="";private bool directDnsHintSent;
    private Node? preparedNode;private Preferences? preparedSettings;private string preparedConfig="";private bool preparedProbe;
    public async Task StartAsync(Node profile,Preferences settings,bool tun,CancellationToken cancellation,bool probe=false,bool isolatedTun=false)
    {
        await PrepareAsync(profile,settings,tun,cancellation,probe,isolatedTun);await StartPreparedAsync(cancellation);
    }
    public async Task PrepareAsync(Node profile,Preferences settings,bool tun,CancellationToken cancellation,bool probe=false,bool isolatedTun=false,bool replacing=false)
    {
        if(preparedNode!=null)throw new InvalidOperationException("Ядро уже подготовлено");
        preparedProbe=probe;Parser.Validate(profile);Node n=System.Text.Json.JsonSerializer.Deserialize<Node>(System.Text.Json.JsonSerializer.Serialize(profile))!;
        int sidecar=0;string sideUser=Guid.NewGuid().ToString("N"),sidePassword=Guid.NewGuid().ToString("N");
        if(n.Kind=="mieru"&&n.Config.ContainsKey("importLink")){string json=await Command("mieru.exe",new[]{"explain","config",n.Config.S("importLink")},null,cancellation);n.Config=JsonNode.Parse(json)?.AsObject()??throw new Exception("Неверная конфигурация Mieru");Parser.Validate(n);}
        if(n.Kind is "xray" or "mieru")
        {
            sidecar=FreePort();string path=files.Write("sidecar.json",(n.Kind=="xray"?Configuration.Xray(n,settings,sidecar,sideUser,sidePassword):Configuration.Mieru(n,sidecar,sideUser,sidePassword)).ToJsonString());
            Dictionary<string,string>? env=n.Kind=="mieru"?new(){["MIERU_CONFIG_JSON_FILE"]=path}:null;
            NativeChild child=Start(n.Kind=="xray"?"xray.exe":"mieru.exe",n.Kind=="xray"?new[]{"run","-config",path}:new[]{"run"},env,n,settings);await Ready(child,sidecar,cancellation);
        }
        tun=tun&&(probe||settings.TunEnabled);Port=probe?FreePort():(!tun||settings.ProxyEnabled?settings.ProxyPort:0);JsonObject config=Configuration.Sing(n,settings,Port,User,Password,files.Rules,files.Vendor,sidecar,sideUser,sidePassword,tun,probe);
        if(tun)foreach(JsonObject inbound in config["inbounds"]!.AsArray().OfType<JsonObject>())if(inbound.S("type")=="tun")
        {
            inbound["interface_name"]=tunInterface="ClickHide-"+Guid.NewGuid().ToString("N")[..8];
            if(isolatedTun){inbound["auto_route"]=false;inbound["strict_route"]=false;inbound["address"]=new JsonArray("198.19.255.1/30");}
        }
        preparedConfig=files.Write("sing-box.json",config.ToJsonString());
        // On a fresh start "run" validates the same config. Preflight before dropping a live session.
        if(replacing&&!probe)await Command("sing-box.exe",new[]{"check","-c",preparedConfig},null,cancellation);
        preparedNode=n;preparedSettings=settings;preparedProbe=probe;
    }
    public async Task StartPreparedAsync(CancellationToken cancellation)
    {
        Node n=preparedNode??throw new InvalidOperationException("Ядро не подготовлено");Preferences settings=preparedSettings!;
        NativeChild core=Start("sing-box.exe",new[]{"run","-c",preparedConfig},null,n,settings);await Ready(core,Port,cancellation);
        if(Fault.Task.IsCompleted)throw new IOException(Fault.Task.Result);
        log(preparedProbe?"Проверочный прокси готов":"VPN запущен · "+n.Description);
        if(!preparedProbe&&settings.RuDirect)log("Российские сайты напрямую · локальные наборы и дополнительные домены");
    }
    private sealed class StartupOutput
    {
        public readonly Queue<string> Lines=new();public Task Read=Task.CompletedTask;public string Exe="";
        public void Add(string line){lock(Lines){if(Lines.Count==8)Lines.Dequeue();Lines.Enqueue(line);}}
        public string Tail(){lock(Lines)return string.Join(" | ",Lines);}
    }
    private NativeChild Start(string exe,string[] args,Dictionary<string,string>? env,Node profile,Preferences settings)
    {
        NativeChild child=group.Start(Path.Combine(files.Vendor,exe),args,files.Vendor,env);
        StartupOutput output=new(){Exe=exe};startup[child]=output;
        output.Read=Drain(child.Output,line=>{
            string safe=Redact(line,profile);output.Add(safe);
            if(settings.LogLevel=="none")return;
            bool error=Error.IsMatch(line),warn=Warn.IsMatch(line);
            if(error&&exe=="sing-box.exe"&&IsTcpCloseNotice(line))error=false;
            if(exe=="sing-box.exe"&&!preparedProbe&&settings.SecureDirectDns&&!directDnsHintSent&&error&&DirectDnsFailure(line,profile.Host)){directDnsHintSent=true;log("Ошибка DNS: "+DirectDnsHint);}
            if(error||warn||settings.LogLevel=="diagnostic")log((error?"Ошибка ядра ":warn?"Предупреждение ядра ":"Ядро ")+exe+": "+safe);
        });
        child.Process.EnableRaisingEvents=true;
        child.Process.Exited+=async(_,_)=>{await output.Read;if(!stopping)Fault.TrySetResult(Failure(child,output));};
        if(!child.Alive)_=ObserveExit(child,output);
        return child;
    }
    private static readonly Regex TcpCloseNotice=new(
        @"(?:^|\s)connection: connection (?:upload|download) closed: close tcp \S+->\S+: endpoint not connected\s*$",
        RegexOptions.CultureInvariant);
    internal static bool IsTcpCloseNotice(string line)=>TcpCloseNotice.IsMatch(line);
    private async Task ObserveExit(NativeChild child,StartupOutput output){await output.Read;if(!stopping)Fault.TrySetResult(Failure(child,output));}
    private static string Failure(NativeChild child,StartupOutput output)
    {
        string code="";try{if(!child.Alive)code=" (код "+child.Process.ExitCode+")";}catch{}
        string tail=output.Tail();return StartupFailureHint(output.Exe+" завершился"+code+(tail.Length>0?": "+tail:". Ядро не оставило сообщения об ошибке."));
    }
    internal static string StartupFailureHint(string message)=>message.Contains("configure tun interface",StringComparison.OrdinalIgnoreCase)&&message.Contains("set ipv6 address",StringComparison.OrdinalIgnoreCase)&&message.Contains("object already exists",StringComparison.OrdinalIgnoreCase)?"Адрес VPN-интерфейса уже занят. Отключите другой VPN (например, Happ) и повторите подключение. "+message:message;
    private async Task<string> Command(string exe,string[] args,Dictionary<string,string>? env,CancellationToken cancel){NativeChild child=group.Start(Path.Combine(files.Vendor,exe),args,files.Vendor,env);StringBuilder output=new();Task read=Drain(child.Output,line=>{if(output.Length<2*1024*1024)output.AppendLine(line);});using var timeout=CancellationTokenSource.CreateLinkedTokenSource(cancel);timeout.CancelAfter(15000);await child.Process.WaitForExitAsync(timeout.Token);await read;if(child.Process.ExitCode!=0)throw new Exception("Ядро отклонило конфигурацию: "+Redact(output.ToString()[..Math.Min(output.Length,1000)]));return output.ToString();}
    private async Task Ready(NativeChild child,int port,CancellationToken token)
    {
        // A TCP connect before bind can wait for retransmissions even on loopback.
        // Observe the listening process so an unrelated listener cannot report success.
        var elapsed=System.Diagnostics.Stopwatch.StartNew();
        while(elapsed.ElapsedMilliseconds<16000)
        {
            token.ThrowIfCancellationRequested();
            if(!child.Alive){
                await startup[child].Read.WaitAsync(TimeSpan.FromSeconds(2),token);
                throw new IOException(Failure(child,startup[child]));
            }
            if((port==0||LoopbackListener.OwnedBy(port,child.Process.Id)) &&
                (tunInterface.Length==0||HasTunAddress()))
            {
                if(tunInterface.Length!=0)await Task.Delay(100,token);
                if(child.Alive)return;
                continue;
            }
            await Task.Delay(elapsed.ElapsedMilliseconds<500?25:80,token);
        }
        throw new IOException(startup[child].Exe+" не подготовил локальный порт или интерфейс VPN. "+startup[child].Tail());
    }
    private bool HasTunAddress()=>System.Net.NetworkInformation.NetworkInterface.GetAllNetworkInterfaces()
        .Any(n=>n.Name.Equals(tunInterface,StringComparison.OrdinalIgnoreCase)
            &&n.GetIPProperties().UnicastAddresses.Any(a=>a.Address.AddressFamily==AddressFamily.InterNetwork));
    internal const string DirectDnsHint="Не удалось получить адрес сервера через DoH. Попробуйте выключить «Шифровать прямой DNS» в Настройках → Соединение → DNS.";
    internal static bool DirectDnsFailure(string message,string host="")=>Regex.IsMatch(message,@"(?i)(dns.*bootstrap|bootstrap.*(?:dns|https))")||(host.Length>0&&Regex.IsMatch(message,@"(?i)lookup\s+"+Regex.Escape(host)+@"(?:[:\s]|$)"));
    private static readonly Regex Error=new(@"(?:\[Error\]|\b(?:ERROR|FATAL|PANIC)\b|\""level\""\s*:\s*\""ERROR\"")",RegexOptions.IgnoreCase|RegexOptions.Compiled),Warn=new(@"(?:\[Warning\]|\bWARN(?:ING)?\b)",RegexOptions.IgnoreCase|RegexOptions.Compiled),Urls=new(@"(?:https?|vless|trojan|tuic|hy2|hysteria2|naive\+(?:https|quic)|mierus?)://\S+",RegexOptions.IgnoreCase|RegexOptions.Compiled),Ids=new(@"[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}",RegexOptions.IgnoreCase|RegexOptions.Compiled);
    public static string Redact(string raw,Node? profile=null){string s=raw;void Hide(JsonNode? n){if(n is JsonObject o)foreach(var p in o){if(p.Value is JsonValue&&new[]{"password","pass","id","uuid","token","importLink","privateKey","private_key"}.Contains(p.Key)&&p.Value.ToString().Length>0)s=s.Replace(p.Value.ToString(),"***",StringComparison.Ordinal);else Hide(p.Value);}else if(n is JsonArray a)foreach(var v in a)Hide(v);}Hide(profile?.Config);s=Urls.Replace(s,"[URL скрыт]");s=Ids.Replace(s,"[ID]");s=Regex.Replace(s,@"(?i)(Authorization\s*[:=]\s*).*","$1***");s=Regex.Replace(s,@"\x1b\[[0-9;]*[a-zA-Z]","");return s[..Math.Min(s.Length,1200)];}
    private static async Task Drain(StreamReader reader,Action<string> line){char[] buffer=new char[2048];StringBuilder value=new();bool dropped=false;try{int n;while((n=await reader.ReadAsync(buffer))>0)for(int i=0;i<n;i++){char c=buffer[i];if(c=='\n'){if(!dropped&&value.Length>0)line(value.ToString().TrimEnd('\r'));value.Clear();dropped=false;}else if(value.Length<4096)value.Append(c);else dropped=true;}if(!dropped&&value.Length>0)line(value.ToString());}catch(ObjectDisposedException){}catch(IOException){}}
    public long WorkingSet(){long sum=0;foreach(var child in group.Children)try{if(child.Alive){child.Process.Refresh();sum+=child.Process.WorkingSet64;}}catch{}return sum;}
    public async ValueTask DisposeAsync(){if(stopping)return;stopping=true;await group.StopAsync();files.Dispose();}
}
