using System;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace ClickHide;
internal static class ServerGesture
{
    internal static string Resolve(double dx,double dy)=>Math.Abs(dx)>=48&&Math.Abs(dx)>Math.Abs(dy)*1.5?(dx>0?"ping":"delete"):"";
}
internal sealed partial class MainWindow
{
    private static DependencyObject? CatalogParent(DependencyObject item)=>item is ContentElement content?ContentOperations.GetParent(content)??(content as FrameworkContentElement)?.Parent:VisualTreeHelper.GetParent(item)??(item as FrameworkElement)?.Parent;
    private NodeRow? GestureRow(DependencyObject? item){for(;item!=null;item=CatalogParent(item))if(item is ListBoxItem container)return container.DataContext as NodeRow;return null;}
    private void CompleteServerGesture(string id,double dx,double dy,bool activate=false)
    {
        NodeRow? row=rows.FirstOrDefault(r=>r.Model.Id==id);if(row==null)return;string action=ServerGesture.Resolve(dx,dy);
        foreach(NodeRow other in rows)other.RevealAction=ReferenceEquals(other,row)?action:"";
        if(action.Length==0&&activate&&Math.Abs(dx)<8&&Math.Abs(dy)<8){servers!.SelectedItem=row;}
    }
    private void AttachServerGestures()
    {
        ListBox list=servers!;string dragId="";Point start=new();double originalScroll=0;int clicks=1;
        list.PreviewMouseLeftButtonDown+=(_,e)=>{if(IsCatalogAction(e.OriginalSource as DependencyObject))return;NodeRow? row=GestureRow(e.OriginalSource as DependencyObject);if(row==null)return;dragId=row.Model.Id;start=e.GetPosition(list);originalScroll=FindVisual<ScrollViewer>(list)?.VerticalOffset??0;clicks=e.ClickCount;list.CaptureMouse();e.Handled=true;};
        list.PreviewMouseMove+=(_,e)=>{if(dragId.Length==0)return;if(e.LeftButton!=MouseButtonState.Pressed){dragId="";list.ReleaseMouseCapture();return;}Point now=e.GetPosition(list);double dx=now.X-start.X,dy=now.Y-start.Y;if(Math.Abs(dy)>Math.Abs(dx)&&Math.Abs(dy)>12)FindVisual<ScrollViewer>(list)?.ScrollToVerticalOffset(originalScroll-dy/48);e.Handled=true;};
        list.PreviewMouseLeftButtonUp+=(_,e)=>{if(dragId.Length==0)return;Point end=e.GetPosition(list);string id=dragId;dragId="";list.ReleaseMouseCapture();double dx=end.X-start.X,dy=end.Y-start.Y;CompleteServerGesture(id,dx,dy,true);if(clicks==2&&Math.Abs(dx)<8&&Math.Abs(dy)<8&&!vpn.Busy)Perform(ConnectSelected);e.Handled=true;};
        list.LostMouseCapture+=(_,_)=>dragId="";
        int touchId=-1;string touchRow="";Point touchStart=new();double touchScroll=0;
        list.PreviewTouchDown+=(_,e)=>{if(IsCatalogAction(e.OriginalSource as DependencyObject))return;NodeRow? row=GestureRow(e.OriginalSource as DependencyObject);if(row==null||touchId>=0)return;touchId=e.TouchDevice.Id;touchRow=row.Model.Id;touchStart=e.GetTouchPoint(list).Position;touchScroll=FindVisual<ScrollViewer>(list)?.VerticalOffset??0;e.TouchDevice.Capture(list);e.Handled=true;};
        list.PreviewTouchMove+=(_,e)=>{if(e.TouchDevice.Id!=touchId)return;Point at=e.GetTouchPoint(list).Position;double dx=at.X-touchStart.X,dy=at.Y-touchStart.Y;if(Math.Abs(dy)>Math.Abs(dx)&&Math.Abs(dy)>12)FindVisual<ScrollViewer>(list)?.ScrollToVerticalOffset(touchScroll-dy/48);e.Handled=true;};
        list.PreviewTouchUp+=(_,e)=>{if(e.TouchDevice.Id!=touchId)return;Point at=e.GetTouchPoint(list).Position;string id=touchRow;touchId=-1;touchRow="";e.TouchDevice.Capture(null);CompleteServerGesture(id,at.X-touchStart.X,at.Y-touchStart.Y,true);e.Handled=true;};
        list.LostTouchCapture+=(_,e)=>{if(e.TouchDevice.Id==touchId){touchId=-1;touchRow="";}};
        list.PreviewMouseRightButtonDown+=(_,e)=>{NodeRow? row=GestureRow(e.OriginalSource as DependencyObject);if(row==null)return;OpenServerMenu(row.Model);e.Handled=true;};
        list.PreviewKeyDown+=(_,e)=>{if(e.Key==Key.Delete&&list.SelectedItem is NodeRow row){RemoveLocalServer(row.Model.Id);e.Handled=true;}else if((e.Key==Key.Apps||e.Key==Key.F10&&Keyboard.Modifiers.HasFlag(ModifierKeys.Shift))&&list.SelectedItem is NodeRow chosen){OpenServerMenu(chosen.Model);e.Handled=true;}};
    }
    private void OpenServerMenu(Node node)
    {
        ContextMenu menu=new(){PlacementTarget=servers};void Item(string text,Action action){MenuItem item=new(){Header=text};item.Click+=(_,_)=>action();menu.Items.Add(item);}
        Item("Проверить пинг",()=>Ping(new[]{node}));Item(node.Favorite?"Убрать из избранного":"В избранное",()=>ToggleFavorite(node));Item("Удалить с устройства",()=>RemoveLocalServer(node.Id));menu.IsOpen=true;
    }
    private void RemoveLocalServer(string id)
    {
        Node? node=store.State.Nodes.FirstOrDefault(n=>n.Id==id);if(node==null)return;
        string? Blocked()=>vpn.Running||vpn.Busy?"Сначала отключите VPN или прокси":node.SubscriptionId.Length>0&&refreshes.ContainsKey(node.SubscriptionId)?"Дождитесь обновления подписки":null;
        if(Blocked() is string reason){Hint(reason,true);return;}
        string note=node.SubscriptionId.Length>0?"Сервер подписки может вернуться после её обновления.":"Ключ будет удалён только из приложения на этом устройстве.";
        Confirm("Удалить сервер",$"Удалить «{U.WithoutFlag(node.Name)}» с этого устройства?\n\n{note}\nПодписка и ключ на сервере сохранятся.","Удалить",()=>{if(Blocked() is string current)throw new Exception(current);CancelPings();store.RemoveNode(id);RenderPage();Hint("Сервер удалён с устройства");return Task.CompletedTask;});
    }
}
