using System;
using System.Collections.Concurrent;
using System.Diagnostics;
using System.IO;
using System.Net.Security;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace ClickHide;
internal static class Probe
{
    private static readonly ConcurrentDictionary<NativeSession,byte> active=new();
    public static long Memory{get{long sum=0;foreach(var s in active.Keys)sum+=s.WorkingSet();return sum;}}
    public static async Task<long> Measure(Node node,Preferences settings,CancellationToken token,Action<string>? log=null)
    {
        settings.Validate();using var deadline=CancellationTokenSource.CreateLinkedTokenSource(token);deadline.CancelAfter(20000+settings.ProxyPingTimeout);
        if(settings.PingType=="TCP"&&node.Kind!="hysteria2"&&node.Kind!="tuic"&&node.Kind!="mieru"&&!node.Config.B("quic")){int port=node.Kind=="xray"?node.Config["settings"]![node.Config.S("protocol")=="vless"?"vnext":"servers"]![0]!["port"]!.GetValue<int>():node.Config.I("server_port",443);using var timeout=CancellationTokenSource.CreateLinkedTokenSource(deadline.Token);timeout.CancelAfter(settings.PingTimeout);using TcpClient client=new();Stopwatch timer=Stopwatch.StartNew();try{await client.ConnectAsync(node.Host,port,timeout.Token);return Math.Max(1,timer.ElapsedMilliseconds);}catch{return -1;}}
        NativeSession? session=null;try{session=await Task.Run(()=>new NativeSession(_=>{}),token);active[session]=0;await session.StartAsync(node,settings,false,deadline.Token,true);Uri target=settings.ProbeUri();return await Get(session.Port,session.User,session.Password,target.IdnHost,target.Port,target.PathAndQuery,settings.ProxyPingTimeout,deadline.Token,target.Scheme=="https",settings.PingType=="HEAD"?"HEAD":"GET");}catch(Exception failure){if(!token.IsCancellationRequested)log?.Invoke("Пинг "+node.Description+": "+NativeSession.Redact(failure.Message,node));return -1;}finally{if(session!=null){active.TryRemove(session,out _);await session.DisposeAsync();}}}
    public static async Task<long> Get(int port,string user,string password,string host,int remotePort,string path,int timeout,CancellationToken token,bool tls=true,string method="GET")
    {
        if(method is not ("GET" or "HEAD"))throw new IOException("Некорректный HTTP-метод");
        using var deadline=CancellationTokenSource.CreateLinkedTokenSource(token);deadline.CancelAfter(timeout);using TcpClient client=new();await client.ConnectAsync("127.0.0.1",port,deadline.Token);Stream stream=client.GetStream();await Authenticate(stream,user,password,deadline.Token);byte[] name=Encoding.ASCII.GetBytes(host);if(name.Length>255)throw new IOException("Адрес проверки слишком длинный");byte[] connect=new byte[name.Length+7];connect[0]=5;connect[1]=1;connect[2]=0;connect[3]=3;connect[4]=(byte)name.Length;name.CopyTo(connect,5);connect[^2]=(byte)(remotePort>>8);connect[^1]=(byte)remotePort;await stream.WriteAsync(connect,deadline.Token);byte[] header=new byte[4];await stream.ReadExactlyAsync(header,deadline.Token);if(header[0]!=5||header[1]!=0)throw new IOException("Прокси не подключился к сайту проверки");int count=header[3] switch{1=>4,4=>16,3=>-1,_=>throw new IOException("Неверный ответ SOCKS")};if(count<0){byte[] length=new byte[1];await stream.ReadExactlyAsync(length,deadline.Token);count=length[0];}await stream.ReadExactlyAsync(new byte[count+2],deadline.Token);
        using SslStream? secure=tls?new(stream,false):null;if(secure!=null){await secure.AuthenticateAsClientAsync(new SslClientAuthenticationOptions{TargetHost=host},deadline.Token);stream=secure;}
        Stopwatch elapsed=Stopwatch.StartNew();await stream.WriteAsync(Encoding.ASCII.GetBytes($"{method} {path} HTTP/1.1\r\nHost: {(host.Contains(':')?"["+host+"]":host)}{(remotePort==(tls?443:80)?"":":"+remotePort)}\r\nUser-Agent: {Product.Agent}\r\nConnection: close\r\n\r\n"),deadline.Token);string? status=await StatusLine(stream,deadline.Token);if(status==null||!System.Text.RegularExpressions.Regex.IsMatch(status,@"^HTTP/1\.[01] [23][0-9]{2}(?: |$)"))throw new IOException("HTTP-ответ не получен");return Math.Max(1,elapsed.ElapsedMilliseconds);
    }
    private static async Task<string> StatusLine(Stream stream,CancellationToken token){byte[] one=new byte[1];StringBuilder line=new();while(line.Length<4096){int n=await stream.ReadAsync(one,token);if(n==0)break;if(one[0]==10)return line.ToString().TrimEnd('\r');line.Append((char)one[0]);}throw new IOException("Некорректная или слишком длинная строка HTTP");}
    internal static async Task Authenticate(Stream stream,string user,string password,CancellationToken token){await stream.WriteAsync(new byte[]{5,1,2},token);byte[] method=new byte[2];await stream.ReadExactlyAsync(method,token);if(method[0]!=5||method[1]!=2)throw new IOException("Прокси не подтвердил авторизацию");byte[] u=Encoding.UTF8.GetBytes(user),p=Encoding.UTF8.GetBytes(password),auth=new byte[u.Length+p.Length+3];auth[0]=1;auth[1]=(byte)u.Length;u.CopyTo(auth,2);auth[u.Length+2]=(byte)p.Length;p.CopyTo(auth,u.Length+3);await stream.WriteAsync(auth,token);await stream.ReadExactlyAsync(method,token);if(method[0]!=1||method[1]!=0)throw new IOException("Прокси отклонил авторизацию");}
}
