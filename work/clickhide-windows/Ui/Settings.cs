using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using Microsoft.Win32;

namespace ClickHide;
internal sealed partial class MainWindow
{
    private Release? release;private DateTimeOffset lastUpdateAttempt=DateTimeOffset.MinValue,lastUpdateSuccess=DateTimeOffset.MinValue;private bool updateFailed;private Task? updateCheck;
    private void Settings()
    {
        StackPanel body=new();body.Children.Add(U.Text("Настройки",22,p.Text,true));U.Gap(body,18);
        void Section(string title,params (string,Action)[] actions){body.Children.Add(U.Text(title.ToUpperInvariant(),11,p.Muted,true));U.Gap(body,7);StackPanel group=new();foreach(var a in actions){Button b=U.Button(a.Item1+"  ›",a.Item2,p);b.HorizontalContentAlignment=HorizontalAlignment.Left;b.Margin=new(0,3,0,3);group.Children.Add(b);}body.Children.Add(U.Card(p,group,10));U.Gap(body,6);}
        Section("Соединение",("DNS, IPv6 и маршрутизация",()=>SettingsPage("connection")),("Режим туннеля и локальный прокси",()=>SettingsPage("tunnel")),("Проверка серверов · пинг",()=>SettingsPage("ping")),("Прокси по программам",()=>SettingsPage("apps")),("Настройки провайдеров",()=>SettingsPage("providers")));
        Section("Приложение",("Оформление",()=>SettingsPage("appearance")),("Питание и работа в фоне",()=>SettingsPage("behavior")),("Резервная копия",BackupDialog),("Открытие подписки с сайта",RegisterLinks),("Обновления",UpdateDialog));
        Section("Дополнительно",("Транспорт Xray · фрагментация, Mux и шумы",()=>SettingsPage("xray")),("Журнал и диагностика",()=>SettingsPage("logging")),("Открыть журнал",ShowJournal),("О приложении",About));
        body.Children.Add(U.Button("Сбросить настройки",()=>Reset(false),p));Button reset=U.Button("Сбросить приложение",()=>Reset(true),p);reset.Foreground=U.Brush("#ECA68E");body.Children.Add(reset);pageHost.Children.Add(U.Scroll(body));
    }
    private void SettingsPage(string key)
    {
        Preferences draft=JsonSerializer.Deserialize<Preferences>(JsonSerializer.Serialize(store.State.Preferences))!;
        object detailKey=new();StackPanel body=new();StackPanel? group=null;
        string title=key switch{"connection"=>"Соединение","tunnel"=>"Туннель и прокси","ping"=>"Пинг","xray"=>"Транспорт Xray","appearance"=>"Оформление","behavior"=>"Питание и фон","apps"=>"Прокси по программам","providers"=>"Настройки провайдеров",_=>"Журнал"};
        void Group(string caption){body.Children.Add(U.Text(caption.ToUpperInvariant(),11,p.Muted,true));U.Gap(body,8);group=new();body.Children.Add(U.Card(p,group,14));}
        void Add(UIElement row){if(group==null)body.Children.Add(row);else{if(group.Children.Count>0)group.Children.Add(new Border{Height=1,Background=p.Border,Margin=new(0,11,0,11)});group.Children.Add(row);}}
        void Note(string text){Add(U.Text(text,12,p.Muted));}
        void Choice(string label,string initial,(string Value,string Label)[] values,Action<string> apply){string current=initial;Button? selector=null;selector=U.Button(values.FirstOrDefault(v=>v.Value==current).Label??current,()=>{Sheet sheet=new(this,p,label);foreach(var option in values){var chosen=option;Button b=U.Button((chosen.Value==current?"✓  ":"○  ")+chosen.Label,()=>{current=chosen.Value;apply(current);selector!.Content=chosen.Label;sheet.Close();},p);b.HorizontalContentAlignment=HorizontalAlignment.Left;sheet.Body.Children.Add(b);}sheet.ShowDialog();},p);selector.MinWidth=180;selector.MaxWidth=270;selector.Margin=new(16,0,0,0);System.Windows.Automation.AutomationProperties.SetName(selector,label);Add(U.Pair(U.Text(label,14,p.Text,true),selector));}
        CheckBox Toggle(string label,bool current,string help=""){CheckBox toggle=new(){IsChecked=current,VerticalAlignment=VerticalAlignment.Center,Margin=new(16,0,0,0),MinWidth=32,MinHeight=32};System.Windows.Automation.AutomationProperties.SetName(toggle,label);StackPanel text=U.Stack(U.Text(label,14,p.Text,true));if(help.Length>0){U.Gap(text,4);text.Children.Add(U.Text(help,12,p.Muted));}Add(U.Pair(text,toggle));return toggle;}
        TextBox Field(string label,string value,bool multiline=false){TextBox box=U.Field(value,multiline);box.Margin=new(0,7,0,0);box.MaxLength=multiline?16000:2048;System.Windows.Automation.AutomationProperties.SetName(box,label);Add(U.Stack(U.Text(label,13,p.Text,true),box));return box;}
        Action commit=()=>{};
        if(key=="providers"){
            Group("Обновить");CheckBox auto=Toggle("Автообновление",draft.AutoRefresh),interval=Toggle("Интервал из подписки",draft.ProviderInterval),notify=Toggle("Уведомлять об обновлениях",draft.NotifyProviderUpdates);TextBox hours=Field("Общий интервал, часы · 1–168",draft.DefaultRefreshHours.ToString());
            Group("При запуске и обновлении");CheckBox launch=Toggle("Обновлять при запуске",draft.RefreshOnLaunch),ping=Toggle("Пинг при запуске",draft.PingOnLaunch),after=Toggle("Пинг после обновления",draft.PingOnUpdate);
            Group("Срок подписки");CheckBox expiry=Toggle("Напомнить за 3 дня",draft.SubscriptionReminders);Note("Напоминания работают, пока ClickHide открыт, в том числе в трее. Для каждого срока подписки уведомление показывается один раз.");
            commit=()=>{draft.AutoRefresh=auto.IsChecked==true;draft.ProviderInterval=interval.IsChecked==true;draft.NotifyProviderUpdates=notify.IsChecked==true;draft.RefreshOnLaunch=launch.IsChecked==true;draft.PingOnLaunch=ping.IsChecked==true;draft.PingOnUpdate=after.IsChecked==true;draft.SubscriptionReminders=expiry.IsChecked==true;draft.DefaultRefreshHours=int.Parse(hours.Text);if(!draft.ProviderInterval)foreach(Subscription sub in store.State.Subscriptions)if(sub.RefreshHours>0)sub.RefreshHours=draft.DefaultRefreshHours;};
        }
        if(key=="apps"){
            Group("Маршруты программ");CheckBox active=Toggle("Включить правила по программам",draft.AppRouting);Choice("Для остальных программ",draft.DefaultAppRoute,new[]{("vpn","Через VPN с правилами сайтов"),("direct","Напрямую")},v=>draft.DefaultAppRoute=v);
            Note("Оба списка работают одновременно в TUN. Каждая программа может быть только в одном списке. Правило для EXE имеет приоритет над правилами сайтов. Переподключитесь для применения. Адаптер VPN остаётся видимым в Windows.");
            Group("Напрямую");TextBox direct=Field("Напрямую · полные пути EXE",string.Join("\n",draft.DirectApps),true);Add(U.Button("Добавить EXE в «Напрямую»",()=>{OpenFileDialog f=new(){Filter="Программа|*.exe"};if(f.ShowDialog(this)==true)direct.Text+=(direct.Text.Length>0?"\n":"")+f.FileName;},p));
            Group("● Через VPN");TextBox tunnel=Field("Через VPN · полные пути EXE",string.Join("\n",draft.VpnApps),true);Add(U.Button("Добавить EXE в «Через VPN»",()=>{OpenFileDialog f=new(){Filter="Программа|*.exe"};if(f.ShowDialog(this)==true)tunnel.Text+=(tunnel.Text.Length>0?"\n":"")+f.FileName;},p));
            commit=()=>{draft.AppRouting=active.IsChecked==true;draft.DirectApps=AppRules.Parse(direct.Text);draft.VpnApps=AppRules.Parse(tunnel.Text);};
        }
        if(key=="connection")
        {
            Group("DNS и адреса");Choice("Основной DNS через VPN",draft.Dns,new[]{("google","Google · 8.8.8.8"),("cloudflare","Cloudflare · 1.1.1.1"),("quad9","Quad9 · 9.9.9.9")},v=>draft.Dns=v);
            CheckBox doh=Toggle("Шифровать прямой DNS (DoH)",draft.SecureDirectDns,"Адрес VPN-сервера и российские сайты разрешаются зашифрованно. Bootstrap использует выбранного провайдера, российские сайты — Яндекс DNS. Если сеть блокирует DoH и интернет или VPN не работают, выключите эту настройку.");
            CheckBox ipv6=Toggle("IPv6 через VPN",draft.Ipv6,"Выключите, если ваша сеть не поддерживает IPv6.");
            Group("Маршрутизация");CheckBox ru=Toggle("Российские сайты напрямую",draft.RuDirect,"Российские наборы и домены .ru/.рф идут мимо VPN."),lan=Toggle("Локальная сеть напрямую",draft.LanDirect,"Доступ к устройствам в вашей сети.");TextBox domains=Field("Дополнительные домены напрямую",draft.ExtraDirect,true);
            Note("Сетевые настройки применяются после переподключения. Прямой DoH sing-box не меняет системный DNS сайдкаров Xray/Mieru.");
            commit=()=>{draft.SecureDirectDns=doh.IsChecked==true;draft.RuDirect=ru.IsChecked==true;draft.LanDirect=lan.IsChecked==true;draft.Ipv6=ipv6.IsChecked==true;draft.ExtraDirect=domains.Text;};
        }
        if(key=="tunnel")
        {
            StackPanel? tunOptions=null,proxyOptions=null;Group("Режим работы");Choice("Режим туннеля",draft.TunnelMode,new[]{("both","TUN + PROXY"),("tun","TUN ONLY"),("proxy","PROXY ONLY")},v=>{draft.TunnelMode=v;if(tunOptions!=null)tunOptions.IsEnabled=draft.TunEnabled;if(proxyOptions!=null)proxyOptions.IsEnabled=draft.ProxyEnabled;});
            Note("TUN направляет трафик Windows через VPN и запрашивает права администратора. PROXY ONLY работает без TUN и UAC: укажите локальный SOCKS5/HTTP-прокси в нужной программе. Системные настройки прокси Windows не меняются.");
            Group("TUN");tunOptions=group;group!.IsEnabled=draft.TunEnabled;Choice("Сетевой стек",draft.Stack,new[]{("mixed","Смешанный"),("system","Системный"),("gvisor","gVisor")},v=>draft.Stack=v);TextBox mtu=Field("MTU · 1280–9000",draft.Mtu.ToString());
            Group("Локальный прокси");proxyOptions=group;group!.IsEnabled=draft.ProxyEnabled;TextBox port=Field("Порт · 127.0.0.1",draft.ProxyPort.ToString());Note("Доступен в TUN + PROXY и PROXY ONLY. Логин и пароль создаются заново при подключении. Кнопка ниже показывает данные активного подключения; в журнал они не попадают.");Add(U.Button("Данные активного прокси",ProxyDialog,p));
            commit=()=>{draft.Mtu=int.Parse(mtu.Text);draft.ProxyPort=int.Parse(port.Text);};
        }
        if(key=="ping")
        {
            Group("Способ проверки");Choice("Тип пинга",draft.PingType,new[]{("GET","Proxy GET"),("HEAD","Proxy HEAD"),("TCP","TCP-подключение")},v=>draft.PingType=v);TextBox tcp=Field("Таймаут TCP · 500–10000 мс",draft.PingTimeout.ToString());
            Group("Проверка через прокси");TextBlock timeout=U.Text("Таймаут Proxy: "+draft.ProxyPingTimeout/1000+" с",14,p.Text,true);Slider slider=new(){Minimum=5,Maximum=15,Value=draft.ProxyPingTimeout/1000.0,TickFrequency=1,IsSnapToTickEnabled=true,Margin=new(0,12,0,4)};slider.ValueChanged+=(_,_)=>timeout.Text="Таймаут Proxy: "+(int)slider.Value+" с";System.Windows.Automation.AutomationProperties.SetName(slider,"Таймаут прокси-пинга");Add(U.Stack(timeout,slider));TextBox url=Field("URL теста · HTTP или HTTPS",draft.PingUrl);
            Note("GET и HEAD проверяют ответ сайта через выбранный профиль. HEAD загружает только заголовки. HY2, TUIC, Mieru и QUIC используют Proxy GET вместо TCP. HTTP не шифрует запрос к сайту проверки; для него выбирайте HTTPS.");
            Group("Результат");Choice("Отображение в списке серверов",draft.PingDisplay,new[]{("time","Время"),("status","Доступность"),("both","Время и статус")},v=>draft.PingDisplay=v);commit=()=>{draft.PingTimeout=int.Parse(tcp.Text);draft.ProxyPingTimeout=(int)slider.Value*1000;draft.PingUrl=url.Text.Trim();};
        }
        if(key=="behavior")
        {
            Group("Питание");CheckBox locked=Toggle("Отключать после 5 минут блокировки",draft.DisconnectOnLock,"Через пять минут блокировки Windows закрываются VPN, проверки и все процессы ClickHide. Ранняя разблокировка отменяет таймер. Во сне Windows выполнение отложено до пробуждения."),awake=Toggle("Не давать компьютеру засыпать",draft.KeepAwake,"Пока VPN подключён, запрещает автоматический сон. Экран может выключаться. Увеличивает расход батареи; ручной сон и закрытие крышки остаются под управлением Windows.");
            Group("Работа приложения");CheckBox close=Toggle("Закрывать окно в системный трей",draft.CloseToTray),auto=Toggle("Обновлять подписки автоматически",draft.AutoRefresh),ram=Toggle("Показывать потребление ОЗУ на главной",draft.MemoryMonitor);
            Group("Запуск и ярлыки");CheckBox desktop=Toggle("Ярлык на рабочем столе",draft.DesktopShortcut);bool startup=Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Run","ClickHide",null)!=null;CheckBox start=Toggle("Запускать при входе в Windows",startup);Note("Ярлык в меню «Пуск» создаётся автоматически. Обновление подписок работает, пока ClickHide открыт, в том числе в трее.");
            commit=()=>{draft.DisconnectOnLock=locked.IsChecked==true;draft.KeepAwake=awake.IsChecked==true;draft.CloseToTray=close.IsChecked==true;draft.AutoRefresh=auto.IsChecked==true;draft.MemoryMonitor=ram.IsChecked==true;if(draft.DesktopShortcut!=(desktop.IsChecked==true)){Shortcuts.Desktop(desktop.IsChecked==true);draft.DesktopShortcut=desktop.IsChecked==true;}if(start.IsChecked!=startup){using RegistryKey run=Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run");if(start.IsChecked==true)run.SetValue("ClickHide","\""+Product.Exe+"\" --background");else run.DeleteValue("ClickHide",false);}};
        }
        if(key=="appearance")
        {
            body.Children.Add(U.Text("ПРЕДПРОСМОТР",11,p.Muted,true));U.Gap(body,8);Border preview=new(){Margin=new(0,0,0,14)};body.Children.Add(preview);
            TextBox hex=null!;CheckBox system=null!;bool syncing=false;
            void Refresh()
            {
                // The preview is built from the draft palette, so theme, accent, corners and button style show before saving.
                Palette d=new(draft);StackPanel inside=new();inside.Children.Add(U.Text(Product.DisplayName,17,d.Text,true));U.Gap(inside,10);
                Grid server=new();server.Children.Add(new Border{Background=d.Selected,CornerRadius=new(d.R(10)),Padding=new(14,10,12,10),Child=U.Text("Название сервера",13,d.Text,true)});server.Children.Add(new Border{Width=3,Margin=new(2,8,0,8),HorizontalAlignment=HorizontalAlignment.Left,CornerRadius=new(1.5),Background=d.Accent});inside.Children.Add(server);U.Gap(inside,10);
                Button sample=new(){Content="Включить VPN",MinHeight=36,FontWeight=FontWeights.SemiBold,IsHitTestVisible=false,Focusable=false,Template=SampleTemplate(d.R(12))};d.StyleConnect(sample);System.Windows.Automation.AutomationProperties.SetName(sample,"Предпросмотр кнопки подключения");inside.Children.Add(sample);
                preview.Background=d.Bg;preview.BorderBrush=d.Border;preview.BorderThickness=new(1);preview.CornerRadius=new(d.R(14));preview.Padding=new(16);preview.Child=inside;
            }
            Group("Тема");Choice("Тема",draft.Theme,Palette.ThemeNames,v=>{draft.Theme=v;Refresh();});
            Group("Цвет акцента");WrapPanel colors=new();foreach(var color in Palette.Presets){var c=color;Button b=U.Button(c.Name,()=>{system.IsChecked=false;draft.SystemAccent=false;hex.Text=c.Hex;},p);b.Background=U.Brush(c.Hex);b.Foreground=U.Brush("#101822");b.Width=110;b.Margin=new(0,4,8,4);colors.Children.Add(b);}Add(colors);
            Slider hue=new(){Minimum=0,Maximum=359,SmallChange=5,LargeChange=30,Margin=new(0,4,0,0),Height=26};System.Windows.Automation.AutomationProperties.SetName(hue,"Оттенок своего цвета");GradientStopCollection rainbow=new();for(int i=0;i<=6;i++)rainbow.Add(new GradientStop(Hsv(i*60),i/6.0));hue.Background=new LinearGradientBrush(rainbow,0);
            Add(U.Stack(U.Text("Свой цвет · оттенок",13,p.Text,true),hue));
            hex=Field("Свой цвет · HEX",draft.Accent);hex.MaxLength=7;hex.FontFamily=new("Consolas");
            hex.TextChanged+=(_,_)=>{string v=hex.Text.Trim();if(!v.StartsWith('#'))v="#"+v;if(!System.Text.RegularExpressions.Regex.IsMatch(v,"^#[0-9A-Fa-f]{6}$"))return;draft.Accent=v.ToUpperInvariant();if(!syncing){syncing=true;hue.Value=HueOf(draft.Accent);syncing=false;}Refresh();};
            hue.ValueChanged+=(_,_)=>{if(syncing)return;syncing=true;Color c=Hsv(hue.Value);hex.Text=$"#{c.R:X2}{c.G:X2}{c.B:X2}";syncing=false;};
            syncing=true;hue.Value=HueOf(draft.Accent);syncing=false;
            system=Toggle("Цвет акцента Windows",draft.SystemAccent,Palette.WindowsAccent()==null?"Цвет Windows не найден, используется выбранный выше.":"Берётся из «Параметры → Персонализация → Цвета». Яркость подстраивается под тему.");
            system.Checked+=(_,_)=>{draft.SystemAccent=true;Refresh();};system.Unchecked+=(_,_)=>{draft.SystemAccent=false;Refresh();};
            Group("Форма");Choice("Углы",draft.CornerRadius.ToString(),new[]{("12","Строгие"),("20","Обычные"),("28","Круглые")},v=>{draft.CornerRadius=int.Parse(v);Refresh();});
            Choice("Кнопка подключения",draft.ButtonStyle,new[]{("fill","Заливка"),("gradient","Градиент"),("outline","Контур")},v=>{draft.ButtonStyle=v;Refresh();});Note("Скругление карточек, кнопок и полей. Расположение элементов не меняется.");
            Group("Движение");CheckBox calm=Toggle("Меньше анимации",draft.ReduceMotion,"Страницы, переключатели и кнопки меняются без движения. Настройка «Эффекты анимации» Windows тоже учитывается.");
            Note("Интерфейс следует масштабу экрана и настройкам доступности Windows.");
            Button resetLook=U.Button("Сбросить оформление",()=>{Preferences d=new();Preferences live=store.State.Preferences;live.Theme=d.Theme;live.Accent=d.Accent;live.SystemAccent=d.SystemAccent;live.CornerRadius=d.CornerRadius;live.ButtonStyle=d.ButtonStyle;live.ReduceMotion=d.ReduceMotion;store.Save();RenderFrame();SettingsPage("appearance");Hint("Оформление сброшено",false);},p);resetLook.Margin=new(0,14,0,0);body.Children.Add(resetLook);
            commit=()=>{draft.ReduceMotion=calm.IsChecked==true;draft.SystemAccent=system.IsChecked==true;};Refresh();
        }
        if(key=="logging"){Group("Диагностика");Choice("Уровень журнала",draft.LogLevel,new[]{("events","События"),("errors","Только ошибки"),("diagnostic","Подробная диагностика"),("none","Выключено")},v=>draft.LogLevel=v);Note("Подробный журнал включайте на время поиска проблемы. Ссылки, UUID и пароли маскируются. Хранятся последние 500 строк в памяти.");Add(U.Button("Открыть журнал",ShowJournal,p));}
        if(key=="xray")
        {
            Add(U.Text("Xray · VLESS / Trojan. По умолчанию всё выключено. HY2, TUIC, AnyTLS, Naive и Mieru не изменяются.",14,p.Muted));
            Group("Фрагментация TCP");CheckBox fragment=Toggle("Фрагментация TCP",draft.FragmentEnabled);
            Choice("Пакеты",draft.FragmentPackets,new[]{("tlshello","TLS ClientHello"),("1-3","Первые 1–3 записи"),("1-5","Первые 1–5 записей")},s=>draft.FragmentPackets=s);
            TextBox PairField(string title,int a,int b){Add(U.Text(title+" · мин–макс",13,p.Muted));TextBox box=U.Field(a+"-"+b);Add(box);return box;}
            (int,int) Range(TextBox field){var v=field.Text.Split('-');if(v.Length!=2)throw new Exception("Укажите диапазон мин-макс");return(int.Parse(v[0]),int.Parse(v[1]));}
            TextBox length=PairField("Длина фрагмента, байт",draft.FragmentMin,draft.FragmentMax),delay=PairField("Задержка, мс",draft.FragmentDelayMin,draft.FragmentDelayMax),split=PairField("Число фрагментов",draft.FragmentSplitMin,draft.FragmentSplitMax);
            Group("Мультиплексирование");CheckBox mux=Toggle("Мультиплексирование (Mux)",draft.MuxEnabled);
            Add(U.Text("Mux несовместим с XHTTP и XTLS Flow. -1 отключает соответствующий тип потоков.",13,p.Muted));
            Add(U.Text("TCP-потоки · -1…128",13,p.Muted));TextBox tcp=U.Field(draft.MuxTcp.ToString());Add(tcp);
            Add(U.Text("XUDP-потоки · -1…1024",13,p.Muted));TextBox udp=U.Field(draft.MuxUdp.ToString());Add(udp);
            Choice("QUIC в Mux",draft.MuxQuic,new[]{("reject","Отклонять"),("allow","Разрешать"),("skip","В обход Mux")},s=>draft.MuxQuic=s);
            Group("Шумы UDP");CheckBox noise=Toggle("Шумы UDP Xray",draft.NoiseEnabled);
            Add(U.Text("Требуют профиля с транспортом mKCP + TLS. Для TCP / gRPC / XHTTP включение будет отклонено. Шумы HY2 / TUIC этой настройкой не добавляются.",13,p.Muted));
            Choice("Тип шума",draft.NoiseType,new[]{("rand","Случайные байты"),("str","Текст"),("hex","Hex"),("base64","Base64")},s=>draft.NoiseType=s);
            Add(U.Text("Пакет · для случайных байтов длина 1–8192",13,p.Muted));TextBox packet=U.Field(draft.NoisePacket);Add(packet);TextBox noiseDelay=PairField("Задержка шума, мс",draft.NoiseDelayMin,draft.NoiseDelayMax);
            commit=()=>{draft.FragmentEnabled=fragment.IsChecked==true;draft.MuxEnabled=mux.IsChecked==true;draft.NoiseEnabled=noise.IsChecked==true;(draft.FragmentMin,draft.FragmentMax)=Range(length);(draft.FragmentDelayMin,draft.FragmentDelayMax)=Range(delay);(draft.FragmentSplitMin,draft.FragmentSplitMax)=Range(split);draft.MuxTcp=int.Parse(tcp.Text);draft.MuxUdp=int.Parse(udp.Text);draft.NoisePacket=packet.Text;(draft.NoiseDelayMin,draft.NoiseDelayMax)=Range(noiseDelay);};
        }
        Grid view=new();view.RowDefinitions.Add(new(){Height=GridLength.Auto});view.RowDefinitions.Add(new(){Height=new GridLength(1,GridUnitType.Star)});view.RowDefinitions.Add(new(){Height=GridLength.Auto});
        Grid heading=U.Pair(U.Text(title,22,p.Text,true),U.Back("Настройки",()=>CloseDetail(detailKey),p));heading.Margin=new(0,0,0,16);view.Children.Add(heading);ScrollViewer scroll=U.Scroll(body);Grid.SetRow(scroll,1);view.Children.Add(scroll);
        Button save=U.Button("Готово",()=>{try{commit();draft.Validate();CancelPings();store.State.Preferences=draft;store.Save();RenderFrame();PlanRefresh();ApplyPowerPolicy();}catch(Exception error){Hint(error.Message,true);}},p,true);save.Margin=new(0,12,0,0);Grid.SetRow(save,2);view.Children.Add(save);OpenDetail(detailKey,view);
    }
    private static Color Hsv(double hue){double h=(hue%360+360)%360/60,s=.72,v=.95,c=v*s,x=c*(1-Math.Abs(h%2-1)),m=v-c;(double r,double g,double b)=h<1?(c,x,0d):h<2?(x,c,0d):h<3?(0d,c,x):h<4?(0d,x,c):h<5?(x,0d,c):(c,0d,x);return Color.FromRgb((byte)Math.Round((r+m)*255),(byte)Math.Round((g+m)*255),(byte)Math.Round((b+m)*255));}
    private static double HueOf(string hex){Color c=(Color)ColorConverter.ConvertFromString(hex);double r=c.R/255.0,g=c.G/255.0,b=c.B/255.0,max=Math.Max(r,Math.Max(g,b)),min=Math.Min(r,Math.Min(g,b)),d=max-min;if(d==0)return 0;double h=max==r?(g-b)/d%6:max==g?(b-r)/d+2:(r-g)/d+4;return(h*60+360)%360;}
    /// <summary>Static button look for the preview: the live template would pick up hover and press triggers.</summary>
    private static ControlTemplate SampleTemplate(double radius){FrameworkElementFactory border=new(typeof(Border));border.SetValue(Border.CornerRadiusProperty,new CornerRadius(radius));border.SetBinding(Border.BackgroundProperty,new System.Windows.Data.Binding("Background"){RelativeSource=System.Windows.Data.RelativeSource.TemplatedParent});border.SetBinding(Border.BorderBrushProperty,new System.Windows.Data.Binding("BorderBrush"){RelativeSource=System.Windows.Data.RelativeSource.TemplatedParent});border.SetBinding(Border.BorderThicknessProperty,new System.Windows.Data.Binding("BorderThickness"){RelativeSource=System.Windows.Data.RelativeSource.TemplatedParent});FrameworkElementFactory text=new(typeof(ContentPresenter));text.SetValue(FrameworkElement.HorizontalAlignmentProperty,HorizontalAlignment.Center);text.SetValue(FrameworkElement.VerticalAlignmentProperty,VerticalAlignment.Center);text.SetBinding(System.Windows.Documents.TextElement.ForegroundProperty,new System.Windows.Data.Binding("Foreground"){RelativeSource=System.Windows.Data.RelativeSource.TemplatedParent});border.AppendChild(text);return new ControlTemplate(typeof(Button)){VisualTree=border};}
    private void ProxyDialog(){Sheet sheet=new(this,p,"Локальный прокси");if(!vpn.Running||vpn.ProxyPort==0)sheet.Paragraph("Включите подключение в режиме TUN + PROXY или PROXY ONLY.");else{sheet.Paragraph("SOCKS5 / HTTP · только этот компьютер");TextBox data=U.Field("127.0.0.1:"+vpn.ProxyPort+"\nЛогин: "+vpn.ProxyUser+"\nПароль: "+vpn.ProxyPassword,true);data.IsReadOnly=true;sheet.Body.Children.Add(data);sheet.Paragraph("Данные меняются при переподключении. Не передавайте их посторонним.");}sheet.ShowDialog();}
    private void ShowJournal(){Sheet sheet=new(this,p,"Журнал");string Value(){lock(journalGate)return string.Join('\n',journal);}TextBox logs=U.Field(Value(),true);logs.IsReadOnly=true;logs.Height=350;logs.FontFamily=new("Consolas");logs.FontSize=11;sheet.Body.Children.Add(logs);sheet.Body.Children.Add(U.Button("Обновить",()=>logs.Text=Value(),p));sheet.Body.Children.Add(U.Button("Копировать",()=>Clipboard.SetText(Value()),p));sheet.Body.Children.Add(U.Button("Очистить",()=>{lock(journalGate)journal.Clear();logs.Clear();},p));sheet.ShowDialog();}
    private void Reset(bool all)
    {
        if(vpn.Running||vpn.Busy){Hint("Сначала отключите VPN",true);return;}
        Confirm(all?"Сбросить приложение":"Сбросить настройки",all?"Удалить все подписки, серверы и настройки? HWID Windows сохранится.":"Вернуть настройки по умолчанию? Подписки и серверы останутся.","Сбросить",()=>{CancelPings();pingResults.Clear();Shortcuts.Desktop(false);store.Reset(all);lock(journalGate)journal.Clear();RenderFrame();PlanRefresh();return Task.CompletedTask;});
    }
    private void RegisterLinks(){Sheet sheet=new(this,p,"Открытие с сайта");sheet.Paragraph("Кнопка «Автодобавление в ClickHide» сможет открывать подписку в этом приложении. Привязка создаётся только для текущего пользователя Windows. Привязка включается при установке и запуске ClickHide; здесь её можно восстановить.");sheet.Primary("Включить ссылки ClickHide",()=>{if(preview)return;Shortcuts.RegisterProtocol(Product.Exe);sheet.Close();Hint("Открытие ссылок включено");});sheet.ShowDialog();}
    private void About(){Sheet sheet=new(this,p,"О приложении");sheet.Body.Children.Add(U.Logo(72));sheet.Paragraph(Product.DisplayName+" "+Product.Version+" · Windows x64 · Бета\nWindows 10/11\n\nNaiveProxy · AnyTLS · Mieru · HY2 · TUIC · VLESS/Trojan · gRPC · XHTTP · Reality\n\nsing-box 1.14.6 · Xray 26.11.9 · Mieru 3.39.0\nGPL-3.0-or-later. Лицензии находятся в папке Assets/licenses.\n\nWindows учитывается как отдельное устройство подписки. Идентификатор сохраняется при обновлении и повторной установке на той же Windows и учётной записи.");sheet.Body.Children.Add(U.Button("Сообщить о баге",BugReport,p));sheet.ShowDialog();}
    private void LegacyBackupDialog(){Sheet sheet=new(this,p,"Резервная копия");sheet.Paragraph("Подписки, серверы и настройки шифруются паролем. Сохраните пароль: восстановить его нельзя. HWID другого компьютера не копируется.");PasswordBox password=new(){Margin=new Thickness(0,0,0,12)};sheet.Body.Children.Add(password);sheet.Body.Children.Add(U.Button("Создать копию",()=>Perform(async()=>{if(password.Password.Length<8)throw new Exception("Пароль — минимум 8 символов");SaveFileDialog file=new(){FileName="ClickHide-Windows.chbak",Filter="Резервная копия|*.chbak"};if(file.ShowDialog(this)==true){store.Backup(file.FileName,password.Password);sheet.Close();Hint("Копия сохранена");}await Task.CompletedTask;}),p));sheet.Body.Children.Add(U.Button("Восстановить",()=>Perform(async()=>{if(vpn.Running||vpn.Busy)throw new Exception("Сначала отключите VPN");OpenFileDialog file=new(){Filter="Резервная копия Windows|*.chbak"};if(file.ShowDialog(this)==true)Confirm("Восстановить копию","Заменить подписки и настройки содержимым выбранной копии?","Восстановить",()=>{store.Restore(file.FileName,password.Password);pingResults.Clear();RenderFrame();PlanRefresh();Hint("Копия восстановлена");return Task.CompletedTask;});await Task.CompletedTask;}),p));sheet.ShowDialog();}
    private async Task CheckUpdates(bool force){if(preview)return;Task? current=updateCheck;if(current==null){if(!Updates.Due(force,DateTimeOffset.UtcNow,lastUpdateAttempt,lastUpdateSuccess,updateFailed))return;current=updateCheck=CheckUpdatesCore();}try{await current;if(force)Hint(release==null?"Канал Windows пока не опубликован":release.Build>Updates.CurrentBuild?"Доступно обновление "+release.Version:"Установлена актуальная версия");}catch(OperationCanceledException)when(lifetime.IsCancellationRequested){}catch{if(force)throw;}}
    private async Task CheckUpdatesCore(){await Task.Yield();lastUpdateAttempt=DateTimeOffset.UtcNow;try{Release? found=await Updates.Check(lifetime.Token);release=found;lastUpdateSuccess=DateTimeOffset.UtcNow;updateFailed=false;if(release?.Build>Updates.CurrentBuild)Hint("Доступна Windows-версия "+release.Version+" · Настройки → Обновления");}catch(Exception error){updateFailed=true;Log("Ошибка проверки обновления: "+error.Message);throw;}finally{updateCheck=null;}}
    private void UpdateDialog()
    {
        Sheet sheet=new(this,p,"Обновления");TextBlock status=U.Text("Установлена версия "+Product.Version,15,p.Text,true);sheet.Body.Children.Add(status);
        sheet.Paragraph("После проверки подписи обновление установится автоматически в папку приложений текущего пользователя. Подписки, настройки и HWID сохранятся. VPN отключится, ClickHide перезапустится.");
        bool installing=false;System.Threading.CancellationTokenSource? downloadCancel=null;
        Button cancel=U.Button("Отменить загрузку",()=>downloadCancel?.Cancel(),p);cancel.Visibility=Visibility.Collapsed;sheet.Body.Children.Add(cancel);
        sheet.Body.Children.Add(U.Button("Проверить обновление",()=>Perform(async()=>{if(installing)return;status.Text="Проверяем…";try{await CheckUpdates(true);status.Text=release==null?"Канал Windows пока не опубликован":release.Build>Updates.CurrentBuild?"Доступна "+release.Version+"\n"+release.Notes:"Установлена актуальная версия";}catch(Exception error){status.Text=error.Message;throw;}}),p));
        Button? install=null;install=sheet.Primary("Установить обновление",()=>Perform(async()=>
        {
            if(installing)return;if(release==null||release.Build<=Updates.CurrentBuild)throw new Exception("Сначала проверьте обновления");
            installing=true;install!.IsEnabled=false;
            try
            {
                Release selected=release;downloadCancel=System.Threading.CancellationTokenSource.CreateLinkedTokenSource(lifetime.Token);cancel.Visibility=Visibility.Visible;
                var progress=new Progress<UpdateProgress>(value=>{if(!installing||closed)return;status.Text=value.Verifying?"Загрузка завершена. Проверяем SHA-256…":"Скачивание: "+(100.0*value.Received/value.Total).ToString("0.0")+"% · "+Product.Bytes(value.Received)+" / "+Product.Bytes(value.Total);});
                status.Text="Подключаемся к серверу обновлений…";
                string file=await Updates.Download(selected,downloadCancel.Token,progress:progress);cancel.Visibility=Visibility.Collapsed;
                status.Text="Подготавливаем установку…";
                string folder=await Task.Run(()=>Installer.Prepare(file,selected,store.State.Preferences.DesktopShortcut));
                try{File.Delete(file);}catch(IOException){}
                await vpn.Shutdown();Installer.Launch(folder);await Exit();
            }
            catch(OperationCanceledException){status.Text="Загрузка отменена. При повторе она продолжится.";}
            catch(Exception error){status.Text=NativeSession.Redact(error.Message);throw;}
            finally{installing=false;downloadCancel?.Dispose();downloadCancel=null;cancel.Visibility=Visibility.Collapsed;if(!closed)install.IsEnabled=true;}
        }));sheet.ShowDialog();
    }
}

