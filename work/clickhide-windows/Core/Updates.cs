using System;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Threading;
using System.Threading.Tasks;

namespace ClickHide;
internal sealed class Release
{
    [System.Text.Json.Serialization.JsonIgnore]public string SignedManifest{get;set;}="";
    public int Build{get;set;}public string Version{get;set;}="";public string Url{get;set;}="";public string Sha256{get;set;}="";public long Size{get;set;}public string Notes{get;set;}="";
}
internal readonly record struct UpdateProgress(long Received,long Total,bool Verifying=false);
internal static class Updates
{
    public const int CurrentBuild=20;
    public static Release Verify(string manifest){if(manifest.Length>65536)throw new Exception("Некорректный размер канала обновлений");JsonObject root=JsonNode.Parse(manifest)!.AsObject();byte[] payload=Convert.FromBase64String(root.S("payload")),signature=Convert.FromBase64String(root.S("signature"));using Stream key=typeof(Updates).Assembly.GetManifestResourceStream("ClickHide.update-public.pem")??throw new Exception("Нет ключа обновлений");using StreamReader reader=new(key);using ECDsa ec=ECDsa.Create();ec.ImportFromPem(reader.ReadToEnd());if(!ec.VerifyData(payload,signature,HashAlgorithmName.SHA256,DSASignatureFormat.Rfc3279DerSequence))throw new Exception("Не удалось проверить подпись обновления");JsonObject data=JsonNode.Parse(payload)!.AsObject();if(data.I("schema")!=1||data.S("platform")!="windows-x64")throw new Exception("Обновление предназначено для другой платформы");Release release=data.Deserialize<Release>(Product.Json)??throw new Exception();if(release.Build<1||release.Size<10000||release.Size>600*1024*1024||!System.Text.RegularExpressions.Regex.IsMatch(release.Sha256,@"^[0-9a-fA-F]{64}$")||!Network.SameOrigin(Parser.Https(release.Url),Parser.Https(Product.Updates)))throw new Exception("Неверные данные обновления");release.SignedManifest=manifest;return release;}
    public static bool Due(bool manual,DateTimeOffset now,DateTimeOffset lastAttempt,DateTimeOffset lastSuccess,bool failed){DateTimeOffset previous=failed?lastAttempt:lastSuccess;return manual||previous==DateTimeOffset.MinValue||now<previous||now-previous>=(failed?TimeSpan.FromMinutes(5):TimeSpan.FromHours(24));}
    internal static string FailureMessage(Exception error)
    {
        if(error is OperationCanceledException)return "Сервер обновлений не ответил вовремя. Повторите проверку.";
        if(error is HttpRequestException http)
        {
            if(http.StatusCode is HttpStatusCode status)return "Сервер обновлений вернул HTTP "+(int)status+". Повторите проверку позже.";
            return http.HttpRequestError switch{HttpRequestError.NameResolutionError=>"Не удалось определить адрес сервера обновлений (DNS). Проверьте подключение к сети.",HttpRequestError.SecureConnectionError=>"Не удалось установить защищённое соединение с сервером обновлений (TLS). Проверьте дату устройства и сеть.",HttpRequestError.ConnectionError=>"Не удалось подключиться к серверу обновлений. Проверьте сеть и повторите проверку.",_=>"Соединение с сервером обновлений прервано. Повторите проверку."};
        }
        return NativeSession.Redact(error.Message);
    }
    public static async Task<Release?> Check(CancellationToken token,HttpMessageHandler? handler=null)
    {
        try{using HttpClient client=new(handler??new HttpClientHandler{AllowAutoRedirect=false});client.Timeout=TimeSpan.FromSeconds(15);using HttpRequestMessage request=new(HttpMethod.Get,Product.Updates);Network.Headers(request,false);using HttpResponseMessage response=await client.SendAsync(request,HttpCompletionOption.ResponseHeadersRead,token);if(response.StatusCode==HttpStatusCode.NotFound)return null;if(response.StatusCode!=HttpStatusCode.OK)throw new HttpRequestException("Update HTTP status",null,response.StatusCode);if(response.Content.Headers.ContentLength>65536)throw new Exception("Ответ обновлений слишком большой");using Stream stream=await response.Content.ReadAsStreamAsync(token);using MemoryStream output=new();byte[] bytes=new byte[4096];int n;while((n=await stream.ReadAsync(bytes,token))>0){if(output.Length+n>65536)throw new Exception("Ответ обновлений слишком большой");output.Write(bytes,0,n);}return Verify(System.Text.Encoding.UTF8.GetString(output.ToArray()));}
        catch(OperationCanceledException)when(token.IsCancellationRequested){throw;}
        catch(Exception error)when(error is HttpRequestException or OperationCanceledException){throw new IOException(FailureMessage(error),error);}
        catch(JsonException error){throw new IOException("Сервер обновлений вернул некорректное описание версии (JSON). Повторите проверку позже.",error);}
    }
    public static async Task<string> Download(Release release,CancellationToken token,HttpMessageHandler? handler=null,string? directory=null,IProgress<UpdateProgress>? progress=null,TimeSpan? idleTimeout=null)
    {
        if(release.Build<=CurrentBuild)throw new Exception("Установлена актуальная версия");
        string folder=directory??Path.Combine(Product.Data,"updates");Directory.CreateDirectory(folder);
        string target=Path.Combine(folder,"ClickHide-"+release.Build+"-windows-x64.zip"),partial=target+"."+release.Sha256[..12]+".part";
        TimeSpan idle=idleTimeout??TimeSpan.FromSeconds(30);
        using var deadline=CancellationTokenSource.CreateLinkedTokenSource(token);deadline.CancelAfter(TimeSpan.FromHours(2));
        async Task<bool> Valid(string path){if(!File.Exists(path)||new FileInfo(path).Length!=release.Size)return false;progress?.Report(new(release.Size,release.Size,true));return await Task.Run(()=>{using var f=File.OpenRead(path);return Convert.ToHexString(SHA256.HashData(f)).Equals(release.Sha256,StringComparison.OrdinalIgnoreCase);},deadline.Token);}
        if(await Valid(target))return target;
        long received=File.Exists(partial)?new FileInfo(partial).Length:0;
        if(received>release.Size){File.Delete(partial);received=0;}
        try
        {
            if(received<release.Size)
            {
                using HttpClient client=new(handler??new HttpClientHandler{AllowAutoRedirect=false,UseProxy=false});client.Timeout=Timeout.InfiniteTimeSpan;
                using HttpRequestMessage request=new(HttpMethod.Get,Parser.Https(release.Url));Network.Headers(request,false);
                if(received>0)request.Headers.Range=new(received,null);
                using var headers=CancellationTokenSource.CreateLinkedTokenSource(deadline.Token);headers.CancelAfter(idle);
                using var response=await client.SendAsync(request,HttpCompletionOption.ResponseHeadersRead,headers.Token).ConfigureAwait(false);
                headers.CancelAfter(Timeout.InfiniteTimeSpan);bool resumed=response.StatusCode==HttpStatusCode.PartialContent&&received>0;
                if(resumed){var range=response.Content.Headers.ContentRange;if(range==null||range.Unit!="bytes"||range.From!=received||range.To!=release.Size-1||range.Length!=release.Size)throw new IOException("Сервер вернул неверный диапазон обновления");}
                else if(response.StatusCode==HttpStatusCode.OK)received=0;
                else throw new IOException("Сервер обновлений вернул HTTP "+(int)response.StatusCode);
                if(response.Content.Headers.ContentLength is long length&&length!=release.Size-received)throw new IOException("Неверный размер файла обновления");
                await using Stream input=await response.Content.ReadAsStreamAsync(deadline.Token).ConfigureAwait(false);
                await using(var output=new FileStream(partial,resumed?FileMode.Append:FileMode.Create,FileAccess.Write,FileShare.Read,65536,FileOptions.Asynchronous))
                {
                    byte[] buffer=new byte[65536];long last=0;progress?.Report(new(received,release.Size));
                    while(true)
                    {
                        using var chunk=CancellationTokenSource.CreateLinkedTokenSource(deadline.Token);chunk.CancelAfter(idle);
                        int n;try{n=await input.ReadAsync(buffer,chunk.Token).ConfigureAwait(false);}catch(OperationCanceledException)when(!deadline.IsCancellationRequested){throw new IOException("Передача обновления остановилась на 30 секунд. Повторите установку — загрузка продолжится.");}
                        if(n==0)break;
                        received+=n;if(received>release.Size){output.Close();File.Delete(partial);throw new IOException("Размер обновления превышен");}
                        await output.WriteAsync(buffer.AsMemory(0,n),deadline.Token).ConfigureAwait(false);
                        if(Environment.TickCount64-last>=250){last=Environment.TickCount64;progress?.Report(new(received,release.Size));}
                    }
                }
                if(received!=release.Size)throw new IOException("Соединение прервано. Повторите установку — загрузка продолжится.");
            }
            if(!await Valid(partial).ConfigureAwait(false)){File.Delete(partial);throw new IOException("Контрольная сумма обновления не совпала. Повторите загрузку.");}
            File.Move(partial,target,true);return target;
        }
        catch(OperationCanceledException)when(!token.IsCancellationRequested){throw new IOException("Сервер обновлений не ответил вовремя. Повторите установку — загрузка продолжится.");}
    }
}

