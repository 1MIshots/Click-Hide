using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;

namespace ClickHide;
internal sealed partial class MainWindow
{
    private string catalogQuery="";
    private TextBlock? catalogCount,policyCaption;
    private Border? catalogEmpty;
    private TextBlock? catalogEmptyTitle,catalogEmptyNote;
    private Button? allServers,favoriteServers;
    private StackPanel CatalogTools()
    {
        TextBox search=U.Field(catalogQuery);search.Tag="catalog-search";search.MaxLength=200;search.Margin=new(0,0,0,7);search.MinHeight=32;search.ToolTip="Название сервера, протокол или подписка";System.Windows.Automation.AutomationProperties.SetName(search,"Поиск серверов");
        Grid searchBox=U.Pair(search,new Border{Width=0});TextBlock placeholder=U.Text("Поиск · название, протокол, подписка",11.5,p.Muted);placeholder.Margin=new(11,0,0,7);placeholder.IsHitTestVisible=false;searchBox.Children.Add(placeholder);
        placeholder.Visibility=catalogQuery.Length==0?Visibility.Visible:Visibility.Collapsed;
        search.TextChanged+=(_,_)=>{catalogQuery=search.Text;placeholder.Visibility=catalogQuery.Length==0?Visibility.Visible:Visibility.Collapsed;UpdateCatalog();};
        allServers=U.Button("Все",()=>SetCatalogFilter(false),p);favoriteServers=U.Button("★ Избранное",()=>SetCatalogFilter(true),p);allServers.MinHeight=favoriteServers.MinHeight=28;allServers.Padding=favoriteServers.Padding=new(9,4,9,4);allServers.FontSize=favoriteServers.FontSize=11.5;allServers.Margin=new(0,0,5,0);favoriteServers.Margin=new(0);
        StackPanel filters=new(){Orientation=Orientation.Horizontal};filters.Children.Add(allServers);filters.Children.Add(favoriteServers);
        (string Id,string Title)[] orders=new[]{("default","Как в подписке"),("name","По названию"),("latency","По задержке")};
        Button? sort=null;sort=U.Button(orders.FirstOrDefault(x=>x.Id==store.State.CatalogSort).Title??orders[0].Title,()=>{Sheet choices=new(this,p,"Сортировка серверов");choices.Paragraph("По задержке: сначала успешные замеры за последние 5 минут. Без замера сервер остаётся в конце.");foreach(var order in orders){var option=order;choices.Body.Children.Add(U.Button((store.State.CatalogSort==option.Id?"✓  ":"")+option.Title,()=>{store.State.CatalogSort=option.Id;store.Save();sort!.Content=option.Title+"  ▾";UpdateCatalog();choices.Close();},p));}choices.ShowDialog();},p);sort.Content+="  ▾";sort.MinHeight=28;sort.Width=147;sort.FontSize=11.5;sort.Padding=new(8,4,8,4);sort.Margin=new(7,0,0,0);sort.ToolTip="Порядок серверов";System.Windows.Automation.AutomationProperties.SetName(sort,"Сортировка серверов");
        catalogCount=U.Text("",10.5,p.Muted);catalogCount.Margin=new(0,7,0,0);catalogCount.ToolTip="Сдвиг вправо — пинг, влево — удалить. Правый клик — действия. По задержке: сначала успешные замеры. Результаты хранятся до 5 минут.";
        return U.Stack(searchBox,U.Pair(filters,sort),catalogCount);
    }
    private static T? FindVisual<T>(DependencyObject root) where T:DependencyObject{for(int i=0;i<System.Windows.Media.VisualTreeHelper.GetChildrenCount(root);i++){DependencyObject child=System.Windows.Media.VisualTreeHelper.GetChild(root,i);if(child is T found)return found;T? nested=FindVisual<T>(child);if(nested!=null)return nested;}return null;}
    internal static bool IsCatalogAction(DependencyObject? source){for(DependencyObject? item=source;item!=null;item=CatalogParent(item)){if(item is Button)return true;if(item is ListBoxItem)return false;}return false;}
    private void SetCatalogFilter(bool favorites){store.State.FavoritesOnly=favorites;store.Save();UpdateCatalog();}
    private void ToggleFavorite(Node node){node.Favorite=!node.Favorite;store.Save();UpdateCatalog();}
    private void UpdateCatalog()
    {
        if(page!=0||servers==null||catalogCount==null)return;
        bool wasRendering=rendering;rendering=true;
        try
        {
            var scroller=FindVisual<System.Windows.Controls.ScrollViewer>(servers);double offset=scroller?.VerticalOffset??0;
            var values=ServerCatalog.Select(store.State,catalogQuery,Latency);
            for(int i=0;i<values.Count;i++)
            {
                Node node=values[i];NodeRow? row=rows.FirstOrDefault(r=>ReferenceEquals(r.Model,node));
                if(row==null){Subscription? owner=store.State.Subscriptions.FirstOrDefault(s=>s.Id==node.SubscriptionId);row=new(node,store.State.Subscriptions.Count>1&&store.State.HomeSubscription.Length==0&&owner!=null?SubscriptionLabels.Title(owner):"");rows.Insert(i,row);}
                else{int from=rows.IndexOf(row);if(from!=i)rows.Move(from,i);}
                long? delay=Latency(node);row.Latency=pendingProbeKeys.Contains(ProbeKey(node))?"…":delay.HasValue?PingResult.Format(delay.Value,store.State.Preferences.PingDisplay):"—";row.RefreshFavorite();
            }
            while(rows.Count>values.Count)rows.RemoveAt(rows.Count-1);
            servers.SelectedItem=rows.FirstOrDefault(r=>r.Model.Id==store.State.Selected);
            if(scroller!=null){servers.UpdateLayout();scroller.ScrollToVerticalOffset(offset);}
            catalogCount.Text=$"Показано {rows.Count} из {store.State.Nodes.Count} · ★ {store.State.Nodes.Count(n=>n.Favorite)}";
            if(allServers!=null&&favoriteServers!=null){allServers.Background=store.State.FavoritesOnly?p.Field:p.Selected;favoriteServers.Background=store.State.FavoritesOnly?p.Selected:p.Field;allServers.BorderBrush=store.State.FavoritesOnly?p.Border:p.Accent;favoriteServers.BorderBrush=store.State.FavoritesOnly?p.Accent:p.Border;}
            if(catalogEmpty!=null){catalogEmpty.Visibility=rows.Count==0?Visibility.Visible:Visibility.Collapsed;catalogEmptyTitle!.Text=store.State.Nodes.Count==0?"Добавьте подписку":catalogQuery.Trim().Length>0?"Ничего не найдено":store.State.FavoritesOnly?"В избранном пока пусто":"Нет серверов";catalogEmptyNote!.Text=store.State.Nodes.Count==0?"Вставьте ссылку или импортируйте файл и QR-код.":catalogQuery.Trim().Length>0?"Попробуйте другое название или протокол. Можно сбросить фильтры.":store.State.FavoritesOnly?"Нажмите ☆ рядом с сервером в списке «Все».":"Обновите подписку или выберите другую.";}
        }
        finally{rendering=wasRendering;}
        UpdateTicker();
    }
}
