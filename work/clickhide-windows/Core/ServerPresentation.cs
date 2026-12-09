using System.Text.RegularExpressions;

namespace ClickHide;

internal static class ServerPresentation
{
    private static readonly Regex LoadMarker = new(@"(?:🟢|🟡|🟠|🔴|⚪|⚫)\uFE0F?\s*([0-9]{1,3})\s*%");

    internal static int? Load(string name)
    {
        Match match = LoadMarker.Match(name);
        return match.Success && int.TryParse(match.Groups[1].Value, out int load) && load <= 100 ? load : null;
    }

    internal static string Title(string name)
    {
        if (Load(name) is null) return name;
        string clean = Regex.Replace(LoadMarker.Replace(name, "", 1), @"\s{2,}", " ").Trim();
        return clean.Length == 0 ? name : clean;
    }
}
