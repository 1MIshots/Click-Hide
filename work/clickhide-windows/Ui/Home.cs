using System;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Markup;
using System.Windows.Media;

namespace ClickHide;
internal sealed partial class MainWindow
{
    private TextBlock? serverCaption;
    private void ChooseHomeSubscription(){Sheet sheet=new(this,p,"Серверы подписки");void Add(string id,string label){Button b=U.Button((store.State.HomeSubscription==id?"✓  ":"")+label,()=>{store.State.HomeSubscription=id;store.Save();sheet.Close();RenderPage();},p);b.Content=U.Text((store.State.HomeSubscription==id?"✓  ":"")+label,13,p.Text);b.HorizontalContentAlignment=HorizontalAlignment.Left;sheet.Body.Children.Add(b);}Add("","Все подписки и отдельные серверы");foreach(Subscription sub in store.State.Subscriptions)Add(sub.Id,SubscriptionLabels.Title(sub)+"\n"+SubscriptionLabels.Detail(sub));sheet.ShowDialog();}
    private void Home()
    {
        heroState=null;
        string filter=store.State.Subscriptions.Any(s=>s.Id==store.State.HomeSubscription)?store.State.HomeSubscription:"";
        Grid home=new();home.RowDefinitions.Add(new(){Height=GridLength.Auto});home.RowDefinitions.Add(new(){Height=new GridLength(1,GridUnitType.Star)});
        StackPanel tools=new(){Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};Button qr=U.Button("QR из файла",QrImport,p);qr.Content=U.IconLabel("scan","QR из файла",p.Text,15);System.Windows.Automation.AutomationProperties.SetName(qr,"QR из файла");qr.Margin=new(0,0,8,0);tools.Children.Add(qr);Button add=U.Button("Добавить",()=>ImportDialog(),p);add.Content=U.IconLabel("add","Добавить",p.Text,15);System.Windows.Automation.AutomationProperties.SetName(add,"Добавить");add.Margin=new(0);tools.Children.Add(add);
        StackPanel headingText=new(){VerticalAlignment=VerticalAlignment.Center};if(store.State.Subscriptions.Count>1){string selectLabel=filter.Length==0?"Все подписки":SubscriptionLabels.Account(store.State.Subscriptions.First(s=>s.Id==filter))+" · ID "+SubscriptionLabels.Id(store.State.Subscriptions.First(s=>s.Id==filter));Button select=U.Button(selectLabel,ChooseHomeSubscription,p);select.Content=U.Dropdown(selectLabel,p.Text,10.5);System.Windows.Automation.AutomationProperties.SetName(select,selectLabel);select.FontSize=10.5;select.Padding=new(8,3,8,3);select.MinHeight=24;select.HorizontalAlignment=HorizontalAlignment.Left;headingText.Children.Add(select);}Grid heading=U.Pair(headingText,tools);heading.Margin=new(0,0,0,12);home.Children.Add(heading);
        Grid columns=new();columns.ColumnDefinitions.Add(new(){Width=new GridLength(1,GridUnitType.Star)});columns.ColumnDefinitions.Add(new(){Width=new GridLength(14)});columns.ColumnDefinitions.Add(new(){Width=new GridLength(222)});Grid.SetRow(columns,1);home.Children.Add(columns);

        Grid serverArea=new();serverArea.RowDefinitions.Add(new(){Height=GridLength.Auto});serverArea.RowDefinitions.Add(new(){Height=new GridLength(1,GridUnitType.Star)});
        StackPanel summary=new();
        StackPanel summaryOwner=BuildSubscriptionSummary(filter);summary.Children.Add(summaryOwner);
        StackPanel catalogTools=CatalogTools();catalogTools.Margin=new(11,9,11,9);summary.Children.Add(catalogTools);serverArea.Children.Add(summary);
        rows.Clear();
        servers=new(){ItemsSource=rows,Background=Brushes.Transparent,BorderThickness=new(0),Foreground=p.Text,SelectionMode=SelectionMode.Single,Padding=new(0)};
        VirtualizingStackPanel.SetIsVirtualizing(servers,true);VirtualizingStackPanel.SetVirtualizationMode(servers,VirtualizationMode.Recycling);ScrollViewer.SetCanContentScroll(servers,true);ScrollViewer.SetHorizontalScrollBarVisibility(servers,ScrollBarVisibility.Disabled);
        servers.ItemTemplate=(DataTemplate)XamlReader.Parse("""
<DataTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"><Grid MinHeight="32"><Grid.ColumnDefinitions><ColumnDefinition Width="Auto"/><ColumnDefinition Width="*"/><ColumnDefinition Width="Auto"/><ColumnDefinition Width="Auto"/></Grid.ColumnDefinitions><Image Source="{Binding Flag}" Width="20" Height="14" Margin="0,0,9,0"><Image.Style><Style TargetType="Image"><Style.Triggers><DataTrigger Binding="{Binding Flag}" Value="{x:Null}"><Setter Property="Visibility" Value="Collapsed"/></DataTrigger></Style.Triggers></Style></Image.Style></Image><StackPanel Grid.Column="1" VerticalAlignment="Center"><TextBlock Text="{Binding Name}" TextTrimming="CharacterEllipsis" TextWrapping="NoWrap" FontWeight="SemiBold" FontSize="13"/><DockPanel Margin="0,3,0,0"><TextBlock DockPanel.Dock="Right" Text="{Binding LoadLabel}" Visibility="{Binding LoadVisibility}" Margin="4,0,0,0" FontSize="10" ToolTip="Нагрузка по данным провайдера" Foreground="{DynamicResource CH.Muted}"/><TextBlock Text="{Binding Description}" TextTrimming="CharacterEllipsis" TextWrapping="NoWrap" ToolTip="{Binding Description}" FontSize="10" Foreground="{DynamicResource CH.Muted}"/></DockPanel></StackPanel><TextBlock Grid.Column="2" Text="{Binding Latency}" Visibility="{Binding LatencyVisibility}" Margin="8,0,0,0" VerticalAlignment="Center" HorizontalAlignment="Right" Foreground="{DynamicResource CH.Muted}" FontSize="11"/><Button Grid.Column="3" Content="{Binding ActionLabel}" Visibility="{Binding ActionVisibility}" Tag="{Binding Model.Id}" ToolTip="{Binding ActionLabel}" Padding="8,3" Margin="5,0,0,0" CommandParameter="swipe"/></Grid></DataTemplate>
""");
        servers.AddHandler(Button.ClickEvent,new RoutedEventHandler((sender,e)=>{if(e.OriginalSource is Button b&&b.Tag is string id){Node? node=store.State.Nodes.FirstOrDefault(n=>n.Id==id);if(node!=null){if(b.CommandParameter?.ToString()=="swipe"){NodeRow? row=rows.FirstOrDefault(r=>r.Model.Id==node.Id);if(row?.RevealAction=="delete")RemoveLocalServer(node.Id);else Ping(new[]{node});}}e.Handled=true;}}));
        servers.SelectedItem=rows.FirstOrDefault(r=>r.Model.Id==store.State.Selected);
        servers.SelectionChanged+=(_,_)=>{if(rendering||servers.SelectedItem is not NodeRow row)return;store.State.Selected=row.Model.Id;store.Save();UpdateHero();summary.Children.Remove(summaryOwner);summaryOwner=BuildSubscriptionSummary(filter);summary.Children.Insert(0,summaryOwner);if(vpn.Busy||vpn.Running&&vpn.ActiveId!=row.Model.Id)Perform(ConnectSelected);else if(recoveryPending){CancelRecovery();UpdateHero();}};
        AttachServerGestures();Grid.SetRow(servers,1);serverArea.Children.Add(servers);
        catalogEmptyTitle=U.Text("",18,p.Text,true);catalogEmptyNote=U.Text("",12,p.Muted);Button reset=U.Button(store.State.Nodes.Count==0?"Добавить подписку":"Сбросить фильтры",()=>{if(store.State.Nodes.Count==0){ImportDialog();return;}catalogQuery="";store.State.HomeSubscription="";store.Save();RenderPage();},p);
        catalogEmpty=new(){Background=p.Card,Padding=new Thickness(18),VerticalAlignment=VerticalAlignment.Top,Child=U.Stack(catalogEmptyTitle,new Border{Height=8},catalogEmptyNote,new Border{Height=10},reset)};Grid.SetRow(catalogEmpty,1);serverArea.Children.Add(catalogEmpty);
        Border serverCard=new(){Background=p.Card,BorderBrush=p.Border,BorderThickness=new(1),CornerRadius=new(p.R(14)),Child=serverArea};U.RoundClip(serverArea,p.R(13));columns.Children.Add(serverCard);

        Grid connection=new();connection.RowDefinitions.Add(new(){Height=GridLength.Auto});connection.RowDefinitions.Add(new(){Height=GridLength.Auto});connection.RowDefinitions.Add(new(){Height=GridLength.Auto});
        StackPanel status=new();status.Children.Add(U.Text("СОЕДИНЕНИЕ",10,p.Muted,true));U.Gap(status,12);
        connectionState=U.Text("Отключено",18,p.Text,true);status.Children.Add(connectionState);U.Gap(status,8);timerText=U.Text("00:00:00",27,p.Muted);timerText.FontFamily=new("Consolas");status.Children.Add(timerText);connection.Children.Add(status);
        StackPanel selected=new(){Margin=new Thickness(0,26,0,22)};activeFlag=new(){Width=32,Height=23,HorizontalAlignment=HorizontalAlignment.Left,Margin=new Thickness(0,0,0,10)};selected.Children.Add(activeFlag);serverCaption=U.Text("ВЫБРАННЫЙ СЕРВЕР",9.5,p.Muted,true);selected.Children.Add(serverCaption);U.Gap(selected,6);activeName=U.Text("Добавьте подписку или выберите сервер",12.5,p.Text);selected.Children.Add(activeName);Grid.SetRow(selected,1);connection.Children.Add(selected);
        policyCaption=U.Text("ПРИ ПОДКЛЮЧЕНИИ",9,p.Muted,true);StackPanel policy=U.Stack(policyCaption,new Border{Height=7},U.Text(ConnectionOverview.Mode(store.State.Preferences),11.5,p.Accent,true),new Border{Height=7},U.Text(ConnectionOverview.Rules(store.State.Preferences),10.5,p.Muted));policy.Margin=new(0,0,0,15);selected.Children.Add(new Border{Height=18});selected.Children.Add(policy);
        memoryLabel=U.Text("",10,p.Muted);memoryLabel.Margin=new(0,0,0,10);connectButton=U.Button("Включить VPN",()=>Perform(vpn.Running||recoveryPending?Disconnect:ConnectSelected),p,true);p.StyleConnect(connectButton);connectButton.MinHeight=38;connectButton.FontSize=13;connectButton.Margin=new(0);proxyButton=U.Button("Данные локального прокси",ProxyDialog,p);proxyButton.FontSize=11;StackPanel footer=U.Stack(memoryLabel,connectButton,proxyButton);Grid.SetRow(footer,2);connection.Children.Add(footer);
        heroState=null;
        connectionCard=new(){VerticalAlignment=VerticalAlignment.Top,Background=p.Card,BorderBrush=p.Border,BorderThickness=new(1),CornerRadius=new(p.R(14)),Padding=new Thickness(17),Child=connection};connectionCard.Child=U.Scroll(connection);columns.SizeChanged+=(_,_)=>connectionCard.MaxHeight=Math.Max(100,columns.ActualHeight);Grid.SetColumn(connectionCard,2);columns.Children.Add(connectionCard);
        pageHost.Children.Add(home);UpdateCatalog();UpdateHero();
    }
    private StackPanel BuildSubscriptionSummary(string filter)
    {
        StackPanel summary=new();
        Subscription? summarySubscription=store.State.Subscriptions.FirstOrDefault(s=>s.Id==(filter.Length>0?filter:Selected()?.SubscriptionId))??store.State.Subscriptions.FirstOrDefault();
        foreach(Subscription sub in store.State.Subscriptions.Where(s=>s==summarySubscription))
        {
            StackPanel actions=new(){Orientation=Orientation.Horizontal};
            actions.VerticalAlignment=VerticalAlignment.Center;
            actions.Children.Add(U.IconButton("refresh","Обновить подписку",()=>Perform(()=>Refresh(sub)),p,30));
            actions.Children.Add(U.IconButton("ping","Проверить пинг серверов",()=>Ping(store.State.Nodes.Where(n=>n.SubscriptionId==sub.Id)),p,30));
            actions.Children.Add(U.IconButton("more","Действия с подпиской",()=>SubscriptionOptions(sub),p,30));
            string updated=sub.Updated==DateTimeOffset.MinValue?"Ещё не обновлялась":"Обновлено "+sub.Updated.ToLocalTime().ToString("HH:mm");
            StackPanel metadata=U.Stack(U.Text(updated,10.5,p.Muted),new Border{Height=3},U.Text(sub.Traffic,11,p.Text));
            StackPanel caption=U.Stack(U.Text(SubscriptionLabels.Title(sub),12,p.Text,true),U.Text(SubscriptionLabels.Detail(sub).Replace("\n"," · "),10.5,p.Muted));
            caption.Margin=new(0,0,0,7);StackPanel content=U.Stack(caption,U.Pair(metadata,actions));
            WrapPanel links=new(){Margin=new(0,7,0,1)};
            foreach(var (label,address) in new[]{
                ("Бот","https://t.me/ClickHide_bot"),
                ("Поддержка","https://t.me/ClickHideSupport"),
                ("Сайт",Parser.Web(sub.WebUrl))})
            {
                if(address.Length==0)continue;
                Button link=U.Button(label,()=>Perform(()=>{Open(address);return Task.CompletedTask;}),p);
                StackPanel labelRow=new(){Orientation=Orientation.Horizontal};
                labelRow.Children.Add(new System.Windows.Shapes.Path{
                    Data=Geometry.Parse("M 8,1 L 13,1 L 13,6 M 13,1 L 5,9 M 6,2 L 1,2 L 1,13 L 12,13 L 12,8"),
                    Stroke=p.Accent,StrokeThickness=1.35,Width=14,Height=14,
                    VerticalAlignment=VerticalAlignment.Center,Margin=new(0,0,6,0)});
                labelRow.Children.Add(U.Text(label,11,p.Text,true));
                link.Content=labelRow;link.MinHeight=32;link.MinWidth=62;
                link.Padding=new(10,5,12,5);link.Margin=new(0,0,6,0);
                link.Background=p.Selected;link.BorderBrush=p.Border;link.BorderThickness=new(1);
                System.Windows.Automation.AutomationProperties.SetName(link,label);
                links.Children.Add(link);
            }
            content.Children.Add(links);
            if(sub.Error.Length>0){U.Gap(content,7);content.Children.Add(U.Text(sub.Error,11.5,U.Brush("#ECA68E")));}
            string announcement = sub.Announce;
            if(announcement.Length>0)
            {
                U.Gap(content,8);TextBlock message=U.Text(announcement,11.5,p.Text);message.LineHeight=16;message.LineStackingStrategy=LineStackingStrategy.BlockLineHeight;message.Tag="subscription-announcement";
                // Auto-sized text is never clipped or wrapped in its own ScrollViewer.
                content.Children.Add(new Border{Background=p.Field,CornerRadius=new(p.R(10)),Padding=new Thickness(11,9,11,9),Child=message});
            }
            summary.Children.Add(new Border{Background=p.Card,BorderBrush=p.Border,BorderThickness=new(0,0,0,1),Padding=new Thickness(11,10,11,10),Child=content});
        }
        return summary;
    }

}
