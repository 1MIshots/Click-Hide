using System;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
namespace ClickHide;
internal static class SubscriptionLabels
{
    public static string Clean(string? raw,int limit)=>Regex.Replace(Regex.Replace(raw??"",@"[\p{Cc}\p{Cf}]"," "),@"\s+"," ").Trim() is string v?v[..Math.Min(v.Length,limit)]:"";
    private static string Host(Subscription sub){try{return new Uri(sub.Url).IdnHost;}catch{return "";}}
    public static string Title(Subscription sub){string name=Clean(sub.Title,200),host=Host(sub);if(name.Length==0||name.Contains("://"))return "Подписка";return host.Length==0?name:Regex.Replace(name,Regex.Escape(host),"Подписка",RegexOptions.IgnoreCase);}
    public static string Id(Subscription sub)=>Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(sub.Id.Length>0?sub.Id:sub.Url)))[..8];
    public static string Account(Subscription sub){string name=Clean(sub.Account.S("username",(sub.Account["user"] as System.Text.Json.Nodes.JsonObject)?.S("username")??""),80),host=Host(sub);return host.Length==0?name:Regex.Replace(name,Regex.Escape(host),"…",RegexOptions.IgnoreCase);}
    public static string Contact(Subscription sub){if(sub.Account["registration"] is not System.Text.Json.Nodes.JsonObject r)return "";if(r.S("kind")=="website"){string email=Clean(r.S("email"),254);return Regex.IsMatch(email,@"^[^@\s]+@[^@\s]+\.[^@\s]+$")?"Почта: "+email:"";}if(r.S("kind")=="telegram"){string name=Clean(r.S("username"),64).TrimStart('@');return Regex.IsMatch(name,@"^[A-Za-z0-9_]{1,64}$")?"Telegram: @"+name:"Telegram: имя пользователя не задано";}return "";}
    public static string Detail(Subscription sub){string account=Account(sub),contact=Contact(sub);return (account.Length>0?"Аккаунт: "+account+" · ":"")+"ID "+Id(sub)+(contact.Length>0?"\n"+contact:"");}
}
internal static class PingResult
{
    public static string Format(long delay,string style)=>delay==-2?"…":delay<0?(style=="time"?"н/д":"Недоступен"):style=="status"?"Доступен":(style=="both"?"● ":"")+delay+" мс";
    public static string Key(Node node,Preferences p)=>node.Fingerprint+"/"+p.PingType+"/"+p.PingUrl+"/"+p.PingTimeout+"/"+p.ProxyPingTimeout;
}
