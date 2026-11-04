using System.Net;
using System.Net.Http;
using System.Text.Json.Nodes;
using ClickHide;
internal static partial class Tests
{
    static async Task UpdateRecovery()
    {
        Check(Product.Updates=="https://updates.click-hide.ru/updates/windows/latest.json","Production update endpoint uses RU host");await DownloadRecovery();DateTimeOffset now=DateTimeOffset.UtcNow;
        Check(Updates.Due(false,now,DateTimeOffset.MinValue,DateTimeOffset.MinValue,false),"First automatic update check is due");
        Check(!Updates.Due(false,now,now,now,false),"Successful update check retains the daily interval");
        Check(!Updates.Due(false,now.AddMinutes(4),now,now,true)&&Updates.Due(false,now.AddMinutes(5),now,now,true),"Failed update check retries after five minutes rather than twenty-four hours");
        Check(Updates.Due(true,now,now,now,true)&&Updates.Due(false,now.AddMinutes(-1),now,now,true),"Manual retry and clock rollback cannot be blocked by the cooldown");
        foreach(var e in new[]{(new HttpRequestException(HttpRequestError.NameResolutionError,"private synthetic detail"),"DNS"),(new HttpRequestException(HttpRequestError.SecureConnectionError,"private synthetic detail"),"TLS"),(new HttpRequestException("status",null,HttpStatusCode.ServiceUnavailable),"503")})
        {
            string message=Updates.FailureMessage(e.Item1);Check(message.Contains(e.Item2)&&!message.Contains("private synthetic detail"),"Update diagnostic identifies "+e.Item2+" without leaking transport details");
        }
        Check(Updates.FailureMessage(new TaskCanceledException()).Contains("вовремя"),"Timeout has an actionable update message");
        using FakeHttp unavailable=new((_,_)=>Response(HttpStatusCode.ServiceUnavailable,"fixture"));
        try{await Updates.Check(CancellationToken.None,unavailable);throw new Exception("HTTP failure accepted");}catch(IOException e){Check(e.Message.Contains("503"),"Actual update request preserves HTTP status in the error");}
        using FakeHttp offline=new((_,_)=>throw new HttpRequestException(HttpRequestError.NameResolutionError,"fixture DNS"));
        try{await Updates.Check(CancellationToken.None,offline);throw new Exception("DNS failure accepted");}catch(IOException e){Check(e.Message.Contains("DNS"),"Actual update request classifies DNS failure");}
        using FakeHttp html=new((_,_)=>Response(HttpStatusCode.OK,"<html>synthetic captive portal</html>"));
        try{await Updates.Check(CancellationToken.None,html);throw new Exception("HTML accepted");}catch(IOException e){Check(e.Message.Contains("JSON"),"Captive portal is not mistaken for valid update metadata");}
        using FakeHttp unsigned=new((_,_)=>Response(HttpStatusCode.OK,"{\"payload\":\"e30=\",\"signature\":\"AAAA\"}"));
        await RejectAsync(async()=>await Updates.Check(CancellationToken.None,unsigned),"Recovery cannot accept an unsigned Windows feed");
        string fatal="sing-box.exe FATAL start inbound/tun[tun-in]: configure tun interface: set ipv6 address: The object already exists.";
        Check(NativeSession.StartupFailureHint(fatal).StartsWith("Адрес VPN-интерфейса уже занят")&&NativeSession.StartupFailureHint(fatal).Contains(fatal),"Duplicate TUN address explains competing VPN and retains core details");
        Check(NativeSession.StartupFailureHint("FATAL permission denied")=="FATAL permission denied","Unrelated native failures are not mislabeled as another VPN");
    }
}

