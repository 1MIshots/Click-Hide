using ClickHide;
using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
internal static partial class Tests
{
 sealed class StalledDownload:Stream{
 public override bool CanRead=>true;public override bool CanSeek=>false;public override bool CanWrite=>false;public override long Length=>16000;public override long Position{get=>0;set=>throw new NotSupportedException();}
 public override async ValueTask<int> ReadAsync(Memory<byte> b,CancellationToken t=default){await Task.Delay(Timeout.Infinite,t);return 0;}
 public override int Read(byte[] b,int o,int c)=>throw new NotSupportedException();public override void Flush(){}public override long Seek(long o,SeekOrigin s)=>throw new NotSupportedException();public override void SetLength(long n)=>throw new NotSupportedException();public override void Write(byte[] b,int o,int c)=>throw new NotSupportedException();}
 sealed class ImmediateProgress:IProgress<UpdateProgress>{public List<UpdateProgress> Values=new();public void Report(UpdateProgress p)=>Values.Add(p);}
 static async Task DownloadRecovery(){
 byte[] bytes=RandomNumberGenerator.GetBytes(16000);string sha=Convert.ToHexString(SHA256.HashData(bytes));Release release=new(){Build=Updates.CurrentBuild+1,Size=16000,Sha256=sha,Url="https://click.cs2-stats.ru/updates/windows/fixture.zip"};string folder=Path.Combine(Root,"transfer-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(folder);string partial=Path.Combine(folder,"ClickHide-"+release.Build+"-windows-x64.zip."+sha[..12]+".part");
 try{
 using FakeHttp stalled=new((_,_)=>new(HttpStatusCode.OK){Content=new StreamContent(new StalledDownload())});var clock=System.Diagnostics.Stopwatch.StartNew();await RejectAsync(async()=>await Updates.Download(release,CancellationToken.None,stalled,folder,idleTimeout:TimeSpan.FromMilliseconds(100)),"Stalled body after headers has a bounded idle timeout");Check(clock.ElapsedMilliseconds<3000,"Body timeout fires promptly");
 File.WriteAllBytes(partial,bytes[..4000]);ImmediateProgress progress=new();using FakeHttp range=new((r,_)=>{Check(r.Headers.Range!.Ranges.Single().From==4000,"Retry requests remaining bytes");var response=new HttpResponseMessage(HttpStatusCode.PartialContent){Content=new ByteArrayContent(bytes[4000..])};response.Content.Headers.ContentRange=new(4000,15999,16000);return response;});string result=await Updates.Download(release,CancellationToken.None,range,folder,progress);Check(File.ReadAllBytes(result).SequenceEqual(bytes)&&!File.Exists(partial),"Resumed file passes SHA-256 and commits atomically");Check(progress.Values.Any(p=>p.Received==4000)&&progress.Values.Any(p=>p.Verifying),"Progress distinguishes transfer and verification");
 using FakeHttp cached=new((_,_)=>throw new Exception("Unexpected request"));Check(await Updates.Download(release,CancellationToken.None,cached,folder)==result,"Verified complete cache avoids redownload");File.Delete(result);
 File.WriteAllBytes(partial,bytes[..4000]);using FakeHttp ignored=new((_,_)=>new(HttpStatusCode.OK){Content=new ByteArrayContent(bytes)});await Updates.Download(release,CancellationToken.None,ignored,folder);Check(File.ReadAllBytes(result).SequenceEqual(bytes),"Ignored Range safely restarts download");File.Delete(result);
 File.WriteAllBytes(partial,new byte[16000]);await RejectAsync(async()=>await Updates.Download(release,CancellationToken.None,cached,folder),"Corrupt resumed payload fails SHA-256");Check(!File.Exists(partial),"Corrupt partial is removed");using CancellationTokenSource cancel=new(80);using FakeHttp wait=new((_,_)=>new(HttpStatusCode.OK){Content=new StreamContent(new StalledDownload())});await RejectAsync(async()=>await Updates.Download(release,cancel.Token,wait,folder),"User cancellation interrupts body transfer");
 }finally{Directory.Delete(folder,true);}}
}
