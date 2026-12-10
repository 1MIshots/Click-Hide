using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Security.Cryptography;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using ClickHide;

internal static partial class Tests
{
    static int count;static string Family="all";
    static string Root=Path.GetFullPath(Path.Combine(AppContext.BaseDirectory,"../../../../../qa"));
    static readonly string Id="fb56478b-e13d-4559-988c-11b16cb5fd0c";
    static Node Sample()=>Parser.Parse("vless://"+Id+"@node.example:443?type=grpc&serviceName=fixture&security=reality&sni=example.com&fp=chrome&pbk=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA#%F0%9F%87%A9%F0%9F%87%AA%20%D0%93%D0%B5%D1%80%D0%BC%D0%B0%D0%BD%D0%B8%D1%8F%20%2F%20%D0%9E%D1%81%D0%BD%D0%BE%D0%B2%D0%BD%D0%BE%D0%B9")[0];
    static void Check(bool ok,string label){if(!ok)throw new Exception(label);Console.WriteLine("PASS "+label);count++;}
    static void Reject(Action action,string label){try{action();}catch{Check(true,label);return;}throw new Exception("Expected rejection: "+label);}
    static async Task RejectAsync(Func<Task> action,string label){try{await action();}catch{Check(true,label);return;}throw new Exception("Expected rejection: "+label);}
    [STAThread]static int Main(string[] args)
    {
        Directory.CreateDirectory(Root);
        if(args.Length>0&&args[0] is "--proxy-worker" or "--tunnel-worker")return Entry.Main(args);
        if(args.Contains("--parity-tun"))return ParityTun().GetAwaiter().GetResult();
        if(args.Length==2&&args[0]=="--worker-memory")return WorkerMemory(args[1]).GetAwaiter().GetResult();
        if(args.Contains("--isolated-tun")){return IsolatedTun().GetAwaiter().GetResult();}
        if(args.Contains("--switch-benchmark"))return SwitchBenchmark().GetAwaiter().GetResult();
        SynchronizationContext.SetSynchronizationContext(null);
        if(args.Length==3&&args[0]=="--migration-check"){
            try{Release release=Updates.Verify(File.ReadAllText(args[1]));Check(release.Build==9&&release.Url.StartsWith("https://updates.click-hide.ru/"),"RU manifest verifies with production key and origin");try{Updates.Verify(File.ReadAllText(args[2]));throw new Exception("Legacy origin accepted by RU client");}catch(Exception e)when(e.Message=="Неверные данные обновления"){Check(true,"Legacy signature is valid but RU client retains origin restriction");}JsonObject old=JsonNode.Parse(Convert.FromBase64String(JsonNode.Parse(File.ReadAllText(args[2]))!.AsObject().S("payload")))!.AsObject();Check(Network.SameOrigin(Parser.Https(old.S("url")),Parser.Https("https://click.cs2-stats.ru/updates/windows/latest.json"))&&old.I("build")>8,"Legacy feed satisfies old client origin and increasing build");return 0;}catch(Exception e){Console.WriteLine(e);return 1;}}
        if(args.Length==2&&args[0]=="--verify-manifest")
        {
            try
            {
                string text=File.ReadAllText(args[1]);Release verified=Updates.Verify(text);Check(verified.Version==Product.Version&&verified.Build==Updates.CurrentBuild,"Published manifest verifies with the embedded Windows update key");
                JsonObject manifest=JsonNode.Parse(text)!.AsObject();JsonObject payload=JsonNode.Parse(Convert.FromBase64String(manifest.S("payload")))!.AsObject();payload["version"]="9.9.9";manifest["payload"]=Convert.ToBase64String(Encoding.UTF8.GetBytes(payload.ToJsonString()));Reject(()=>Updates.Verify(manifest.ToJsonString()),"Modified manifest cannot reuse the release signature");return 0;
            }
            catch(Exception error){Console.WriteLine(error);return 1;}
        }
        try{Family=args.FirstOrDefault(a=>a.StartsWith("--family="))?.Split("=",2)[1]??"all";if(Family=="all"||Family=="logic"){Unit();Preview();ParityConfig().GetAwaiter().GetResult();if(!args.Contains("--ui-only")){NetworkTests().GetAwaiter().GetResult();MoreNetworkTests().GetAwaiter().GetResult();UpdateRecovery().GetAwaiter().GetResult();SelectionQueueTests().GetAwaiter().GetResult();BrokerLifecycle().GetAwaiter().GetResult();FatalStartup().GetAwaiter().GetResult();}}if(!args.Contains("--ui-only")&&Family!="logic")Protocols().GetAwaiter().GetResult();Console.WriteLine("TOTAL PASS "+count);return 0;}
        catch(Exception e){Console.WriteLine("FAIL "+e);return 1;}
    }
    static void Unit()
    {
        ReleaseUnit();ParityUnit();DualFeatures();CatalogUnit();
        string protocolFixture=@"Software\ClickHide-QA-"+Guid.NewGuid().ToString("N");
        try{Shortcuts.RegisterProtocol(@"C:\Synthetic Folder\ClickHide.exe",protocolFixture);using var protocol=Microsoft.Win32.Registry.CurrentUser.OpenSubKey(protocolFixture);using var command=protocol!.OpenSubKey(@"shell\open\command");Check(protocol.GetValue("URL Protocol") is string&&command!.GetValue("")?.ToString()=="\"C:\\Synthetic Folder\\ClickHide.exe\" \"%1\"","Fresh installation registers a quoted URL scheme for the current user");Shortcuts.RegisterProtocol(@"C:\New Folder\ClickHide.exe",protocolFixture);using var updated=protocol.OpenSubKey(@"shell\open\command");Check(updated!.GetValue("")?.ToString()==Shortcuts.ProtocolCommand(@"C:\New Folder\ClickHide.exe"),"Protocol registration follows the updated executable");}finally{Microsoft.Win32.Registry.CurrentUser.DeleteSubKeyTree(protocolFixture,false);}
        Node tuic=Parser.Parse("tuic://"+Id+":p%3Aa%2Bss@node.example:443?sni=example.com&alpn=h3&congestion_control=bbr&udp_relay_mode=quic#TUIC")[0];
        Check(tuic.Kind=="tuic"&&tuic.Description=="TUIC / QUIC / TLS"&&tuic.Config.S("password")=="p:a+ss"&&Configuration.DirectOutbound(tuic).S("uuid")==Id,"TUIC v5 credentials and optional transport parameters survive import and core sanitization");
        Reject(()=>Parser.Parse("tuic://legacy-token@node.example:443"),"TUIC v4 token links rejected explicitly");
        Reject(()=>Parser.Parse("tuic://"+Id+":password@node.example:443?insecure=1"),"TUIC cannot disable certificate verification");
        var oldPrefs=JsonSerializer.Deserialize<Preferences>("{\"PingType\":\"GET\"}")!;oldPrefs.Validate();Check(oldPrefs.PingType=="GET","Old GET settings retain Proxy GET semantics");new Preferences{PingType="HEAD"}.Validate();
        string link=Path.Combine(Root,"shortcut-fixture.lnk");Shortcuts.Write(link,Product.Exe,Product.Base);Check(File.Exists(link)&&Shortcuts.Target(link)==Product.Exe,"Windows shortcut has the correct executable, including paths with spaces");File.Delete(link);
        JsonObject tun=Configuration.Sing(Sample(),new(),34567,"user","secret",Path.Combine(Product.Base,"Assets","rules"),Path.Combine(Root,"elevated-vendor"),45678,"user","secret",true);
        Check(tun["route"]!["rules"]!.AsArray().OfType<JsonObject>().Any(r=>r["process_path"] is JsonArray paths&&paths.Any(v=>v!.ToString()==Path.Combine(Product.Base,"vendor","sing-box.exe"))),"Active TUN excludes the exact installed probe executable as well as elevated sidecars");Check(tun["route"]!["rules"]![0]?["process_path"] is JsonArray,"Own probe bypass runs before sniffing, DNS interception and IPv6 filtering");
        Check(System.Net.IPAddress.TryParse(Configuration.PhysicalDns("8.8.8.8"),out var resolver)&&resolver.AddressFamily==AddressFamily.InterNetwork,"Probe bootstrap DNS comes from a physical network or a valid fallback");

        using(var invalidFrame=new MemoryStream(BitConverter.GetBytes(3000000)))
        using(var channel=new PipeChannel(invalidFrame))Reject(()=>channel.Receive().GetAwaiter().GetResult(),"Oversized IPC message rejected before allocation");
        byte[] qr=(byte[])typeof(MainWindow).GetMethod("QrBytes",BindingFlags.Static|BindingFlags.NonPublic)!.Invoke(null,new object[]{"https://provider.example/sub/qr-fixture"})!;
        string qrPath=Path.Combine(Root,"qr-fixture.png");File.WriteAllBytes(qrPath,qr);
        Check(MainWindow.ReadQr(qrPath)=="https://provider.example/sub/qr-fixture","QR export and image import preserve the subscription");File.Delete(qrPath);
        Node n=Sample();Check(n.Description=="VLESS / GRPC / REALITY","Protocol subtitle includes transport and security");
        string url="https://provider.example/sub/fixture";
        Check(Parser.Unwrap("clickhide://import?url="+Uri.EscapeDataString(url))==url,"Website deep-link unwraps the subscription");
        Check(Parser.Unwrap("clickhide://add/"+Uri.EscapeDataString(url))==url,"Path-based deep-link import");
        Check(Parser.SubscriptionKey(url)==Parser.SubscriptionKey("https://PROVIDER.example:443/api/sub/fixture#title"),"Duplicate normalization keeps one subscription");
        Check(Parser.SubscriptionKey(url+"?token=a")!=Parser.SubscriptionKey(url+"?token=b"),"Different query tokens remain distinct");
        Check(Parser.Parse(Convert.ToBase64String(Encoding.UTF8.GetBytes("anytls://test-secret@node.example:443#Test\nhy2://test-secret@node.example:443#HY2"))).Count==2,"Base64 subscriptions import every node");
        Reject(()=>Parser.Https("http://provider.example/sub/x"),"Cleartext subscription URL rejected");
        Reject(()=>Parser.Parse("hy2://test@node.example:443?insecure=1"),"TLS verification cannot be disabled");
        Reject(()=>Parser.Parse("vless://"+Id+"@127.0.0.1:1?type=tcp&security=tls#device%20limit"),"Device limit cannot become a fake server");
        string identity=Product.Id;string folder=Path.Combine(Root,"store-"+Guid.NewGuid().ToString("N"));Store state=new(folder);
        try
        {
            state.AddCustom(new[]{n});state.AddSubscription(url);state.State.Preferences.Accent="#B79AFF";state.Save();
            Check(!Encoding.UTF8.GetString(File.ReadAllBytes(Path.Combine(folder,"profiles.bin"))).Contains(Id),"Saved profiles are encrypted with Windows DPAPI");
            Reject(()=>state.AddSubscription(url+"#duplicate"),"Duplicate subscription blocked before a network request");
            Check(new Store(folder).State.Nodes[0].Id==n.Id,"Encrypted profile survives restart");
            string backup=Path.Combine(folder,"backup.chw");state.Backup(backup,"test-password");
            Reject(()=>state.Restore(backup,"wrong-password"),"Wrong backup password rejected without altering current state");
            Check(state.State.Nodes.Count==1,"Failed restore preserves profiles");state.Reset(true);Check(state.State.Nodes.Count==0&&Product.Id==identity,"Full reset preserves the stable Windows HWID");
            state.Restore(backup,"test-password");Check(state.State.Nodes.Count==1&&state.State.Preferences.Accent=="#B79AFF","Encrypted backup restores settings and profiles");
            var prefs=JsonSerializer.Deserialize<Preferences>("{}")!;Check(prefs.RuDirect&&!prefs.Ipv6&&prefs.PingType=="GET","Old settings use intended defaults");
            Reject(()=>new Preferences{Accent="invalid"}.Validate(),"Invalid imported colors rejected");
            Reject(()=>new Preferences{CornerRadius=13}.Validate(),"Unknown corner style rejected");Reject(()=>new Preferences{ButtonStyle="neon"}.Validate(),"Unknown connect button style rejected");Reject(()=>new Preferences{Theme="sepia"}.Validate(),"Unknown theme rejected");
            foreach(string theme in Palette.Themes){var look=new Preferences{Theme=theme,Accent="#FFFF00",CornerRadius=28,ButtonStyle="outline",ReduceMotion=true};look.Validate();Palette palette=new(look);Color accent=((SolidColorBrush)palette.Accent).Color;Check(palette.Radius==1.4&&(palette.Light?Palette.Luminance(accent)<=.32:Palette.Luminance(accent)>=.38),"Custom accent stays readable in "+theme);}
            Check(NativeSession.Redact("https://provider.example/sub/secret "+Id+" test-secret",new Node{Config=new(){["password"]="test-secret"}})=="[URL скрыт] [ID] ***","Logs redact link tokens, UUIDs and passwords");
            const string tcpClose="ERROR[0019] [1 2.31s] connection: connection download closed: close tcp 172.19.0.1:46020->192.0.2.1:443: endpoint not connected";
            Check(NativeSession.IsTcpCloseNotice(tcpClose)&&NativeSession.IsTcpCloseNotice(tcpClose.Replace("download","upload")),"TCP close race is classified as diagnostic");
            Check(!NativeSession.IsTcpCloseNotice(tcpClose.Replace("close tcp","dial tcp"))&&!NativeSession.IsTcpCloseNotice(tcpClose.Replace("endpoint not connected","connection reset by peer")),"Dial and reset errors remain visible");
            Reject(()=>Updates.Verify("{\"payload\":\"e30=\",\"signature\":\"AAAA\"}"),"Unsigned update feed rejected");
        }
        finally{Directory.Delete(folder,true);}
    }
    static void Preview()
    {
        _=new Application();string folder=Path.Combine(Root,"preview-store-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(folder);Store store=new(folder);
        store.State.Nodes.Clear();store.State.Subscriptions.Clear();Subscription sub=new(){Id="demo",Url="https://provider.example/sub/demo",WebUrl="https://www.click-hide.ru/auth/magic/synthetic-desktop-token-1?from=app",Updated=DateTimeOffset.Now,Download=4237860123,Total=0,Announce="ЕСЛИ ПОДПИСКА НЕ РАБОТАЕТ — НАЖМИТЕ «⟳»\nПО КНОПКЕ \"i\" СЛЕВА ОТ ТРАФИКА, МОЖНО ПРОДЛИТЬ ПОДПИСКУ БЕЗ ВХОДА В ТЕЛЕГРАМ/САЙТ!\nНОЧЬЮ С 00:30–1:00 БУДУТ ТЕХНИЧЕСКИЕ РАБОТЫ ПО УЛУЧШЕНИЮ СЕРВИСА!!"};
        sub.Account=JsonNode.Parse("""{"expiresAt":1835600000,"daysLeft":184,"deviceCount":2,"deviceLimit":4,"devices":[{"name":"Этот компьютер","model":"Windows PC","os":"Windows","current":true},{"name":"Мой телефон","model":"Android","os":"Android"}],"plans":[{"id":1,"days":30,"price":349,"currency":"RUB","deviceLimit":4}],"nativeReady":false}""")!.AsObject();
        store.State.Subscriptions.Add(sub);string[] names={"[WI-FI] 🇩🇪 Германия / Основной","[WI-FI] 🇩🇪 Германия / Альтернативный","[WI-FI] 🇩🇪 Германия / Экспресс","[WI-FI] 🇳🇱 Нидерланды / Основной","[WI-FI] 🇳🇱 Нидерланды / Альтернативный","[WI-FI] 🇳🇱 Нидерланды / Экспресс","[LTE] 🇷🇺 Россия 4G"};
        for(int i=0;i<names.Length;i++){Node n=i==2||i==5?Parser.Parse("hy2://fixture@"+(i<3?"de.example":"nl.example")+":443?sni=example.com")[0]:Sample();if(n.Kind=="xray"){if(i is 1 or 4 or 6){n.Config["streamSettings"]!["network"]="xhttp";n.Config["streamSettings"]!["xhttpSettings"]=new JsonObject{["path"]="/fixture"};}n.Config["settings"]!["vnext"]![0]!["address"]=i<3?"de.example":i<6?"nl.example":"ru.example";n.Host=i<3?"de.example":i<6?"nl.example":"ru.example";}n.Name=names[i];n.SubscriptionId=sub.Id;store.State.Nodes.Add(n);}store.State.Selected=store.State.Nodes[0].Id;
        MainWindow window=new(store,true){WindowStartupLocation=WindowStartupLocation.Manual,Left=-5000,Top=0,ShowActivated=false};window.Show();
        void Capture(string name){FrameworkElement visual=(FrameworkElement)window.Content;visual.Measure(new(984,631));visual.Arrange(new(new Point(),new Size(984,631)));visual.UpdateLayout();window.Dispatcher.Invoke(()=>{},System.Windows.Threading.DispatcherPriority.ApplicationIdle);RenderTargetBitmap image=new(984,631,96,96,PixelFormats.Pbgra32);image.Render(visual);PngBitmapEncoder encoder=new();encoder.Frames.Add(BitmapFrame.Create(image));using FileStream output=File.Create(Path.Combine(Root,name+".png"));encoder.Save(output);Check(visual.ActualWidth>=960&&visual.ActualWidth<=1000,"UI layout "+name);}
        var eligibility=typeof(MainWindow).GetMethod("CanRefreshAutomatically",BindingFlags.Instance|BindingFlags.NonPublic)!;
        Check(!(bool)eligibility.Invoke(window,new object[]{sub})!&&(bool)eligibility.Invoke(window,new object[]{new Subscription{Id="fresh-fixture"}})!,
            "Windows defers cached subscription refreshes until the tunnel is up and can still populate empty subscriptions");
        CatalogUi(window,store,Capture);Capture("home-dark");CompactLayout(window,sub.Announce);
        window.AcceptInput("clickhide://import?url="+Uri.EscapeDataString(sub.Url),true).GetAwaiter().GetResult();window.UpdateLayout();Check(store.State.Subscriptions.Count==1&&Visuals(window).OfType<TextBlock>().Any(t=>t.Text=="Эта подписка уже добавлена"),"Repeated browser import opens Home without another subscription or request");
        string unconfirmed = "https://unconfirmed.example/sub/fixture";
        window.AcceptInput("clickhide://import?url="+Uri.EscapeDataString(unconfirmed),true).GetAwaiter().GetResult();
        window.UpdateLayout();
        Check(window.DetailCount==1&&store.State.Subscriptions.Count==1&&Visuals(window).OfType<TextBlock>().Any(t=>t.Text=="Домен подписки: unconfirmed.example"),"External subscription shows its host and awaits confirmation");
        typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{0});
        window.AcceptInput("clickhide://import",true).GetAwaiter().GetResult();window.UpdateLayout();Check(Visuals(window).OfType<TextBlock>().Any(t=>t.Text.Contains("нет адреса подписки")),"Invalid external URL reports an error without escaping the UI event handler");
        int windows=Application.Current.Windows.Count;
        window.RecordPing(store.State.Nodes[0],123);
        typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{1});typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{0});
        var cached=(System.Collections.ObjectModel.ObservableCollection<NodeRow>)typeof(MainWindow).GetField("rows",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        Check(cached[0].Latency=="123 мс","Probe results survive navigation between sections");
        typeof(MainWindow).GetMethod("BackupDialog",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);Check(window.DetailCount==1&&Application.Current.Windows.Count==windows,"Backup opens as a detail page without creating another window");Capture("backup-page");
        Sheet first=new(window,new Palette(store.State.Preferences),"First"),second=new(window,new Palette(store.State.Preferences),"Second");first.ShowDialog();second.ShowDialog();first.Close();Check(window.DetailCount==2,"Closing an underlying async page preserves the current detail page");second.Close();
        typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{0});Check(window.DetailCount==0,"Top-level navigation exits detail pages");
        var controller=(VpnController)typeof(MainWindow).GetField("vpn",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        typeof(VpnController).GetProperty("Running")!.SetValue(controller,true);typeof(VpnController).GetProperty("Since")!.SetValue(controller,DateTimeOffset.UtcNow.AddSeconds(-15));typeof(VpnController).GetProperty("ActiveId")!.SetValue(controller,store.State.Selected);typeof(MainWindow).GetMethod("UpdateHero",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);
        var timer=(System.Windows.Controls.TextBlock)typeof(MainWindow).GetField("timerText",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        var card=(System.Windows.Controls.Border)typeof(MainWindow).GetField("connectionCard",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        var flag=(System.Windows.Controls.Image)typeof(MainWindow).GetField("activeFlag",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        Check(timer.Foreground==card.BorderBrush&&flag.Source!=null,"Connected timer and card use the accent and display a drawn flag");Capture("home-connected");typeof(VpnController).GetProperty("Running")!.SetValue(controller,false);
        string?[] homeButtons=Visuals(window).OfType<Button>().Select(button=>System.Windows.Automation.AutomationProperties.GetName(button).Length>0?System.Windows.Automation.AutomationProperties.GetName(button):button.Content?.ToString()).ToArray();
        Check(window.Title=="Click"&&new[]{"Бот","Поддержка","Сайт"}.All(homeButtons.Contains),"Click home shows all three service buttons");
        Button site=Visuals(window).OfType<Button>().Single(button=>System.Windows.Automation.AutomationProperties.GetName(button)=="Сайт");
        Check(site.MinHeight<=32&&site.BorderThickness.Left==1&&site.Background!=Brushes.Transparent,"Subscription website has a visible compact button surface");
        Check(Parser.Web(sub.WebUrl)==sub.WebUrl&&sub.WebUrl.Contains("synthetic-desktop-token-1?from=app"),
            "Personal website URL preserves magic token and query");

        Check(homeButtons.Contains("Главная")&&homeButtons.Contains("Настройки")&&!homeButtons.Contains("▤   Подписка"),"Navigation keeps Home and Settings, and removes the Subscription tab");
        typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{1});Capture("settings");
        store.State.Preferences.Theme="light";typeof(MainWindow).GetField("page",BindingFlags.Instance|BindingFlags.NonPublic)!.SetValue(window,0);typeof(MainWindow).GetMethod("RenderFrame",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);Capture("home-light");
        ParityUi(window,store,Capture);DualUi(window,Capture);AppearanceUi(window,store,Capture);window.Content=null;window.Close();Directory.Delete(folder,true);
    }
    sealed class FakeHttp:HttpMessageHandler
    {
        public List<(string Url,string Hwid,string Ua)> Calls=new();public Func<HttpRequestMessage,int,HttpResponseMessage> Reply;
        public FakeHttp(Func<HttpRequestMessage,int,HttpResponseMessage> reply)=>Reply=reply;
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request,CancellationToken token){Calls.Add((request.RequestUri!.AbsoluteUri,request.Headers.TryGetValues("x-hwid",out var values)?values.First():"",request.Headers.UserAgent.ToString()));return Task.FromResult(Reply(request,Calls.Count));}
    }
    static HttpResponseMessage Response(HttpStatusCode code,string text)=>new(code){Content=new StringContent(text)};
    static async Task NetworkTests()
    {
        using FakeHttp fake=new((request,i)=>{if(i<3){var r=Response(HttpStatusCode.Redirect,"");r.Headers.Location=new Uri(i==1?"https://other.example/sub/test":"https://provider.example/sub/test");return r;}return Response(HttpStatusCode.OK,"hy2://fixture-secret@node.example:443#Demo");});
        using Network network=new(fake);var sub=await network.SubscriptionAsync("https://provider.example/sub/test");
        Check(fake.Calls.Count==3&&fake.Calls[0].Hwid==Product.Id&&fake.Calls[1].Hwid==""&&fake.Calls[2].Hwid=="","HWID never follows a cross-origin redirect, even on a return redirect");
        Check(fake.Calls.All(c=>c.Ua==Product.Agent)&&sub.Nodes.Count==1,"Fixed Windows User-Agent and subscription download");
        using FakeHttp blocked=new((_,_)=>{var r=Response(HttpStatusCode.OK,"hy2://fixture@node.example:443");r.Headers.TryAddWithoutValidation("x-hwid-max-devices-reached","1");return r;});using Network limited=new(blocked);
        await RejectAsync(async()=>await limited.SubscriptionAsync("https://provider.example/sub/x"),"Device-limit response rejected explicitly");
        using FakeHttp fallback=new((_,i)=>Response(HttpStatusCode.OK,i==1?"vless://"+Id+"@127.0.0.1:1?security=tls#unsupported":"{\"links\":[\"anytls://fixture@node.example:443\"]}"));
        using Network api=new(fallback);
        Check((await api.SubscriptionAsync("https://provider.example/sub/x")).Nodes.Count==1&&fallback.Calls[1].Url.Contains("/api/sub/"),"Unsupported-client notice retries the provider JSON API");
        using Network stalled=new(new StalledSubscription());
        var watch=System.Diagnostics.Stopwatch.StartNew();
        bool timedOut=false;
        try{await stalled.SubscriptionAsync("https://provider.example/sub/slow",automatic:true);}
        catch(OperationCanceledException){timedOut=true;}
        Check(timedOut&&watch.Elapsed<TimeSpan.FromSeconds(10),"Unresponsive automatic refresh ends within its short budget");
    }
    sealed class StalledSubscription:HttpMessageHandler
    {
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request,CancellationToken token)
        {
            await Task.Delay(Timeout.InfiniteTimeSpan,token);
            throw new InvalidOperationException("The fixture never sends a response");
        }
    }
    static async Task MoreNetworkTests()
    {
        string pipeName="ClickHide."+Guid.NewGuid().ToString("N");using var server=Broker.CreatePipe(pipeName);
        using var client=new System.IO.Pipes.NamedPipeClientStream(".",pipeName,System.IO.Pipes.PipeDirection.InOut,System.IO.Pipes.PipeOptions.Asynchronous);
        Task connected=server.WaitForConnectionAsync();await client.ConnectAsync();await connected;Check(Broker.GetNamedPipeServerProcessId(client.SafePipeHandle,out uint pipeOwner)&&pipeOwner==Environment.ProcessId,"UAC transport validates the named-pipe owner PID");
        // Check framing independently of the privileged transport as well.
        using MemoryStream memory=new();using PipeChannel frame=new(memory);await frame.Send(new(){["hello"]="Привет"});memory.Position=0;Check((await frame.Receive()).S("hello")=="Привет","IPC length framing preserves UTF-8");
        Check(server.IsConnected,"Restricted UAC pipe accepts the current user");
        string id="desktop-fixture",magic="testMagicToken0123456789";
        List<(string Path,string Body,string Bearer,bool Idempotency)> posts=new();
        using FakeHttp fake=new((request,_)=>
        {
            string path=request.RequestUri!.AbsolutePath;
            if(request.Method==HttpMethod.Get)return Response(HttpStatusCode.OK,"{\"ok\":true,\"user\":{\"shortUuid\":\""+id+"\",\"magicToken\":\""+magic+"\",\"limitIp\":2}}");
            string body=request.Content!.ReadAsStringAsync().GetAwaiter().GetResult();posts.Add((path,body,request.Headers.Authorization?.Parameter??"",request.Headers.Contains("Idempotency-Key")));
            if(path.EndsWith("/account"))return Response(HttpStatusCode.OK,"{\"ok\":true,\"schema\":1,\"subscriptionId\":\""+id+"\",\"deviceLimit\":2,\"deviceCount\":1}");
            return Response(HttpStatusCode.OK,"{\"ok\":true,\"redirect\":\"https://portal.example/payment/fixture\"}");
        });
        using Network portal=new(fake);Subscription sub=new(){Url="https://provider.example/sub/"+id,WebUrl="https://portal.example/",Expires=1234567890};sub.Account=await portal.AccountAsync(sub);
        Check(sub.Account.B("nativeReady")&&posts[0].Bearer==magic,"Telegram subscription token authenticates the separate portal API");
        await portal.ActionAsync(sub,new(){["action"]="renew",["planId"]=1,["method"]="card",["requestId"]=Guid.NewGuid().ToString()});
        await portal.ActionAsync(sub,new(){["action"]="removeDevice",["deviceId"]="fixture-device",["requestId"]=Guid.NewGuid().ToString()});
        await portal.ActionAsync(sub,new(){["action"]="downgrade",["newLimit"]=1,["requestId"]=Guid.NewGuid().ToString()});
        Check(posts.Skip(1).Select(p=>p.Path).SequenceEqual(new[]{"/api/clickhide/v1/checkout","/api/clickhide/v1/devices/remove","/api/clickhide/v1/limit"}),"Payment, remove-device and limit changes use their correct API endpoints");
        Check(posts.Skip(1).All(p=>p.Idempotency&&JsonNode.Parse(p.Body)!["subscriptionId"]!.ToString()==id),"Mutating API requests carry subscription identity and idempotency key");
        sub.Account["bridge"]="https://foreign.example/api/clickhide/v1/";
        await RejectAsync(async()=>await portal.ActionAsync(sub,new(){["action"]="renew"}),"Portal credentials cannot be sent to another origin");
        byte[] content=Encoding.UTF8.GetBytes(new string('A',12000));string folder=Path.Combine(Root,"update-download");
        Release release=new(){Build=999801,Version="test",Url="https://click.cs2-stats.ru/updates/windows/test.zip",Size=content.Length,Sha256=Convert.ToHexString(SHA256.HashData(content))};
        FakeHttp FileResponse()=>new((_,_)=>new HttpResponseMessage(HttpStatusCode.OK){Content=new ByteArrayContent(content)});
        string downloaded=await Updates.Download(release,CancellationToken.None,FileResponse(),folder);
        Check(File.ReadAllBytes(downloaded).SequenceEqual(content),"Update download verifies its size and SHA-256");File.Delete(downloaded);
        release.Sha256=new string('0',64);await RejectAsync(async()=>await Updates.Download(release,CancellationToken.None,FileResponse(),folder),"Corrupted update is rejected");
        Check(Directory.GetFiles(folder).Length==0,"Failed update leaves no partial or installable archive");Directory.Delete(folder);
    }

}
