using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.Json.Nodes;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Threading;

namespace ClickHide;
internal sealed class NodeRow:INotifyPropertyChanged
{
    private string revealAction="";public string RevealAction{get=>revealAction;set{revealAction=value;PropertyChanged?.Invoke(this,new(nameof(ActionLabel)));PropertyChanged?.Invoke(this,new(nameof(ActionVisibility)));}}public string ActionLabel=>revealAction=="delete"?"Удалить":"Пинг";public Visibility ActionVisibility=>revealAction.Length==0?Visibility.Collapsed:Visibility.Visible;
    public Node Model{get;}public string Name=>U.WithoutFlag(ServerPresentation.Title(Model.Name));
    public string LoadLabel=>ServerPresentation.Load(Model.Name) is int load?load+"%":"";
    public Visibility LoadVisibility=>LoadLabel.Length>0?Visibility.Visible:Visibility.Collapsed;public ImageSource? Flag=>U.Flag(Model.Name);private readonly string owner;public string Description=>Model.Description+(owner.Length>0?" · "+owner:"");private string latency="";public Visibility LatencyVisibility=>latency.Length==0?Visibility.Collapsed:Visibility.Visible;public string Latency{get=>latency;set{if(latency==value)return;latency=value;PropertyChanged?.Invoke(this,new(nameof(Latency)));PropertyChanged?.Invoke(this,new(nameof(LatencyVisibility)));}}
    public NodeRow(Node model,string owner=""){Model=model;this.owner=owner;}public event PropertyChangedEventHandler? PropertyChanged;
}
internal sealed partial class MainWindow:Window
{
    private readonly Store store;private readonly bool preview;private readonly Network network=new();private readonly VpnController vpn=new();private readonly CancellationTokenSource lifetime=new();
    private Palette p;private Grid pageHost=new();private TextBlock hint=null!,connectionState=null!,timerText=null!,activeName=null!,memoryLabel=null!;private Border connectionCard=null!;private Image activeFlag=null!;private Button connectButton=null!,proxyButton=null!;private ListBox? servers;private int page;private bool rendering,quitting,closed;private string activeTitle="";
    private readonly ProbeResults pingResults=new();
    private readonly HashSet<string> pendingProbeKeys=new();private int probeGeneration;
    private long? Latency(Node node)=>pingResults.Get(ProbeKey(node),DateTimeOffset.UtcNow);
    private string ProbeKey(Node n)=>PingResult.Key(n,store.State.Preferences);
    internal void RecordPing(Node node,long delay){pingResults.Set(ProbeKey(node),delay,DateTimeOffset.UtcNow);UpdateCatalog();}
    private readonly ObservableCollection<NodeRow> rows=new();private readonly Dictionary<string,Task> refreshes=new();private readonly List<string> journal=new();private readonly object journalGate=new();private readonly DispatcherTimer ticker=new(){Interval=TimeSpan.FromSeconds(1)};private int ticks;private CancellationTokenSource? pings;private readonly SemaphoreSlim pingSlots=new(2);
    private System.Windows.Forms.NotifyIcon? tray;private Timer? refreshTimer;
    public MainWindow(Store store,bool preview=false){this.store=store;this.preview=preview;p=new(store.State.Preferences);Title=Product.DisplayName;Width=Math.Min(1000,SystemParameters.WorkArea.Width-24);Height=Math.Min(670,SystemParameters.WorkArea.Height-24);MinWidth=Math.Min(820,Width);MinHeight=Math.Min(540,Height);SizeToContent=SizeToContent.Manual;ResizeMode=ResizeMode.CanResizeWithGrip;UseLayoutRounding=true;SnapsToDevicePixels=true;WindowStartupLocation=WindowStartupLocation.CenterScreen;FontFamily=new("Segoe UI");Icon=U.Logo(32).Source;if(!preview){Motion.Live=true;Motion.Install();}RenderFrame();if(!preview)SetupPowerPolicy();vpn.Log+=Log;vpn.Changed+=()=>Dispatcher.BeginInvoke(()=>{if(!closed){UpdateHero();UpdateTicker();ApplyPowerPolicy();}});ticker.Tick+=async(_,_)=>{UpdateHero();if(++ticks%10==0){if(store.State.Preferences.MemoryMonitor)await vpn.Stats();if(pingResults.Prune(DateTimeOffset.UtcNow))UpdateCatalog();}};IsVisibleChanged+=(_,_)=>{UpdateTicker();if(IsLoaded&&IsVisible&&!preview)Perform(()=>CheckUpdates(false));};StateChanged+=(_,_)=>UpdateTicker();Closing+=ClosingWindow;Loaded+=async(_,_)=>{if(!preview){PlanRefresh();if(store.State.Preferences.RefreshOnLaunch)Perform(RefreshDue);if(store.State.Preferences.PingOnLaunch)Ping(store.State.Nodes);CheckReminders();await CheckUpdates(false);}};PreviewKeyDown+=DetailKeys;if(!preview)SetupTray();}
    public AppState ViewState=>store.State;
    private void RenderFrame(){details.Clear();pageDirty=false;p=new(store.State.Preferences);Resources.MergedDictionaries.Clear();Resources.Clear();p.Install(this);Background=p.Bg;Foreground=p.Text;Grid frame=new(){Background=p.Bg};frame.ColumnDefinitions.Add(new(){Width=new GridLength(148)});frame.ColumnDefinitions.Add(new(){Width=new GridLength(1,GridUnitType.Star)});StackPanel side=new(){Margin=new Thickness(12,18,12,14)};StackPanel brand=new(){Orientation=Orientation.Horizontal};brand.Children.Add(U.Logo(24));brand.Children.Add(U.Text(Product.DisplayName,18,p.Text,true));side.Children.Add(brand);U.Gap(side,8);side.Children.Add(U.Text("Windows · Бета "+Product.Version,10.5,p.Muted));U.Gap(side,24);(string Icon,string Label)[] labels={("home","Главная"),("settings","Настройки")};for(int i=0;i<labels.Length;i++){int target=i;Button button=U.Button(labels[i].Label,()=>Navigate(target),p);button.HorizontalContentAlignment=HorizontalAlignment.Left;button.Background=page==i?p.Selected:p.Card;button.BorderBrush=page==i?p.Accent:p.Border;button.Foreground=page==i?p.Accent:p.Text;button.Content=U.IconLabel(labels[i].Icon,labels[i].Label,page==i?p.Accent:p.Text,16,13,page==i);button.Padding=new(12,9,12,9);System.Windows.Automation.AutomationProperties.SetName(button,labels[i].Label);side.Children.Add(button);}U.Gap(side,20);hint=U.Text("Связь под вашим контролем",11,p.Muted);hint.MaxHeight=180;side.Children.Add(hint);U.Gap(side,24);Button report=U.Button("Сообщить о баге",BugReport,p);report.Content=U.IconLabel("bug","Сообщить о баге",p.Text,14,11);System.Windows.Automation.AutomationProperties.SetName(report,"Сообщить о баге");report.Padding=new(8,8,8,8);side.Children.Add(report);Border divider=new(){Background=p.Border,Width=1,HorizontalAlignment=HorizontalAlignment.Right};frame.Children.Add(divider);frame.Children.Add(side);pageHost=new(){Margin=new Thickness(16,16,16,14)};Grid.SetColumn(pageHost,1);frame.Children.Add(pageHost);Content=frame;RenderPage();}
    private void Navigate(int value){if(page==value&&details.Count==0)return;page=value;RenderFrame();Motion.Arrive(pageHost,0,10);}
    private void RenderPage(){if(details.Count>0){pageDirty=true;return;}rendering=true;pageHost.Children.Clear();servers=null;if(page==0)Home();else Settings();rendering=false;UpdateTicker();}
    private Node? Selected()=>store.State.Nodes.FirstOrDefault(n=>n.Id==store.State.Selected);
    private (bool Busy,bool Running,bool ProxyOnly)? heroState;
    private void UpdateHero(){if(page!=0||connectionState==null)return;
        var state=(vpn.Busy,vpn.Running,vpn.ProxyOnly);
        bool changed=heroState.HasValue&&heroState.Value!=state;
        bool firstUpdate=!heroState.HasValue;
        heroState=state;
        Brush target=vpn.Running?p.Selected:p.Card;
        if(firstUpdate||changed)
        {
            connectionCard.Background=changed?Motion.Blend(connectionCard.Background,target):target;
            if(vpn.Busy)Motion.Breathe(connectionState,true);
            else if(changed){Motion.Breathe(connectionState,false);Motion.Changed(connectionState);}
        }
        connectionState.Text=vpn.Busy?(vpn.Running?"Меняем сервер…":"Подключаем…"):vpn.Running?(vpn.ProxyOnly?"Прокси включён":"VPN включён"):"Отключено";connectionState.Foreground=vpn.Running?p.Accent:p.Text;TimeSpan elapsed=vpn.Running?DateTimeOffset.UtcNow-vpn.Since:TimeSpan.Zero;timerText.Text=$"{(int)elapsed.TotalHours:00}:{elapsed.Minutes:00}:{elapsed.Seconds:00}";string name=vpn.Busy?activeTitle:vpn.Running?(store.State.Nodes.FirstOrDefault(n=>n.Id==vpn.ActiveId)?.Name??vpn.ActiveName):Selected()?.Name??"Добавьте подписку или выберите сервер";if(serverCaption!=null)serverCaption.Text=vpn.Busy?"ПОДКЛЮЧАЕМ СЕРВЕР":vpn.Running?"АКТИВНЫЙ СЕРВЕР":"ВЫБРАННЫЙ СЕРВЕР";activeName.Text=U.WithoutFlag(name);activeFlag.Source=U.Flag(name);activeFlag.Visibility=activeFlag.Source==null?Visibility.Collapsed:Visibility.Visible;timerText.Foreground=vpn.Running?p.Accent:p.Muted;connectionCard.BorderBrush=vpn.Running?p.Accent:p.Border;if(policyCaption!=null)policyCaption.Text=vpn.Running?"СЛЕДУЮЩЕЕ ПОДКЛЮЧЕНИЕ":"ПРИ ПОДКЛЮЧЕНИИ";activeName.Foreground=vpn.Running?p.Text:p.Muted;connectButton.Content=vpn.Busy?"Подождите…":vpn.Running?(vpn.ProxyOnly?"Выключить прокси":"Выключить VPN"):(store.State.Preferences.TunnelMode=="proxy"?"Включить прокси":"Включить VPN");if(recoveryPending&&!vpn.Running&&!vpn.Busy)connectButton.Content="Отменить переподключение";connectButton.IsEnabled=!vpn.Busy;proxyButton.Visibility=vpn.Running&&vpn.ProxyPort>0?Visibility.Visible:Visibility.Collapsed;memoryLabel.Text=store.State.Preferences.MemoryMonitor?"ОЗУ ≈ "+Product.Bytes(Process.GetCurrentProcess().WorkingSet64+vpn.NativeMemory+Probe.Memory)+" · приложение и ядра":"";if(tray!=null){string tip=vpn.Running?(vpn.ProxyOnly?"Click · Прокси включён":"Click · VPN включён"):"Click · Отключено";if(tray.Text!=tip)tray.Text=tip;}}
    private void UpdateTicker(){bool needed=!preview&&IsVisible&&WindowState!=WindowState.Minimized&&page==0&&details.Count==0&&(vpn.Running||store.State.Preferences.MemoryMonitor||pingResults.Count>0);if(needed&&!ticker.IsEnabled)ticker.Start();else if(!needed)ticker.Stop();}
    private LatestServerSelection? connectionQueue;
    private async Task ConnectSelected()
    {
        if(preview)return;Node chosen=Selected()??throw new Exception("Сначала добавьте подписку и выберите сервер");CancelPings();CancelRecovery();
        connectionQueue??=new LatestServerSelection(async node=>
        {
            if(closed)throw new OperationCanceledException();
            if(vpn.Running&&vpn.ActiveId==node.Id)return;
            activeTitle=node.Name;await vpn.Connect(node,store.State.Preferences);Hint(vpn.ProxyOnly?"Локальный прокси включён":"VPN включён");
            PlanRefresh();
            if(store.State.Preferences.RefreshOnLaunch)Perform(RefreshDue);
        },error=>Log("Ошибка промежуточного подключения: "+error.Message));
        Subscription? sub=store.State.Subscriptions.FirstOrDefault(item=>item.Id==chosen.SubscriptionId);
        if(sub==null){await connectionQueue.Request(chosen);return;}
        var request=CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token);
        recovery=request;
        Task connect=connectionQueue.Request(chosen);
        Task<bool>? initialRefresh=CanCheck(sub)&&store.State.Preferences.RefreshOnLaunch
            &&DateTimeOffset.UtcNow-sub.Attempt>=TimeSpan.FromMinutes(1)?RefreshForRecovery(sub):null;
        try{await connect;while(vpn.Busy)await Task.Delay(50,request.Token);}
        catch(Exception error){if(!request.IsCancellationRequested){Hint(NativeSession.Redact(error.Message),true);Log("Ошибка: "+error.Message);}}
        if(request.IsCancellationRequested){
            if(initialRefresh!=null)try{await initialRefresh;}catch(SubscriptionDenied){}
            request.Dispose();
            return;
        }
        _=WatchSubscription(chosen,sub,initialRefresh,vpn.Running&&vpn.ActiveId==chosen.Id,request);
    }
    private async Task Disconnect(){CancelRecovery();connectionQueue?.Clear();await vpn.Stop();}
    private void Perform(Func<Task> action)=>_=PerformAsync(action);
    private async Task PerformAsync(Func<Task> action){try{await action();}catch(OperationCanceledException){}catch(Exception error){Hint(NativeSession.Redact(error.Message),true);Log("Ошибка: "+error.Message);}}
    private void Hint(string message,bool error=false){if(closed)return;hint.Text=message;if(error&&details.LastOrDefault()?.Key is Sheet detail)detail.Error(message);hint.Foreground=error?U.Brush("#ECA68E"):p.Muted;}
    private void Log(string message){if(store.State.Preferences.LogLevel=="none")return;if(store.State.Preferences.LogLevel=="errors"&&!message.Contains("Ошибка")&&!message.Contains("Предупреждение"))return;lock(journalGate){journal.Add(DateTime.Now.ToString("HH:mm:ss")+"  "+NativeSession.Redact(message));if(journal.Count>500)journal.RemoveRange(0,journal.Count-500);}}
    public Task AcceptInput(string input, bool external = false) => PerformAsync(() =>
    {
        Show();
        WindowState = WindowState.Normal;
        Activate();
        if (input.StartsWith(PortableBackup.Prefix, StringComparison.Ordinal))
        {
            BackupPage(input);
            return Task.CompletedTask;
        }
        string value = Parser.Unwrap(input);
        if (external && value.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            string key = Parser.SubscriptionKey(value);
            if (store.State.Subscriptions.Any(s => Parser.SubscriptionKey(s.Url) == key))
            {
                page = 0;
                RenderFrame();
                Hint("Эта подписка уже добавлена");
                return Task.CompletedTask;
            }
        }
        ImportDialog(value);
        return Task.CompletedTask;
    });
    private void ImportDialog(string value=""){Sheet sheet=new(this,p,"Добавить подключение","Ссылка подписки или отдельного сервера");TextBox field=U.Field(value,true);sheet.Body.Children.Add(field);
        TextBlock host = U.Text("", 12, p.Text);
        sheet.Body.Children.Add(host);
        void UpdateHost()
        {
            host.Text = "";
            try
            {
                string address = Parser.Unwrap(field.Text);
                if (address.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                    host.Text = "Домен подписки: " + Parser.Https(address).IdnHost;
            }
            catch
            {
                // Validation is reported when the user submits the form.
            }
        }
        field.TextChanged += (_, _) => UpdateHost();
        UpdateHost();
        sheet.Body.Children.Add(U.Button("Вставить из буфера",()=>{try{field.Text=Clipboard.GetText();}catch{sheet.Paragraph("Не удалось прочитать буфер обмена");}},p));sheet.Body.Children.Add(U.Button("Импорт из файла",()=>{var dialog=new Microsoft.Win32.OpenFileDialog{Filter="Подписка или конфигурация|*.txt;*.json;*.conf;*.sub|Все файлы|*.*"};if(dialog.ShowDialog(this)==true){FileInfo file=new(dialog.FileName);if(file.Length>2*1024*1024){sheet.Paragraph("Файл больше 2 МБ");return;}field.Text=File.ReadAllText(file.FullName);}},p));sheet.Body.Children.Add(U.Button("Выбрать QR из изображения",()=>{sheet.Close();QrImport();},p));Button? add=null;add=sheet.Primary("Добавить",()=>Perform(async()=>{add!.IsEnabled=false;try{await Add(field.Text);sheet.Close();}finally{add.IsEnabled=true;}}));sheet.ShowDialog();}
    private async Task Add(string raw){if(preview)return;if(raw.StartsWith(PortableBackup.Prefix,StringComparison.Ordinal)){BackupPage(raw);return;}string value=Parser.Unwrap(raw);if(value.StartsWith("https://",StringComparison.OrdinalIgnoreCase)){Subscription sub=store.AddSubscription(value);page=0;RenderFrame();await Refresh(sub);}else{int count=store.AddCustom(Parser.Parse(value));page=0;RenderFrame();Hint("Добавлено серверов: "+count);}PlanRefresh();}
    private Task Refresh(Subscription sub, bool automatic = false)
    {
        if(preview)return Task.CompletedTask;
        if(refreshes.TryGetValue(sub.Id,out Task? task))return task;
        return refreshes[sub.Id]=RefreshCore(sub,automatic);
    }
    private async Task RefreshCore(Subscription sub, bool automatic)
    {
        await Task.Yield();
        try
        {
            sub.Attempt=DateTimeOffset.UtcNow;
            store.Save();
            if(!automatic)Hint("Обновляем подписку…");
            DownloadResult result=await network.SubscriptionAsync(sub.Url,lifetime.Token,automatic);
            if(!store.State.Subscriptions.Contains(sub))return;
            store.Apply(sub,result);
            if(!automatic)Hint("Список серверов обновлён");
            if(store.State.Preferences.NotifyProviderUpdates)NotifyProvider("Провайдер обновлён","Список серверов обновлён");
            if(store.State.Preferences.PingOnUpdate&&!vpn.Busy)Ping(store.State.Nodes.Where(n=>n.SubscriptionId==sub.Id),true);
            CheckReminders();
        }
        catch(Exception error)
        {
            if(store.State.Subscriptions.Contains(sub))
            {
                if(error is SubscriptionDenied)store.State.LastWorking.Remove(sub.Id);
                sub.Error=error is OperationCanceledException?"Сервер подписки не ответил.":NativeSession.Redact(error.Message);
                store.Save();
            }
            throw;
        }
        finally
        {
            refreshes.Remove(sub.Id);
            if(!closed){RenderPage();PlanRefresh();}
        }
    }
    private void PlanRefresh(){CheckReminders();refreshTimer?.Dispose();refreshTimer=null;if(preview||!store.State.Preferences.AutoRefresh)return;var due=store.State.Subscriptions.Where(s=>s.RefreshHours>0&&CanRefreshAutomatically(s)).Select(s=>(s.Attempt==DateTimeOffset.MinValue?DateTimeOffset.UtcNow:s.Attempt).AddHours(s.RefreshHours)).DefaultIfEmpty(DateTimeOffset.MaxValue).Min();if(due==DateTimeOffset.MaxValue)return;TimeSpan delay=due-DateTimeOffset.UtcNow;if(delay<TimeSpan.FromMinutes(1))delay=TimeSpan.FromMinutes(1);refreshTimer=new(_=>Dispatcher.BeginInvoke(()=>Perform(RefreshDue)),null,delay,Timeout.InfiniteTimeSpan);}
    private bool CanRefreshAutomatically(Subscription sub)=>
        vpn.Running||!store.State.Nodes.Any(node=>node.SubscriptionId==sub.Id);
    private async Task RefreshDue()
    {
        if(!store.State.Preferences.AutoRefresh)return;
        foreach(Subscription sub in store.State.Subscriptions.ToArray())
        {
            if(vpn.Busy||lifetime.IsCancellationRequested)break;
            if(!store.State.Subscriptions.Contains(sub)||sub.RefreshHours<=0||!CanRefreshAutomatically(sub)
                ||DateTimeOffset.UtcNow-sub.Attempt<TimeSpan.FromHours(sub.RefreshHours))continue;
            try{await Refresh(sub,automatic:true);}
            catch(OperationCanceledException)when(lifetime.IsCancellationRequested){break;}
            catch(Exception error){Log("Ошибка обновления подписки: "+(error is OperationCanceledException?"сервер не ответил":error.Message));}
        }
        if(!closed&&!lifetime.IsCancellationRequested)PlanRefresh();
    }
    private void Ping(System.Collections.Generic.IEnumerable<Node> nodes,bool append=false)
    {
        if(preview)return;if(!append||pings==null||pings.IsCancellationRequested){CancelPings();pings=CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token);}var token=pings.Token;Preferences settings=System.Text.Json.JsonSerializer.Deserialize<Preferences>(System.Text.Json.JsonSerializer.Serialize(store.State.Preferences))!;
        int generation=probeGeneration;
        foreach(Node node in nodes.ToArray())
        {
            string key=PingResult.Key(node,settings);if(!pendingProbeKeys.Add(key))continue;
            Perform(async()=>{bool entered=false;try{await pingSlots.WaitAsync(token);entered=true;if(token.IsCancellationRequested)return;NodeRow? row=rows.FirstOrDefault(r=>r.Model.Id==node.Id);if(row!=null)row.Latency="…";long delay=await Probe.Measure(node,settings,token,Log);if(!token.IsCancellationRequested&&!closed)pingResults.Set(key,delay,DateTimeOffset.UtcNow);}finally{if(entered)pingSlots.Release();if(generation==probeGeneration){pendingProbeKeys.Remove(key);if(!closed)UpdateCatalog();}}});
        }
    }
    private void CancelPings(){probeGeneration++;pendingProbeKeys.Clear();pings?.Cancel();pings?.Dispose();pings=null;if(page==0)UpdateCatalog();}
    private void SubscriptionOptions(Subscription sub){Sheet sheet=new(this,p,"Подписка");sheet.Body.Children.Add(U.Button("Обновить",()=>{sheet.Close();Perform(()=>Refresh(sub));},p));sheet.Body.Children.Add(U.Button("Переименовать",()=>{sheet.Close();RenameSubscription(sub);},p));sheet.Body.Children.Add(U.Button("Скопировать ссылку подписки",()=>{sheet.Close();CopySubscriptionLink(sub.Id);},p));sheet.Body.Children.Add(U.Button("Поделиться ссылкой и QR",()=>{sheet.Close();Share(sub);},p));sheet.Body.Children.Add(U.Button("Удалить подписку",()=>{if(vpn.Running||vpn.Busy){sheet.Error("Сначала отключите VPN");return;}Confirm("Удалить подписку","Удалить подписку и все её серверы?","Удалить",()=>{store.Remove(sub);sheet.Close();RenderPage();PlanRefresh();return Task.CompletedTask;});},p));sheet.ShowDialog();}
    private void SetupTray(){tray=new(){Icon=new System.Drawing.Icon(Path.Combine(Product.Base,"Assets","clickhide.ico")),Text=Product.DisplayName,Visible=true};var menu=new System.Windows.Forms.ContextMenuStrip();menu.Items.Add("Открыть Click",null,(_,_)=>Dispatcher.BeginInvoke(()=>{Show();WindowState=WindowState.Normal;Activate();}));menu.Items.Add("Выключить VPN",null,(_,_)=>Dispatcher.BeginInvoke(()=>Perform(Disconnect)));menu.Items.Add("Выход",null,(_,_)=>Dispatcher.BeginInvoke(()=>Perform(Exit)));tray.ContextMenuStrip=menu;tray.DoubleClick+=(_,_)=>Dispatcher.BeginInvoke(()=>{Show();WindowState=WindowState.Normal;Activate();});}
    private async void ClosingWindow(object? sender,CancelEventArgs args){if(closed)return;args.Cancel=true;if(!quitting&&store.State.Preferences.CloseToTray&&!preview){Hide();return;}await Exit();}
    private async Task Exit(){if(closed||quitting)return;quitting=true;CancelRecovery();connectionQueue?.Clear();lifetime.Cancel();CancelPings();ticker.Stop();refreshTimer?.Dispose();reminderTimer?.Dispose();DisposePowerPolicy();await vpn.DisposeAsync();network.Dispose();tray?.Dispose();closed=true;Close();}
    private void BugReport(){if(preview)return;Process.Start(new ProcessStartInfo("mailto:clickhidevpn@gmail.com?subject="+Uri.EscapeDataString("ClickHide Windows "+Product.Version)+"&body="+Uri.EscapeDataString("Описание проблемы:\r\n\r\nWindows: "+Environment.OSVersion.VersionString)){UseShellExecute=true});}
    private void RenameSubscription(Subscription sub)
    {
        Sheet sheet=new(this,p,"Название подписки");
        TextBox name=U.Field(SubscriptionLabels.Title(sub));
        name.MaxLength=120;
        sheet.Body.Children.Add(name);
        sheet.Paragraph("Своё название сохранится при обновлении серверов. Контакт и короткий ID остаются прежними.");
        sheet.Primary("Сохранить название",()=>{
            string title=SubscriptionLabels.Clean(name.Text,120);
            if(title.Length==0||title.Contains("://")){sheet.Error("Введите название без ссылки");return;}
            sub.Title=title;
            sub.ProviderTitle=false;
            store.Save();sheet.Close();RenderPage();
        });
        sheet.Body.Children.Add(U.Button("Использовать название провайдера",()=>{
            sub.ProviderTitle=true;store.Save();sheet.Close();RenderPage();
        },p));
        sheet.ShowDialog();
    }
    private void Open(string url){if(preview)return;string address=Parser.Web(url);if(address.Length==0)throw new Exception("Ссылка пока недоступна");Process.Start(new ProcessStartInfo(address){UseShellExecute=true});}
}
