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
    private ListBoxItem? GestureItem(DependencyObject? item){for(;item!=null;item=CatalogParent(item))if(item is ListBoxItem container)return container;return null;}
    private const double SwipeTravel=56;
    /// <summary>While dragging sideways the row follows the pointer, with resistance past the reveal distance.</summary>
    private static void FollowSwipe(ListBoxItem? item,double dx,double dy){if(item==null||!Motion.Enabled||Math.Abs(dx)<4||Math.Abs(dx)<=Math.Abs(dy))return;TranslateTransform shift=Motion.Translate(item);shift.BeginAnimation(TranslateTransform.XProperty,null);shift.X=Motion.Rubber(dx,SwipeTravel);}
    /// <summary>On release the row springs home and the revealed action slides into place.</summary>
    private void SettleSwipe(ListBoxItem? item,string id)
    {
        if(item==null)return;Motion.Settle(item);
        NodeRow? row=rows.FirstOrDefault(r=>r.Model.Id==id);if(row==null||row.RevealAction.Length==0||!Motion.Enabled)return;
        Dispatcher.BeginInvoke(()=>{Button? action=SwipeButton(item);if(action!=null&&action.Visibility==Visibility.Visible)Motion.Arrive(action,row.RevealAction=="delete"?-14:14,0);},System.Windows.Threading.DispatcherPriority.Loaded);
    }
    private static Button? SwipeButton(DependencyObject root){for(int i=0;i<VisualTreeHelper.GetChildrenCount(root);i++){DependencyObject child=VisualTreeHelper.GetChild(root,i);if(child is Button b&&b.CommandParameter?.ToString()=="swipe")return b;Button? nested=SwipeButton(child);if(nested!=null)return nested;}return null;}
    private void CompleteServerGesture(string id,double dx,double dy,bool activate=false)
    {
        NodeRow? row=rows.FirstOrDefault(r=>r.Model.Id==id);if(row==null)return;string action=ServerGesture.Resolve(dx,dy);
        foreach(NodeRow other in rows)other.RevealAction=ReferenceEquals(other,row)?action:"";
        if(action.Length==0&&activate&&Math.Abs(dx)<8&&Math.Abs(dy)<8){servers!.SelectedItem=row;}
    }
    private void AttachServerGestures()
    {
        ListBox list=servers!;string dragId="";ListBoxItem? dragItem=null,touchItem=null;Point start=new();double originalScroll=0;int clicks=1;
        list.PreviewMouseLeftButtonDown+=(_,e)=>{if(IsCatalogAction(e.OriginalSource as DependencyObject))return;NodeRow? row=GestureRow(e.OriginalSource as DependencyObject);if(row==null)return;dragId=row.Model.Id;dragItem=GestureItem(e.OriginalSource as DependencyObject);start=e.GetPosition(list);originalScroll=FindVisual<ScrollViewer>(list)?.VerticalOffset??0;clicks=e.ClickCount;list.CaptureMouse();e.Handled=true;};
        list.PreviewMouseMove+=(_,e)=>{if(dragId.Length==0)return;if(e.LeftButton!=MouseButtonState.Pressed){dragId="";list.ReleaseMouseCapture();return;}Point now=e.GetPosition(list);double dx=now.X-start.X,dy=now.Y-start.Y;if(Math.Abs(dy)>Math.Abs(dx)&&Math.Abs(dy)>12)FindVisual<ScrollViewer>(list)?.ScrollToVerticalOffset(originalScroll-dy/48);FollowSwipe(dragItem,dx,dy);e.Handled=true;};
        list.PreviewMouseLeftButtonUp+=(_,e)=>{if(dragId.Length==0)return;Point end=e.GetPosition(list);string id=dragId;dragId="";ListBoxItem? item=dragItem;dragItem=null;list.ReleaseMouseCapture();double dx=end.X-start.X,dy=end.Y-start.Y;CompleteServerGesture(id,dx,dy,true);SettleSwipe(item,id);if(clicks==2&&Math.Abs(dx)<8&&Math.Abs(dy)<8&&!vpn.Busy)Perform(ConnectSelected);e.Handled=true;};
        list.LostMouseCapture+=(_,_)=>{dragId="";if(dragItem!=null){Motion.Settle(dragItem);dragItem=null;}};
        int touchId=-1;string touchRow="";Point touchStart=new();double touchScroll=0;
        list.PreviewTouchDown+=(_,e)=>{if(IsCatalogAction(e.OriginalSource as DependencyObject))return;NodeRow? row=GestureRow(e.OriginalSource as DependencyObject);if(row==null||touchId>=0)return;touchId=e.TouchDevice.Id;touchRow=row.Model.Id;touchItem=GestureItem(e.OriginalSource as DependencyObject);touchStart=e.GetTouchPoint(list).Position;touchScroll=FindVisual<ScrollViewer>(list)?.VerticalOffset??0;e.TouchDevice.Capture(list);e.Handled=true;};
        list.PreviewTouchMove+=(_,e)=>{if(e.TouchDevice.Id!=touchId)return;Point at=e.GetTouchPoint(list).Position;double dx=at.X-touchStart.X,dy=at.Y-touchStart.Y;if(Math.Abs(dy)>Math.Abs(dx)&&Math.Abs(dy)>12)FindVisual<ScrollViewer>(list)?.ScrollToVerticalOffset(touchScroll-dy/48);FollowSwipe(touchItem,dx,dy);e.Handled=true;};
        list.PreviewTouchUp+=(_,e)=>{if(e.TouchDevice.Id!=touchId)return;Point at=e.GetTouchPoint(list).Position;string id=touchRow;touchId=-1;touchRow="";ListBoxItem? touched=touchItem;touchItem=null;e.TouchDevice.Capture(null);CompleteServerGesture(id,at.X-touchStart.X,at.Y-touchStart.Y,true);SettleSwipe(touched,id);e.Handled=true;};
        list.LostTouchCapture+=(_,e)=>{if(e.TouchDevice.Id==touchId){touchId=-1;touchRow="";if(touchItem!=null){Motion.Settle(touchItem);touchItem=null;}}};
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
