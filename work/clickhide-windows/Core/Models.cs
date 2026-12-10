using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Principal;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Microsoft.Win32;

namespace ClickHide;

internal static class Product
{
    public const string DisplayName="Click";
    public const string Version="0.4.18",Agent="ClickHide/0.4.18 (Windows)",Updates="https://updates.click-hide.ru/updates/windows/latest.json";
    public static readonly JsonSerializerOptions Json=new(){WriteIndented=true,PropertyNameCaseInsensitive=true};
    public static string Base=>AppContext.BaseDirectory;
    public static string Exe=>Environment.ProcessPath??throw new IOException("Не найден файл приложения");
    public static string Data=>Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ClickHide");
    public static string Id
    {
        get
        {
            string machine=Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Cryptography","MachineGuid",null)?.ToString()??Environment.MachineName;
            string sid=WindowsIdentity.GetCurrent().User?.Value??Environment.UserName;
            return new Guid(SHA256.HashData(Encoding.UTF8.GetBytes("ClickHide/Windows/hwid/v1/"+machine.ToLowerInvariant()+"/"+sid)).AsSpan(0,16)).ToString();
        }
    }
    public static string Bytes(long n){string[] u={"Б","КБ","МБ","ГБ","ТБ"};double value=Math.Max(0,n);int i=0;while(value>=1024&&i<4){value/=1024;i++;}return value.ToString(i==0?"0":"0.#")+" "+u[i];}
}
internal sealed class Preferences
{
    public bool AppRouting{get;set;}=false;public string DefaultAppRoute{get;set;}="vpn";public List<string> DirectApps{get;set;}=new();public List<string> VpnApps{get;set;}=new();
    public bool SubscriptionReminders{get;set;}=true;public bool NotifyProviderUpdates{get;set;}=false;public bool RefreshOnLaunch{get;set;}=true;public bool PingOnLaunch{get;set;}=false;public bool PingOnUpdate{get;set;}=false;public bool ProviderInterval{get;set;}=true;public int DefaultRefreshHours{get;set;}=1;
    public bool RuDirect{get;set;}=true;public bool Ipv6{get;set;}=false;public bool LanDirect{get;set;}=false;
    public string Dns{get;set;}="google";public string PingType{get;set;}="GET";public int PingTimeout{get;set;}=3000;
    public string TunnelMode{get;set;}="both";
    public bool SecureDirectDns{get;set;}=false;
    public int ProxyPort{get;set;}=2080;
    public int ProxyPingTimeout{get;set;}=5000;
    public string PingUrl{get;set;}="https://www.gstatic.com/generate_204";
    public string PingDisplay{get;set;}="time";
    public bool DisconnectOnLock{get;set;}=false;
    public bool KeepAwake{get;set;}=false;
    [System.Text.Json.Serialization.JsonIgnore]public bool TunEnabled=>TunnelMode!="proxy";
    [System.Text.Json.Serialization.JsonIgnore]public bool ProxyEnabled=>TunnelMode!="tun";
    public Uri ProbeUri(){if(PingUrl==null||PingUrl.Length>2048||!Uri.TryCreate(PingUrl,UriKind.Absolute,out Uri? u)||u.Scheme is not ("http" or "https")||u.UserInfo.Length>0||u.Fragment.Length>0||u.Host.Length==0||PingUrl.Any(char.IsControl))throw new Exception("Для пинга нужен HTTP/HTTPS URL без логина и фрагмента");return u;}
    public string Theme{get;set;}="dark";public string Accent{get;set;}="#39DFC0";
    /// <summary>Takes the accent from the Windows personalisation colour instead of <see cref="Accent"/>.</summary>
    public bool SystemAccent{get;set;}=false;
    /// <summary>Corner style: 12 strict, 20 regular, 28 round. Layout and sizes do not change.</summary>
    public int CornerRadius{get;set;}=20;
    public string ButtonStyle{get;set;}="fill";
    public bool ReduceMotion{get;set;}=false;public string LogLevel{get;set;}="events";
    public bool FragmentEnabled{get;set;}=false;public bool MuxEnabled{get;set;}=false;public bool NoiseEnabled{get;set;}=false;
    public int FragmentMin{get;set;}=50;public int FragmentMax{get;set;}=100;public int FragmentDelayMin{get;set;}=10;public int FragmentDelayMax{get;set;}=20;
    public int FragmentSplitMin{get;set;}=100;public int FragmentSplitMax{get;set;}=200;
    public string FragmentPackets{get;set;}="tlshello";public string NoiseType{get;set;}="rand";public string NoisePacket{get;set;}="1-8192";
    public int NoiseDelayMin{get;set;}=10;public int NoiseDelayMax{get;set;}=16;
    public int MuxTcp{get;set;}=8;public int MuxUdp{get;set;}=8;public string MuxQuic{get;set;}="reject";
    public void ValidateTunnel()
    {
        if(FragmentMin<1||FragmentMax<FragmentMin||FragmentMax>4096||FragmentDelayMin<0||FragmentDelayMax<FragmentDelayMin||FragmentDelayMax>1000||FragmentSplitMin<1||FragmentSplitMax<FragmentSplitMin||FragmentSplitMax>1024)throw new Exception("Проверьте длину, задержку и число фрагментов");
        if(!new[]{"tlshello","1-3","1-5"}.Contains(FragmentPackets)||!new[]{"rand","str","hex","base64"}.Contains(NoiseType)||!new[]{"reject","allow","skip"}.Contains(MuxQuic))throw new Exception("Некорректный режим Xray");
        if(MuxTcp< -1||MuxTcp>128||MuxUdp< -1||MuxUdp>1024||NoiseDelayMin<0||NoiseDelayMax<NoiseDelayMin||NoiseDelayMax>1000)throw new Exception("Mux: TCP от -1 до 128; XUDP от -1 до 1024. Задержка: 0–1000 мс");
        if(NoisePacket.Length>16384)throw new Exception("Пакет шума слишком большой");
        if(NoiseType=="rand") {var parts=NoisePacket.Split('-');if(parts.Length is <1 or >2||!int.TryParse(parts[0],out int a)||!int.TryParse(parts[^1],out int b)||a<1||b<a||b>8192)throw new Exception("Длина шума: 1–8192 байт или диапазон");}
        else if(NoiseType=="hex"){if(NoisePacket.Length==0||NoisePacket.Length%2!=0||!System.Text.RegularExpressions.Regex.IsMatch(NoisePacket,@"^[a-fA-F0-9]+$"))throw new Exception("Для Hex нужен непустой пакет из пар шестнадцатеричных цифр");}
        else if(NoiseType=="base64"){if(NoisePacket.Length==0)throw new Exception("Укажите пакет Base64");try{Convert.FromBase64String(NoisePacket);}catch{throw new Exception("Некорректный пакет Base64");}}
        else if(NoisePacket.Length==0)throw new Exception("Укажите текст пакета");
    }
    public bool DesktopShortcut{get;set;}=false;
    public bool CloseToTray{get;set;}=true;public bool MemoryMonitor{get;set;}=false;public bool AutoRefresh{get;set;}=true;
    public int Mtu{get;set;}=1400;public string Stack{get;set;}="mixed";
    public string ExtraDirect{get;set;}="gosuslugi.ru\n2ip.io";
    public void Validate(){ValidateTunnel();AppRules.Validate(this);if(DefaultRefreshHours<1||DefaultRefreshHours>168)throw new Exception("Интервал: 1–168 часов");
        if(!new[]{"both","tun","proxy"}.Contains(TunnelMode)||!new[]{"time","status","both"}.Contains(PingDisplay)||ProxyPingTimeout<5000||ProxyPingTimeout>15000||ProxyPort<1024||ProxyPort>65535)throw new Exception("Проверьте режим туннеля, порт прокси (1024–65535) и таймаут Proxy (5–15 с)");ProbeUri();if(PingTimeout<500||PingTimeout>10000||Mtu<1280||Mtu>9000)throw new Exception("Проверьте таймаут (500–10000 мс) и MTU (1280–9000)");if(!new[]{"google","cloudflare","quad9"}.Contains(Dns)||!new[]{"GET","HEAD","TCP"}.Contains(PingType)||!new[]{"events","errors","diagnostic","none"}.Contains(LogLevel)||!new[]{"mixed","system","gvisor"}.Contains(Stack))throw new Exception("Некорректный режим настроек");if(!Palette.Themes.Contains(Theme)||!new[]{12,20,28}.Contains(CornerRadius)||!new[]{"fill","gradient","outline"}.Contains(ButtonStyle)||!System.Text.RegularExpressions.Regex.IsMatch(Accent,@"^#[0-9A-Fa-f]{6}$"))throw new Exception("Некорректное оформление");foreach(string d in Domains())Parser.Domain(d);}
    public string[] Domains()=>ExtraDirect.Split(new[]{'\r','\n',' ',',',';'},StringSplitOptions.RemoveEmptyEntries|StringSplitOptions.TrimEntries).Select(Parser.Domain).Distinct().Take(200).ToArray();
}
internal sealed class Node
{
    public string Id{get;set;}=Guid.NewGuid().ToString();public string Name{get;set;}="";public string Kind{get;set;}="";public string Host{get;set;}="";
    public string SubscriptionId{get;set;}="";public JsonObject Config{get;set;}=new();
    public string Description=>Kind=="xray"?Config.S("protocol").ToUpperInvariant()+" / "+(Config["streamSettings"]?.AsObject().S("network","tcp")??"tcp").ToUpperInvariant()+" / "+(Config["streamSettings"]?.AsObject().S("security","none")??"none").ToUpperInvariant():Kind=="tuic"?"TUIC / QUIC / TLS":Kind=="hysteria2"?"HY2 / QUIC / TLS":Kind=="anytls"?"AnyTLS / TCP / TLS":Kind=="naive"?"NaiveProxy / "+(Config.B("quic")?"QUIC":"HTTP2")+" / TLS":"Mieru / "+(Config["profiles"]?[0]?["servers"]?[0]?["portBindings"]?[0]?["protocol"]?.GetValue<string>()??"TCP");
    public string Fingerprint=>Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(Kind+Canonical(Config))));
    private static string Canonical(JsonNode? n)=>n switch{JsonObject o=>"{"+string.Join(",",o.Where(x=>x.Key!="tag").OrderBy(x=>x.Key,StringComparer.Ordinal).Select(x=>JsonSerializer.Serialize(x.Key)+":"+Canonical(x.Value)))+"}",JsonArray a=>"["+string.Join(",",a.Select(Canonical))+"]",_=>n?.ToJsonString()??"null"};
    public override string ToString()=>Name;
}
internal sealed class Subscription
{
    public string Id{get;set;}=Guid.NewGuid().ToString();public string Url{get;set;}="";public string Title{get;set;}="Подписка";
    public bool ProviderTitle{get;set;}=true;
    public string Announce{get;set;}="";public string WebUrl{get;set;}="";public string SupportUrl{get;set;}="";
    public long Upload{get;set;}=-1;public long Download{get;set;}=-1;public long Total{get;set;}=-1;public long Expires{get;set;}=0;
    public int RefreshHours{get;set;}=1;public DateTimeOffset Updated{get;set;}=DateTimeOffset.MinValue;public DateTimeOffset Attempt{get;set;}=DateTimeOffset.MinValue;
    public string Error{get;set;}="";public JsonObject Account{get;set;}=new();
    public long Usage=>Math.Max(0,Upload)>long.MaxValue-Math.Max(0,Download)?long.MaxValue:Math.Max(0,Upload)+Math.Max(0,Download);
    public string Traffic=>Upload>=0||Download>=0?Product.Bytes(Usage)+" / "+(Total>0?Product.Bytes(Total):"∞"):"Трафик: нет данных";
}
internal sealed class AppState
{
    public string CatalogSort{get;set;}="default";
    public Dictionary<string,long> ReminderExpiries{get;set;}=new();
    public string AccountSelection{get;set;}="";public string HomeSubscription{get;set;}="";
    public List<Node> Nodes{get;set;}=new();public List<Subscription> Subscriptions{get;set;}=new();public string Selected{get;set;}="";public Preferences Preferences{get;set;}=new();
    public Dictionary<string,Node> LastWorking{get;set;}=new();
}
internal sealed class Store
{
    public string DirectoryPath{get;}public AppState State{get;private set;}=new();private readonly object gate=new();
    public Store(string? path=null){DirectoryPath=path??Product.Data;Directory.CreateDirectory(DirectoryPath);Load();}
    private string FilePath=>Path.Combine(DirectoryPath,"profiles.bin");
    private void Load(){if(!File.Exists(FilePath))return;try{State=JsonSerializer.Deserialize<AppState>(Dpapi.Unprotect(File.ReadAllBytes(FilePath)),Product.Json)??new();State.Preferences.Validate();}catch{throw new IOException("Не удалось прочитать данные ClickHide. Сохранённый файл не изменён. Восстановите резервную копию.");}}
    public void Save(){lock(gate){State.Preferences.Validate();byte[] data=JsonSerializer.SerializeToUtf8Bytes(State,Product.Json);try{Atomic(FilePath,Dpapi.Protect(data));}finally{CryptographicOperations.ZeroMemory(data);}}}
    public static void Atomic(string path,byte[] bytes){Directory.CreateDirectory(Path.GetDirectoryName(path)!);string tmp=path+"."+Guid.NewGuid().ToString("N")+".tmp";try{File.WriteAllBytes(tmp,bytes);File.Move(tmp,path,true);}finally{if(File.Exists(tmp))File.Delete(tmp);}}
    public Subscription AddSubscription(string url){string canonical=Parser.SubscriptionKey(url);if(State.Subscriptions.Any(s=>Parser.SubscriptionKey(s.Url)==canonical))throw new Exception("Эта подписка уже добавлена");Subscription sub=new(){Url=Parser.Https(url).AbsoluteUri};State.Subscriptions.Add(sub);Save();return sub;}
    public int AddCustom(IEnumerable<Node> values){HashSet<string> known=State.Nodes.Select(x=>x.Fingerprint).ToHashSet();int count=0;foreach(Node node in values)if(known.Add(node.Fingerprint)){node.SubscriptionId="";State.Nodes.Add(node);count++;}if(count==0)throw new Exception("Эти серверы уже добавлены");SelectDefault();Save();return count;}
    public void Apply(Subscription sub,DownloadResult result){Dictionary<string,Node> old=State.Nodes.Where(n=>n.SubscriptionId==sub.Id).GroupBy(n=>n.Fingerprint).ToDictionary(g=>g.Key,g=>g.First());List<Node> next=result.Nodes.GroupBy(n=>n.Fingerprint).Select(g=>g.First()).ToList();foreach(Node n in next){n.SubscriptionId=sub.Id;if(old.TryGetValue(n.Fingerprint,out Node? existing))n.Id=existing.Id;}Node? selected=old.Values.FirstOrDefault(node=>node.Id==State.Selected);if(selected!=null&&next.All(node=>node.Id!=selected.Id))State.Selected=(next.FirstOrDefault(node=>node.Name==selected.Name)??next.FirstOrDefault())?.Id??"";State.Nodes.RemoveAll(n=>n.SubscriptionId==sub.Id);State.Nodes.AddRange(next);result.Metadata(sub);if(State.Preferences.ProviderInterval&&result.RefreshHours>=0)sub.RefreshHours=result.RefreshHours;else if(sub.RefreshHours>0)sub.RefreshHours=State.Preferences.DefaultRefreshHours;sub.Updated=DateTimeOffset.UtcNow;sub.Attempt=sub.Updated;sub.Error="";SelectDefault();Save();}
    public void Remove(Subscription sub){State.Subscriptions.Remove(sub);State.LastWorking.Remove(sub.Id);if(State.AccountSelection==sub.Id)State.AccountSelection=State.Subscriptions.FirstOrDefault()?.Id??"";if(State.HomeSubscription==sub.Id)State.HomeSubscription="";State.Nodes.RemoveAll(n=>n.SubscriptionId==sub.Id);SelectDefault();Save();}
    public void RemoveNode(string id){if(State.Nodes.RemoveAll(n=>n.Id==id)==0)return;foreach(string key in State.LastWorking.Where(pair=>pair.Value.Id==id).Select(pair=>pair.Key).ToArray())State.LastWorking.Remove(key);SelectDefault();Save();}
    internal void RememberWorking(Subscription sub,Node node)
    {
        if(!State.Subscriptions.Contains(sub)||node.SubscriptionId!=sub.Id||!SubscriptionRecovery.Usable(sub))return;
        if(State.LastWorking.TryGetValue(sub.Id,out Node? previous)&&previous.Fingerprint==node.Fingerprint)return;
        State.LastWorking[sub.Id]=node;
        try{Save();}catch{if(previous==null)State.LastWorking.Remove(sub.Id);else State.LastWorking[sub.Id]=previous;throw;}
    }
    private void SelectDefault(){if(!State.Nodes.Any(n=>n.Id==State.Selected))State.Selected=State.Nodes.FirstOrDefault()?.Id??"";}
    public void Reset(bool all){if(all)State=new();else State.Preferences=new();Save();}
    internal void Replace(AppState state){AppState before=State;try{State=state;SelectDefault();Save();}catch{State=before;throw;}}
    public void Backup(string path,string password)=>Atomic(path,PortableBackup.Export(State,password));
    public void Restore(string path,string password){if(new FileInfo(path).Length>8*1024*1024)throw new Exception("Копия больше 8 МБ");PortableBackup.Apply(this,PortableBackup.Inspect(File.ReadAllBytes(path),password));}

}
internal static class J
{
    public static string S(this JsonObject o,string key,string fallback="")=>o[key]?.GetValueKind()==JsonValueKind.String?o[key]!.GetValue<string>():fallback;
    public static int I(this JsonObject o,string key,int fallback=0)=>int.TryParse(o[key]?.ToString(),out int v)?v:fallback;
    public static long L(this JsonObject o,string key,long fallback=0)=>long.TryParse(o[key]?.ToString(),out long v)?v:fallback;
    public static bool B(this JsonObject o,string key,bool fallback=false)=>bool.TryParse(o[key]?.ToString(),out bool v)?v:fallback;
    public static JsonObject Copy(this JsonObject o)=>(JsonObject)o.DeepClone();
}
