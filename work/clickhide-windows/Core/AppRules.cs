using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
namespace ClickHide;
internal static class AppRules
{
    internal static List<string> Parse(string text)=>text.Split(new[]{'\r','\n'},StringSplitOptions.TrimEntries|StringSplitOptions.RemoveEmptyEntries).Select(Normalize).Distinct(StringComparer.OrdinalIgnoreCase).ToList();
    internal static string Normalize(string value){if(value.Length>2048||value.Any(char.IsControl)||!Path.IsPathFullyQualified(value)||!value.EndsWith(".exe",StringComparison.OrdinalIgnoreCase))throw new Exception("Укажите полный путь к EXE, по одному на строку");return Path.GetFullPath(value);}
    internal static void Validate(Preferences p){if(p.DefaultAppRoute is not ("vpn" or "direct")||p.DirectApps==null||p.VpnApps==null||p.DirectApps.Count+p.VpnApps.Count>1000)throw new Exception("Проверьте правила программ");p.DirectApps=p.DirectApps.Select(Normalize).Distinct(StringComparer.OrdinalIgnoreCase).ToList();p.VpnApps=p.VpnApps.Select(Normalize).Distinct(StringComparer.OrdinalIgnoreCase).ToList();if(p.DirectApps.Intersect(p.VpnApps,StringComparer.OrdinalIgnoreCase).Any())throw new Exception("Одна программа не может быть одновременно в двух списках");}
    internal static bool Due(long expiry,long notified,DateTimeOffset now)=>expiry>now.ToUnixTimeSeconds()&&expiry<=now.ToUnixTimeSeconds()+3*86400&&expiry!=notified;
    internal static string[] Executables(IReadOnlyCollection<string> paths,IReadOnlyCollection<string> other)=>
        paths.Concat(paths.SelectMany(InstalledApps.RelatedExecutables).Except(other,StringComparer.OrdinalIgnoreCase))
             .Distinct(StringComparer.OrdinalIgnoreCase).ToArray();
    internal static string MatchPath(string path)=>"(?i)^"+System.Text.RegularExpressions.Regex.Replace(
        path,@"[\\.+*?()|\[\]{}^$]",match=>"\\"+match.Value)+"$";
}
