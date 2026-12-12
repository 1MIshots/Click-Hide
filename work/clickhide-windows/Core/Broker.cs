using System;
using System.Diagnostics;
using System.IO;
using System.IO.Pipes;
using System.Runtime.InteropServices;
using System.Security.AccessControl;
using System.Security.Principal;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Channels;
using System.Threading.Tasks;
using Microsoft.Win32.SafeHandles;

namespace ClickHide;
internal sealed class PipeChannel:IDisposable
{
    private readonly Stream stream;
    private readonly SemaphoreSlim writing=new(1);
    public PipeChannel(Stream stream)=>this.stream=stream;
    public async Task Send(JsonObject message,CancellationToken token=default)
    {
        byte[] data=JsonSerializer.SerializeToUtf8Bytes(message);
        if(data.Length>2*1024*1024)throw new IOException("Сообщение VPN слишком большое");
        await writing.WaitAsync(token);
        try{await stream.WriteAsync(BitConverter.GetBytes(data.Length),token);await stream.WriteAsync(data,token);await stream.FlushAsync(token);}
        finally{writing.Release();}
    }
    public async Task<JsonObject> Receive(CancellationToken token=default)
    {
        byte[] length=new byte[4];await stream.ReadExactlyAsync(length,token);int count=BitConverter.ToInt32(length);
        if(count<2||count>2*1024*1024)throw new IOException("Некорректное сообщение VPN");
        byte[] data=new byte[count];await stream.ReadExactlyAsync(data,token);return JsonNode.Parse(data)!.AsObject();
    }
    public void Dispose()=>stream.Dispose();
}
internal static class Broker
{
    public static bool Elevated=>new WindowsPrincipal(WindowsIdentity.GetCurrent()).IsInRole(WindowsBuiltInRole.Administrator);
    [DllImport("kernel32.dll",SetLastError=true)]internal static extern bool GetNamedPipeServerProcessId(SafePipeHandle pipe,out uint pid);
    [DllImport("kernel32.dll",SetLastError=true)]internal static extern bool GetNamedPipeClientProcessId(SafePipeHandle pipe,out uint pid);
    public static NamedPipeServerStream CreatePipe(string name)
    {
        // Permit over-the-shoulder UAC with another administrator, but no other users.
        PipeSecurity security=new();security.SetAccessRuleProtection(true,false);
        security.AddAccessRule(new(WindowsIdentity.GetCurrent().User!,PipeAccessRights.FullControl,AccessControlType.Allow));
        security.AddAccessRule(new(new SecurityIdentifier(WellKnownSidType.BuiltinAdministratorsSid,null),PipeAccessRights.ReadWrite,AccessControlType.Allow));
        return NamedPipeServerStreamAcl.Create(name,PipeDirection.InOut,1,PipeTransmissionMode.Byte,PipeOptions.Asynchronous,0,0,security);
    }
    public static async Task<int> Run(string pipeName,string nonce,int parent,bool requireElevation=true)
    {
        if(!Regex.IsMatch(pipeName,@"^ClickHide\.[a-f0-9]{32}$")||!Regex.IsMatch(nonce,@"^[a-f0-9]{64}$")||requireElevation&&!Elevated)return 2;
        using var startup=new CancellationTokenSource(TimeSpan.FromSeconds(90));
        using var client=new NamedPipeClientStream(".",pipeName,PipeDirection.InOut,PipeOptions.Asynchronous,TokenImpersonationLevel.Identification);
        try
        {
            using Process owner=Process.GetProcessById(parent);
            if(!string.Equals(owner.MainModule?.FileName,Product.Exe,StringComparison.OrdinalIgnoreCase))return 2;
            await client.ConnectAsync(startup.Token);
            if(!GetNamedPipeServerProcessId(client.SafePipeHandle,out uint serverPid)||serverPid!=parent)return 2;
            using PipeChannel channel=new(client);
            return await Serve(channel,nonce,requireElevation,startup.Token);
        }
        catch{return 1;}
    }
    internal static async Task<int> Serve(PipeChannel channel,string nonce,bool privileged,CancellationToken startup,Action<NativeSession>? sessionReady=null)
    {
            JsonObject request=await channel.Receive(startup);
            if(request.S("nonce")!=nonce||request.S("command")!="connect")return 2;
            Channel<JsonObject> messages=Channel.CreateBounded<JsonObject>(new BoundedChannelOptions(100){FullMode=BoundedChannelFullMode.DropOldest,SingleReader=true});
            using CancellationTokenSource lifetime=new();
            Task output=Task.Run(async()=>{await foreach(var m in messages.Reader.ReadAllAsync(lifetime.Token))await channel.Send(m,lifetime.Token);});
            NativeSession? session=null;RuntimeFiles? assets=null;
            try
            {
                while(true)
                {
                    string command=request.S("command");
                    if(command=="stop")break;
                    if(command=="disconnect")
                    {
                        if(session!=null){await session.DisposeAsync();session=null;}
                        await channel.Send(new(){["kind"]="idle"},lifetime.Token);
                    }
                    if(command=="connect"||command=="switch")
                    {
                        Node node=request["profile"]!.Deserialize<Node>(Product.Json)!;
                        Preferences settings=request["settings"]!.Deserialize<Preferences>(Product.Json)!;
                        settings.Validate();Parser.Validate(node);if(settings.TunEnabled&&!privileged)throw new IOException("Для TUN нужен процесс с правами администратора");
                        NativeSession? candidate=null;var elapsed=Stopwatch.StartNew();
                        using var timeout=CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token);timeout.CancelAfter(TimeSpan.FromSeconds(45));
                        try
                        {
                            // Verified executables stay in the protected worker directory until it exits.
                            // Candidate sidecars/configuration are prepared while the old VPN still works.
                            assets??=new RuntimeFiles(privileged);
                            candidate=new(line=>messages.Writer.TryWrite(new(){["kind"]="log",["text"]=line}),privileged,assets);
                            long copied=elapsed.ElapsedMilliseconds;
                            await candidate.PrepareAsync(node,settings,settings.TunEnabled,timeout.Token,replacing:session!=null);
                            long prepared=elapsed.ElapsedMilliseconds;
                            if(session!=null){await session.DisposeAsync();session=null;}
                            long stopped=elapsed.ElapsedMilliseconds;
                            await candidate.StartPreparedAsync(timeout.Token);session=candidate;candidate=null;
                            sessionReady?.Invoke(session);
                            await channel.Send(new(){["kind"]="ready",["proxyPort"]=settings.ProxyEnabled?session.Port:0,["proxyUser"]=settings.ProxyEnabled?session.User:"",["proxyPassword"]=settings.ProxyEnabled?session.Password:""},lifetime.Token);
                            messages.Writer.TryWrite(new(){["kind"]="log",["text"]=$"Подключение за {elapsed.Elapsed.TotalSeconds:0.00} с · файлы {copied} мс, подготовка {prepared-copied} мс, остановка {stopped-prepared} мс, запуск {elapsed.ElapsedMilliseconds-stopped} мс"});
                        }
                        catch(Exception error)
                        {
                            if(candidate!=null)await candidate.DisposeAsync();
                            await channel.Send(new(){["kind"]="connect-error",["text"]=NativeSession.Redact(error.Message,node)+(session!=null?" Предыдущее подключение сохранено.":""),["kept"]=session!=null},lifetime.Token);
                        }
                    }
                    else if(command=="stats"&&session!=null)
                    {
                        using Process self=Process.GetCurrentProcess();
                        messages.Writer.TryWrite(new(){["kind"]="stats",["memory"]=session.WorkingSet()+self.WorkingSet64});
                    }
                    Task<JsonObject> input=channel.Receive(lifetime.Token);
                    Task done=session==null?await Task.WhenAny(input,output):await Task.WhenAny(input,session.Fault.Task,output);
                    if(session!=null&&done==session.Fault.Task)
                    {
                        string fault=session.Fault.Task.Result;await session.DisposeAsync();session=null;
                        await channel.Send(new(){["kind"]="disconnected",["text"]=fault},lifetime.Token);
                        done=await Task.WhenAny(input,output);
                    }
                    if(done==output)break;
                    request=await input;
                }
            }
            catch(Exception error){try{using var deadline=new CancellationTokenSource(2000);await channel.Send(new(){["kind"]="error",["text"]=NativeSession.Redact(error.Message)},deadline.Token);}catch{}}
            finally
            {
                lifetime.Cancel();messages.Writer.TryComplete();
                if(session!=null)await session.DisposeAsync();
                assets?.Dispose();
                try{await output;}catch{}
            }
            return 0;
    }
}
internal sealed class ConnectRejected:IOException{public bool Kept{get;}public ConnectRejected(string message,bool kept=false):base(message){Kept=kept;}}
internal sealed class VpnController:IAsyncDisposable
{
    private NamedPipeServerStream? server;private PipeChannel? pipe;private Process? broker;private CancellationTokenSource? lifetime;
    private readonly SemaphoreSlim operations=new(1);
    private TaskCompletionSource<bool>? switched,idle;
    public bool Running{get;private set;}public bool Busy{get;private set;}
    public DateTimeOffset Since{get;private set;}public string ActiveId{get;private set;}="";public long NativeMemory{get;private set;}
    public string ActiveName{get;private set;}="";
    public string ActiveMode{get;private set;}="";
    public bool ProxyOnly=>Running&&ActiveMode=="proxy";
    private bool workerTun;
    public int ProxyPort{get;private set;}
    public string ProxyUser{get;private set;}="";public string ProxyPassword{get;private set;}="";
    private void ProxyDetails(JsonObject m){ProxyPort=m.I("proxyPort");ProxyUser=m.S("proxyUser");ProxyPassword=m.S("proxyPassword");}
    public event Action<string>? Log;public event Action? Changed;
    private static JsonObject ConnectMessage(string command,Node node,Preferences settings)=>new(){["command"]=command,["profile"]=JsonSerializer.SerializeToNode(node,Product.Json),["settings"]=JsonSerializer.SerializeToNode(settings,Product.Json)};
    public async Task Connect(Node node,Preferences settings)
    {
        if(!await operations.WaitAsync(0))return;
        Busy=true;Changed?.Invoke();
        try
        {
            if(pipe!=null&&workerTun!=settings.TunEnabled)await StopCore();
            if(pipe!=null)
            {
                switched=new(TaskCreationOptions.RunContinuationsAsynchronously);
                await pipe.Send(ConnectMessage(Running?"switch":"connect",node,settings));
                await switched.Task.WaitAsync(TimeSpan.FromSeconds(50));
            }
            else
            {
                string name="ClickHide."+Guid.NewGuid().ToString("N"),nonce=Convert.ToHexString(System.Security.Cryptography.RandomNumberGenerator.GetBytes(32)).ToLowerInvariant();
                lifetime=new();server=Broker.CreatePipe(name);
                workerTun=settings.TunEnabled;ProcessStartInfo start=new(Product.Exe){UseShellExecute=true,Verb=workerTun?"runas":"",WindowStyle=ProcessWindowStyle.Hidden};
                start.ArgumentList.Add(workerTun?"--tunnel-worker":"--proxy-worker");start.ArgumentList.Add(name);start.ArgumentList.Add(nonce);start.ArgumentList.Add(Environment.ProcessId.ToString());
                var launch=Stopwatch.StartNew();
                broker=await Task.Run(()=>Process.Start(start),lifetime.Token);
                using var timeout=CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token);timeout.CancelAfter(TimeSpan.FromSeconds(90));
                await server.WaitForConnectionAsync(timeout.Token);
                if(broker==null||!Broker.GetNamedPipeClientProcessId(server.SafePipeHandle,out uint pid)||pid!=broker.Id)throw new IOException("Не удалось проверить процесс VPN");
                Log?.Invoke($"Запуск процесса VPN с учётом запроса прав — {launch.ElapsedMilliseconds} мс");
                pipe=new(server);JsonObject request=ConnectMessage("connect",node,settings);request["nonce"]=nonce;
                await pipe.Send(request,timeout.Token);
                while(true){JsonObject message=await pipe.Receive(timeout.Token);if(message.S("kind")=="ready"){ProxyDetails(message);break;}if(message.S("kind")=="connect-error")throw new ConnectRejected(message.S("text"),message.B("kept"));if(message.S("kind")=="error")throw new IOException(message.S("text"));if(message.S("kind")=="log")Log?.Invoke(message.S("text"));}
                _=Read(lifetime.Token);
            }
            Running=true;ActiveMode=settings.TunnelMode;ActiveId=node.Id;ActiveName=node.Name;Since=DateTimeOffset.UtcNow;
        }
        catch(Exception error){if(error is not ConnectRejected{Kept:true}){Running=false;ActiveId="";ActiveName="";}if(error is not ConnectRejected)await StopCore();else if(lifetime!=null&&switched==null)_=Read(lifetime.Token);throw;}
        finally{switched=null;Busy=false;Changed?.Invoke();operations.Release();}
    }
    private async Task Read(CancellationToken token)
    {
        try
        {
            while(!token.IsCancellationRequested&&pipe!=null)
            {
                JsonObject m=await pipe.Receive(token);
                if(m.S("kind")=="ready"){ProxyDetails(m);switched?.TrySetResult(true);}
                if(m.S("kind")=="idle")idle?.TrySetResult(true);
                if(m.S("kind")=="connect-error")switched?.TrySetException(new ConnectRejected(m.S("text"),m.B("kept")));
                if(m.S("kind")=="disconnected"){Running=false;ActiveId="";ActiveName="";NativeMemory=0;ProxyPort=0;ProxyUser=ProxyPassword="";Log?.Invoke("Ошибка: "+m.S("text"));Changed?.Invoke();}
                if(m.S("kind")=="log")Log?.Invoke(m.S("text"));
                if(m.S("kind")=="stats")NativeMemory=m.L("memory");
                if(m.S("kind")=="error")throw new IOException(m.S("text"));
            }
        }
        catch(Exception error)
        {
            if(!token.IsCancellationRequested){switched?.TrySetException(error);Log?.Invoke("Ошибка: "+NativeSession.Redact(error.Message));_=Shutdown();}
        }
    }
    public async Task Stats(){try{if(pipe!=null){using var timeout=new CancellationTokenSource(2000);await pipe.Send(new(){["command"]="stats"},timeout.Token);}}catch{}}
    public async Task Stop()
    {
        await operations.WaitAsync();try
        {
            Busy=true;Changed?.Invoke();
            if(pipe!=null&&Running){idle=new(TaskCreationOptions.RunContinuationsAsynchronously);await pipe.Send(new(){["command"]="disconnect"});await idle.Task.WaitAsync(TimeSpan.FromSeconds(12));}
            Running=false;ActiveId="";ActiveName="";NativeMemory=0;ProxyPort=0;ProxyUser=ProxyPassword="";
        }
        catch{await StopCore();throw;}
        finally{idle=null;Busy=false;Changed?.Invoke();operations.Release();}
    }
    public async Task Shutdown(){await operations.WaitAsync();try{await StopCore();}finally{operations.Release();}}
    private async Task StopCore()
    {
        Running=false;
        if(pipe!=null)try{using var timeout=new CancellationTokenSource(2000);await pipe.Send(new(){["command"]="stop"},timeout.Token);}catch{}
        lifetime?.Cancel();pipe?.Dispose();pipe=null;server?.Dispose();server=null;
        if(broker!=null){try{await broker.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(10));}catch{Log?.Invoke("Предупреждение: завершение процесса VPN занимает больше времени");}broker.Dispose();broker=null;}
        lifetime?.Dispose();lifetime=null;ActiveId="";ActiveName="";NativeMemory=0;ProxyPort=0;ProxyUser=ProxyPassword="";
    }
    public async ValueTask DisposeAsync()=>await Shutdown();
}
