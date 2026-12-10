using System;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using ClickHide;
internal static partial class Tests
{
    static void CatalogUnit()
    {
        RecoveryVersions();
        AppState state=new();Subscription provider=new(){Id="provider",Title="Север",Url="https://hidden.example/sub/secret"};state.Subscriptions.Add(provider);
        Node a=Sample(),b=Sample(),c=Sample();a.Name="Zulu";b.Name="alpha";c.Name="Beta";a.SubscriptionId=b.SubscriptionId=provider.Id;state.Nodes.AddRange(new[]{a,b,c});
        long? Delay(Node n)=>n==a?120:n==b?25:null;
        Check(ServerCatalog.Select(state,"",Delay).SequenceEqual(new[]{a,b,c}),"Catalog default preserves provider order");
        Check(ServerCatalog.Select(state,"VLESS СЕВЕР",Delay).SequenceEqual(new[]{a,b}),"Catalog searches all case-insensitive protocol and provider terms");
        Check(ServerCatalog.Select(state,"secret",Delay).Count==0,"Catalog search excludes subscription credentials");
        state.CatalogSort="name";Check(ServerCatalog.Select(state,"",Delay).SequenceEqual(new[]{b,c,a}),"Catalog name order is deterministic");
        state.CatalogSort="latency";Check(ServerCatalog.Select(state,"",Delay).SequenceEqual(new[]{b,a,c}),"Catalog latency puts successful recent measurements before unknown");
        Check(ServerCatalog.Select(state,"",n=>n==a?-1:n==b?50:null).SequenceEqual(new[]{b,a,c}),"Failed latency never ranks faster than success and ties retain source order");
        state.HomeSubscription=provider.Id;
        Check(ServerCatalog.Select(state,"",Delay).Count==2&&ServerCatalog.Select(state,"Beta",Delay).Count==0,"Provider selection composes with search");
        Check(ServerPresentation.Load("Сервер 🟢 0%")==0&&ServerPresentation.Load("Сервер 🔴 101%")==null,"Catalog accepts valid load percentages only");
        Node display=Sample();display.Name="Берлин 🟡 39%";
        NodeRow displayRow=new(display);
        Check(displayRow.Name=="Берлин"&&displayRow.LoadLabel=="39%"&&display.Name.EndsWith("39%"),"Load is separate in the row and original server name is preserved");
        ProbeResults cache=new();DateTimeOffset now=DateTimeOffset.UtcNow;cache.Set("a",23,now);Check(cache.Get("a",now.AddMinutes(4))==23&&cache.Get("a",now.AddMinutes(5))==null,"Stale ping cannot sort or display as a recent success");Check(cache.Get("other settings",now)==null,"Probe cache never reuses another settings key");Check(cache.Prune(now.AddMinutes(5))&&cache.Count==0,"Expired probe records are removed");cache.Set("clock",12,now);Check(cache.Get("clock",now.AddSeconds(-1))==null,"Clock rollback cannot extend probe freshness");
        Check(!ConnectionOverview.Rules(new(){RuDirect=false}).Contains("домен"),"Disabled RU direct rules do not claim extra domains bypass VPN");
        string folder=Path.Combine(Root,"catalog-"+Guid.NewGuid().ToString("N"));Store store=new(folder);
        try
        {
            Subscription sub=store.AddSubscription("https://provider.example/sub/fixture");Node node=Sample();store.Apply(sub,new DownloadResult{Nodes=new(){node}});store.State.CatalogSort="latency";store.Save();string id=node.Id;
            Store reloaded=new(folder);Check(reloaded.State.Nodes.Single().Id==id&&reloaded.State.CatalogSort=="latency","Selected server and sort survive encrypted store reload");
            Node renamed=Sample();renamed.Name="New provider label 🟢 41%";store.Apply(sub,new DownloadResult{Nodes=new(){renamed}});
            Check(store.State.Nodes.Single().Id==id&&store.State.Selected==id,"Refresh preserves selection identity after rename");
            byte[] backup=PortableBackup.Export(store.State,"fixture-password");store.State.CatalogSort="name";PortableBackup.Apply(store,PortableBackup.Inspect(backup,"fixture-password"));Check(store.State.Nodes.Single().Id==id&&store.State.CatalogSort=="latency","Server backup restores servers and catalog order");
            var settingsOnly=PortableBackup.Inspect(PortableBackup.Export(store.State,"fixture-password",false,true),"fixture-password");Check(settingsOnly.State.Nodes.Count==0&&settingsOnly.State.CatalogSort=="default","Settings-only backup carries no servers or catalog sort");
            Node changed=Parser.Parse("anytls://synthetic@changed.example:443#Different")[0];store.Apply(store.State.Subscriptions.Single(),new DownloadResult{Nodes=new(){changed}});Check(store.State.Nodes.Single().Id!=id,"Changed endpoint receives a new identity");Node fallback=Sample();store.State.Nodes.Add(fallback);store.State.Selected=changed.Id;store.RemoveNode(changed.Id);Check(store.State.Nodes.Single()==fallback&&store.State.Selected==fallback.Id&&store.State.Subscriptions.Count==1,"Local single-server removal selects fallback and retains subscription");store.RemoveNode(fallback.Id);Check(store.State.Selected==""&&store.State.Subscriptions.Count==1,"Removing last local server clears selection and keeps provider key");store.Remove(store.State.Subscriptions.Single());Check(store.State.Subscriptions.Count==0,"Deleting a subscription removes its entry");
        }
        finally{Directory.Delete(folder,true);}
        Check(ConnectionOverview.Mode(new(){TunnelMode="proxy"})=="PROXY ONLY"&&ConnectionOverview.Rules(new(){TunnelMode="proxy",AppRouting=true}).Contains("нужен TUN"),"Proxy overview does not promise app rules without TUN");Check(ConnectionOverview.Rules(new(){AppRouting=true,DefaultAppRoute="direct",DirectApps=new(){@"C:\Apps\Demo.exe"}}).Contains("Остальные: напрямую"),"Connection overview reflects actual default route preference");
        Check(ServerGesture.Resolve(60,5)=="ping"&&ServerGesture.Resolve(-60,5)=="delete","Horizontal gesture distinguishes ping and local delete");Check(ServerGesture.Resolve(15,0)==""&&ServerGesture.Resolve(60,90)=="","Short and vertical gestures do not trigger row actions");
    }
    static void RecoveryVersions()
    {
        string folder=Path.Combine(Root,"recovery-"+Guid.NewGuid().ToString("N"));
        Store store=new(folder);
        try{
            Subscription sub=store.AddSubscription("https://provider.example/sub/recovery");
            Node Make(int port)=>Parser.Parse($"anytls://synthetic@node.example:{port}#Primary").Single();
            Node first=Make(443),second=Make(444),third=Make(445);
            store.Apply(sub,new DownloadResult{Nodes=new(){first}});
            var tried=new System.Collections.Generic.HashSet<string>{first.Fingerprint};
            store.Apply(sub,new DownloadResult{Nodes=new(){second}});
            Check(SubscriptionRecovery.Candidate(store.State,sub,first,tried)==second,"Recovery chooses a new fingerprint after the previous fails");
            tried.Add(second.Fingerprint);
            store.Apply(sub,new DownloadResult{Nodes=new(){Make(444)},Title="Changed title"});
            Check(SubscriptionRecovery.Candidate(store.State,sub,first,tried)==null,"Unchanged transport ignores changing provider metadata");
            store.Apply(sub,new DownloadResult{Nodes=new(){third}});
            Check(SubscriptionRecovery.Candidate(store.State,sub,first,tried)==third,"Two failed versions allow a later working config");
            store.RememberWorking(sub,first);
            Store reloaded=new(folder);
            Subscription saved=reloaded.State.Subscriptions.Single();
            tried.Clear();tried.Add(third.Fingerprint);
            Check(SubscriptionRecovery.Candidate(reloaded.State,saved,first,tried)?.Fingerprint==first.Fingerprint,"Failed replacement falls back to the encrypted last working config after restart");
            reloaded.Apply(saved,new DownloadResult{Nodes=new(){second}});
            Check(SubscriptionRecovery.Candidate(reloaded.State,saved,first,tried)==second,"A fresh version is preferred after falling back");
            saved.Expires=DateTimeOffset.UtcNow.ToUnixTimeSeconds()-1;
            Check(SubscriptionRecovery.Candidate(reloaded.State,saved,first,tried)==null,"Expired subscriptions cannot reuse recovery credentials");
            Check(new[]{30,60,120,300,3600}.Select(seconds=>TimeSpan.FromSeconds(seconds)).SequenceEqual(
                Enumerable.Range(0,5).Select(index=>SubscriptionRecovery.Pause(index,1))),"Recovery returns from short retries to the provider interval");
            reloaded.Remove(saved);
            Check(reloaded.State.LastWorking.Count==0,"Deleting a subscription removes its saved recovery key");
        }finally{Directory.Delete(folder,true);}
    }
    static void CatalogUi(MainWindow window,Store store,Action<string> capture)
    {
        typeof(MainWindow).GetMethod("Navigate",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{0});window.UpdateLayout();TextBox search=Visuals(window).OfType<TextBox>().Single(b=>Equals(b.Tag,"catalog-search"));ListBox list=Visuals(window).OfType<ListBox>().Single();string selected=store.State.Selected;
        search.Focus();search.Text="Нидерланды";search.CaretIndex=search.Text.Length;window.UpdateLayout();Check(list.Items.Count==3&&ReferenceEquals(search,Visuals(window).OfType<TextBox>().Single(b=>Equals(b.Tag,"catalog-search"))),"Typing filters only list and retains same search editor");Check(store.State.Selected==selected,"Filtering never changes selected server");capture("044-search");
        Node node=store.State.Nodes[0];
        search.Text="no such server";window.UpdateLayout();Check(list.Items.Count==0&&Visuals(window).OfType<TextBlock>().Any(t=>t.Text=="Ничего не найдено"),"Search has an actionable empty state");
        search.Text="";window.RecordPing(node,67);window.UpdateLayout();Check(store.State.Selected==selected,"Ping updates do not change selection");
        Check(Visuals(window).OfType<TextBlock>().Any(t=>t.Text=="TUN + PROXY"),"Home includes configured tunnel mode");capture("044-home");
        var rowAction=Visuals(list).OfType<Button>().First(b=>b.CommandParameter?.ToString()=="swipe");Check(MainWindow.IsCatalogAction(rowAction)&&!MainWindow.IsCatalogAction(search),"Double-click guard distinguishes row actions from connection targets");var label=new TextBlock();var run=new System.Windows.Documents.Run("Пинг");label.Inlines.Add(run);rowAction.Content=label;Check(MainWindow.IsCatalogAction(run),"Double-click text content traverses logical parent without a Visual exception");System.Windows.Data.BindingOperations.SetBinding(rowAction,Button.ContentProperty,new System.Windows.Data.Binding("ActionLabel"));
        NodeRow first=(NodeRow)list.Items[0];window.RecordPing(node,81);Check(ReferenceEquals(first,list.Items[0]),"Ping updates retain existing row identity");
        Check(!Visuals(list).OfType<Button>().Any(b=>b.Visibility==Visibility.Visible&&b.CommandParameter?.ToString()=="swipe"),"Server rows have no permanent ping button");
        typeof(MainWindow).GetMethod("CompleteServerGesture",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{store.State.Nodes[1].Id,70d,3d,true});window.UpdateLayout();Check(((NodeRow)list.Items[1]).RevealAction=="ping"&&store.State.Selected==selected,"Right swipe reveals ping without selecting or connecting target");capture("044-swipe-right");
        typeof(MainWindow).GetMethod("CompleteServerGesture",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{store.State.Nodes[1].Id,-70d,3d,true});window.UpdateLayout();Check(((NodeRow)list.Items[1]).RevealAction=="delete"&&((NodeRow)list.Items[0]).RevealAction==""&&store.State.Selected==selected,"Left swipe reveals one delete action without selecting target");capture("044-swipe-left");
        int nodeCount=store.State.Nodes.Count;string deleteId=store.State.Nodes[1].Id;typeof(MainWindow).GetMethod("RemoveLocalServer",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{deleteId});window.UpdateLayout();Check(store.State.Nodes.Count==nodeCount&&Visuals(window).OfType<TextBlock>().Any(t=>t.Text.Contains("может вернуться")),"Local delete confirmation warns subscription server may reappear");Visuals(window).OfType<Button>().Single(b=>b.Content?.ToString()=="Отмена").RaiseEvent(new RoutedEventArgs(Button.ClickEvent));Check(store.State.Nodes.Count==nodeCount&&store.State.Selected==selected,"Cancel local delete preserves list and selection");
        Node removable=Sample();removable.SubscriptionId=store.State.Subscriptions[0].Id;store.State.Nodes.Add(removable);typeof(MainWindow).GetMethod("RemoveLocalServer",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,new object[]{removable.Id});window.UpdateLayout();int providers=store.State.Subscriptions.Count;Visuals(window).OfType<Button>().Single(b=>b.Content?.ToString()=="Удалить").RaiseEvent(new RoutedEventArgs(Button.ClickEvent));window.UpdateLayout();Check(store.State.Nodes.All(n=>n.Id!=removable.Id)&&store.State.Subscriptions.Count==providers&&store.State.Selected==selected,"Confirmed local deletion removes one key and retains subscription and unrelated selection");list=Visuals(window).OfType<ListBox>().Single();search=Visuals(window).OfType<TextBox>().Single(b=>Equals(b.Tag,"catalog-search"));
        RoutedCatalogInput(window,store);
        Subscription second=new(){Id="catalog-second",Title="Second fixture provider",Url="https://second.example/sub/fixture"};Node secondNode=Sample();secondNode.SubscriptionId=second.Id;store.State.Subscriptions.Add(second);store.State.Nodes.Add(secondNode);typeof(MainWindow).GetMethod("UpdateCatalog",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);list.SelectedItem=list.Items.OfType<NodeRow>().Single(r=>r.Model==secondNode);window.UpdateLayout();Check(Visuals(window).OfType<TextBlock>().Any(t=>t.Text=="Second fixture provider"),"Choosing another provider updates its traffic and refresh summary without rebuilding search");Check(ReferenceEquals(search,Visuals(window).OfType<TextBox>().Single(b=>Equals(b.Tag,"catalog-search"))),"Provider summary change keeps catalog editor");store.State.Nodes.Remove(secondNode);store.State.Subscriptions.Remove(second);store.State.Selected=selected;typeof(MainWindow).GetMethod("UpdateCatalog",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);
        int before=store.State.Nodes.Count;for(int i=0;i<150;i++){Node extra=Sample();extra.Name="Fixture "+i;store.State.Nodes.Add(extra);}typeof(MainWindow).GetMethod("UpdateCatalog",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);window.UpdateLayout();var scroll=Visuals(list).OfType<ScrollViewer>().Single();scroll.ScrollToVerticalOffset(30);window.UpdateLayout();double offset=scroll.VerticalOffset;window.RecordPing(node,82);window.UpdateLayout();Check(Math.Abs(scroll.VerticalOffset-offset)<0.1&&offset>0,"Large list keeps scroll position while measurements finish");store.State.Nodes.RemoveRange(before,150);typeof(MainWindow).GetMethod("UpdateCatalog",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);
        Node grouped=store.State.Nodes.Single(n=>n.Name.StartsWith("[LTE]"));
        string originalName=grouped.Name;
        grouped.Name=originalName+" 🟡 39%";
        typeof(MainWindow).GetMethod("RenderPage",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);
        window.UpdateLayout();
        list=Visuals(window).OfType<ListBox>().Single();
        var buttons=Visuals(window).OfType<Button>().ToArray();
        Check(list.Items.Count==store.State.Nodes.Count&&((NodeRow)list.Items.Cast<NodeRow>().Single(r=>r.Model==grouped)).LoadLabel=="39%"&&store.State.Selected==selected,"LTE keys remain in the full catalog with independent load");
        Check(!buttons.Any(b=>b.CommandParameter?.ToString()=="favorite"||b.Content?.ToString()?.Contains("Избранное")==true||b.Content is TextBlock label&&label.Text.StartsWith("Группа:")),"Group and favorite controls are absent from the catalog");
        grouped.Name=originalName;
        double width=window.Width,height=window.Height;string theme=store.State.Preferences.Theme;var controller=(VpnController)typeof(MainWindow).GetField("vpn",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;
        foreach(string color in new[]{"dark","light"})
        {
            store.State.Preferences.Theme=color;typeof(MainWindow).GetMethod("RenderFrame",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);typeof(VpnController).GetProperty("Running")!.SetValue(controller,true);typeof(VpnController).GetProperty("Since")!.SetValue(controller,DateTimeOffset.UtcNow.AddSeconds(-18));typeof(VpnController).GetProperty("ActiveId")!.SetValue(controller,store.State.Selected);typeof(VpnController).GetProperty("ProxyPort")!.SetValue(controller,2080);typeof(MainWindow).GetMethod("UpdateHero",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);window.Width=820;window.Height=540;window.UpdateLayout();
            Border card=(Border)typeof(MainWindow).GetField("connectionCard",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(window)!;ScrollViewer connection=(ScrollViewer)card.Child;connection.ScrollToEnd();window.UpdateLayout();Button button=Visuals(connection).OfType<Button>().Single(b=>b.Content?.ToString()=="Данные локального прокси");Point at=button.TranslatePoint(new Point(0,0),connection);Check(at.Y>=0&&at.Y+button.ActualHeight<=connection.ActualHeight+1,"Minimum window keeps connection footer reachable in "+color);
            var visual=(FrameworkElement)window.Content;int w=(int)Math.Ceiling(visual.ActualWidth),h=(int)Math.Ceiling(visual.ActualHeight);var png=new System.Windows.Media.Imaging.RenderTargetBitmap(w,h,96,96,System.Windows.Media.PixelFormats.Pbgra32);png.Render(visual);var encoder=new System.Windows.Media.Imaging.PngBitmapEncoder();encoder.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(png));using var file=File.Create(Path.Combine(Root,"044-minimum-"+color+".png"));encoder.Save(file);
        }
        typeof(VpnController).GetProperty("Running")!.SetValue(controller,false);typeof(VpnController).GetProperty("ProxyPort")!.SetValue(controller,0);store.State.Preferences.Theme=theme;window.Width=width;window.Height=height;typeof(MainWindow).GetMethod("RenderFrame",BindingFlags.Instance|BindingFlags.NonPublic)!.Invoke(window,null);window.UpdateLayout();
    }
}
