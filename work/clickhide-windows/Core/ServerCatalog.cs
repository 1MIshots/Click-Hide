using System;
using System.Collections.Generic;
using System.Linq;

namespace ClickHide;

// Filtering never changes the selected or active server, nor the provider's order.
internal static class ServerCatalog
{
    internal static IReadOnlyList<Node> Select(AppState state,string query,Func<Node,long?> latency)
    {
        string[] terms=(query??"").Split((char[]?)null,StringSplitOptions.RemoveEmptyEntries);
        Dictionary<string,string> owners=state.Subscriptions.GroupBy(s=>s.Id).ToDictionary(g=>g.Key,g=>SubscriptionLabels.Title(g.First())+" "+SubscriptionLabels.Account(g.First()),StringComparer.Ordinal);
        bool filtered=state.HomeSubscription.Length>0&&state.Subscriptions.Any(s=>s.Id==state.HomeSubscription);
        IEnumerable<Node> values=state.Nodes.Where(n=>(!filtered||n.SubscriptionId==state.HomeSubscription)&&(!state.FavoritesOnly||n.Favorite));
        values=values.Where(n=>{string text=n.Name+" "+n.Kind+" "+n.Description+" "+owners.GetValueOrDefault(n.SubscriptionId,"");return terms.All(t=>text.Contains(t,StringComparison.OrdinalIgnoreCase));});
        return (state.CatalogSort switch
        {
            "name"=>values.OrderBy(n=>n.Name,StringComparer.OrdinalIgnoreCase),
            "latency"=>values.Select(n=>(Node:n,Delay:latency(n))).OrderBy(v=>v.Delay is >=0?0:1).ThenBy(v=>v.Delay is >=0?v.Delay:long.MaxValue).Select(v=>v.Node),
            _=>values
        }).ToArray();
    }
}

// Only recent measurements from the same server and probe settings may rank servers.
internal sealed class ProbeResults
{
    internal int Count=>results.Count;
    internal void Clear()=>results.Clear();
    internal static readonly TimeSpan Lifetime=TimeSpan.FromMinutes(5);
    private readonly Dictionary<string,(long Delay,DateTimeOffset At)> results=new();
    internal void Set(string key,long delay,DateTimeOffset now){Prune(now);results[key]=(delay,now);}
    internal long? Get(string key,DateTimeOffset now)=>results.TryGetValue(key,out var value)&&now-value.At>=TimeSpan.Zero&&now-value.At<Lifetime?value.Delay:null;
    internal bool Prune(DateTimeOffset now){string[] expired=results.Where(v=>now-v.Value.At>=Lifetime||now<v.Value.At).Select(v=>v.Key).ToArray();foreach(string key in expired)results.Remove(key);return expired.Length>0;}
}

internal static class ConnectionOverview
{
    internal static string Mode(Preferences p)=>p.TunnelMode switch{"proxy"=>"PROXY ONLY","tun"=>"TUN ONLY",_=>"TUN + PROXY"};
    internal static string Rules(Preferences p)
    {
        string apps=!p.TunEnabled?"Правила программ: нужен TUN":p.AppRouting?$"Программы: ↗ {p.DirectApps.Count} · VPN {p.VpnApps.Count}\nОстальные: {(p.DefaultAppRoute=="direct"?"напрямую":"по правилам сайтов")}":"Программы: по правилам сайтов";
        return "DNS: "+(p.Dns=="cloudflare"?"Cloudflare":p.Dns=="quad9"?"Quad9":"Google")+"\n"+apps+"\nНапрямую: "+string.Join(" · ",new[]{p.RuDirect?"РФ":"",p.LanDirect?"LAN":"",p.RuDirect&&p.Domains().Length>0?p.Domains().Length+" домен(ов)":""}.Where(v=>v.Length>0).DefaultIfEmpty("нет исключений"));
    }
}
