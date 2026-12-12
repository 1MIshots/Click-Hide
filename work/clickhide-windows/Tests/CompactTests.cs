using System.Diagnostics;
using System.IO;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using ClickHide;
internal static partial class Tests
{
    static IEnumerable<DependencyObject> Visuals(DependencyObject root){yield return root;for(int i=0;i<VisualTreeHelper.GetChildrenCount(root);i++)foreach(var child in Visuals(VisualTreeHelper.GetChild(root,i)))yield return child;}
    static void CompactLayout(MainWindow window,string announcement)
    {
        Check(window.Width==Math.Min(1000,SystemParameters.WorkArea.Width-24)&&window.Height==Math.Min(670,SystemParameters.WorkArea.Height-24)&&window.ResizeMode==ResizeMode.CanResizeWithGrip,"Window opens at a fixed desktop size and can be enlarged explicitly");
        TextBlock message=Visuals(window).OfType<TextBlock>().Single(t=>Equals(t.Tag,"subscription-announcement"));
        Check(message.Text==announcement&&!Visuals(message).OfType<ScrollViewer>().Any(),"Provider announcement is preserved verbatim without a nested scroll view");
        for(DependencyObject? parent=VisualTreeHelper.GetParent(message);parent!=null;parent=VisualTreeHelper.GetParent(parent))Check(parent is not ScrollViewer,"Announcement ancestor does not clip it with an independent scroller");
        message.Measure(new Size(message.ActualWidth,double.PositiveInfinity));Check(message.ActualHeight+0.1>=message.DesiredSize.Height,"Full multi-line announcement height is visible");
        ListBox list=Visuals(window).OfType<ListBox>().Single();list.UpdateLayout();
        Check(list.Items.Count==7&&list.ActualHeight>=140&&Visuals(list).OfType<ScrollViewer>().Single().ViewportHeight>=2,"Catalog retains useful scrollable server viewport with full announcement and search controls");
        foreach(ListBoxItem row in Visuals(list).OfType<ListBoxItem>())
        {
            Border border=Visuals(row).OfType<Border>().First();Check(row.ActualHeight<=51&&border.BorderThickness.Bottom>=1,"Compact server row retains a visible boundary");
        }
        Button connect=Visuals(window).OfType<Button>().Single(b=>b.Content?.ToString()=="Включить VPN");Check(connect.ActualWidth<240&&connect.ActualHeight<=42,"VPN action is a compact button in the connection column");
        window.Width=1240;window.Height=800;window.UpdateLayout();Check(message.Text==announcement,"Manual enlargement preserves provider text");window.Width=Math.Min(1000,SystemParameters.WorkArea.Width-24);window.Height=Math.Min(670,SystemParameters.WorkArea.Height-24);window.UpdateLayout();
    }
    static async Task SelectionQueueTests()
    {
        List<string> calls=new();TaskCompletionSource gate=new(TaskCreationOptions.RunContinuationsAsynchronously);Node a=new(){Id="a"},b=new(){Id="b"},c=new(){Id="c"};
        LatestServerSelection queue=new(async node=>{calls.Add(node.Id);if(node.Id=="a")await gate.Task;},_=>{});
        Task first=queue.Request(a);await queue.Request(b);await queue.Request(c);gate.SetResult();await first;
        Check(calls.SequenceEqual(new[]{"a","c"}),"Rapid server clicks connect the latest target and skip superseded requests");
        calls.Clear();TaskCompletionSource stopGate=new(TaskCreationOptions.RunContinuationsAsynchronously);
        queue=new(async node=>{calls.Add(node.Id);await stopGate.Task;},_=>{});first=queue.Request(a);await queue.Request(c);queue.Clear();stopGate.SetResult();await first;
        Check(calls.SequenceEqual(new[]{"a"}),"Disconnect clears a pending server switch");
    }
    static async Task<int> SwitchBenchmark()
    {
        FreeConsoleForGuiTest();List<string> lines=new(){"mode,cycle,assets_ms,prepare_ms,ready_ms,stop_ms"};
        var scan=Stopwatch.StartNew();
        var apps=InstalledApps.Discover();
        int packaged=apps.Count(app=>app.Path.Contains(@"\WindowsApps\",StringComparison.OrdinalIgnoreCase));
        lines.Add($"apps,{apps.Count},{scan.ElapsedMilliseconds},packaged,{packaged}");
        try
        {
            Node node=Parser.Parse("vless://"+Id+"@127.0.0.1:45321?type=grpc&security=tls&sni=fixture.example#Switch-benchmark")[0];Preferences prefs=new(){ProxyPort=NativeSession.FreePort(),RuDirect=false,LogLevel="none"};
            foreach(bool reuse in new[]{false,true})
            {
                RuntimeFiles? assets=reuse?new RuntimeFiles(false,copyAssets:true):null;
                try
                {
                    for(int cycle=0;cycle<4;cycle++)
                    {
                        Stopwatch time=Stopwatch.StartNew();RuntimeFiles cache=assets??new RuntimeFiles(false,copyAssets:true);
                        string leasePath="";using(var lease=new RuntimeFiles(false,cache)){leasePath=lease.Root;if(lease.Vendor!=cache.Vendor||lease.Rules!=cache.Rules)throw new Exception("Lease copied native files instead of sharing them");}
                        if(Directory.Exists(leasePath))throw new Exception("Lease config folder was not removed");
                        long copied=time.ElapsedMilliseconds,prepared,ready;
                        await using(NativeSession session=new(_=>{},false,cache)){
                            await session.PrepareAsync(node,prefs,false,CancellationToken.None);
                            prepared=time.ElapsedMilliseconds;
                            await session.StartPreparedAsync(CancellationToken.None);
                            ready=time.ElapsedMilliseconds;
                        }
                        if(!reuse)cache.Dispose();lines.Add((reuse?"cached":"copy-every-switch")+","+cycle+","+copied+","+(prepared-copied)+","+(ready-prepared)+","+(time.ElapsedMilliseconds-ready));
                    }
                }
                finally{assets?.Dispose();}
            }
            File.WriteAllLines(Path.Combine(Root,"switch-benchmark.csv"),lines);return 0;
        }
        catch(Exception error){lines.Add(error.ToString());File.WriteAllLines(Path.Combine(Root,"switch-benchmark.csv"),lines);return 1;}
    }
}
