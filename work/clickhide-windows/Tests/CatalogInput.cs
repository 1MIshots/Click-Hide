using System;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Threading;
using ClickHide;
internal static partial class Tests
{
    sealed class CatalogTouch:System.Windows.Input.TouchDevice
    {
        readonly Window root;Point point;System.Windows.Input.TouchAction action;
        public CatalogTouch(Window root,int id):base(id){this.root=root;SetActiveSource(PresentationSource.FromVisual(root));}
        public override System.Windows.Input.TouchPoint GetTouchPoint(IInputElement? relativeTo){Point position=relativeTo is UIElement target?root.TranslatePoint(point,target):point;return new(this,position,new Rect(position,new Size(1,1)),action);}
        public override System.Windows.Input.TouchPointCollection GetIntermediateTouchPoints(IInputElement? relativeTo)=>new(){GetTouchPoint(relativeTo)};
        public void Down(Point at){point=at;action=System.Windows.Input.TouchAction.Down;Activate();ReportDown();}
        public void Move(Point at){point=at;action=System.Windows.Input.TouchAction.Move;ReportMove();}
        public void Up(Point at){point=at;action=System.Windows.Input.TouchAction.Up;ReportUp();Deactivate();}
    }
    [StructLayout(LayoutKind.Sequential)]struct CatalogPoint{public int X,Y;}
    [DllImport("user32.dll")]static extern bool GetCursorPos(out CatalogPoint point);
    [DllImport("user32.dll")]static extern bool SetCursorPos(int x,int y);
    [DllImport("user32.dll")]static extern void mouse_event(uint flags,uint dx,uint dy,uint data,UIntPtr info);
    static void CatalogPump(){System.Threading.Thread.Sleep(30);DispatcherFrame frame=new();Dispatcher.CurrentDispatcher.BeginInvoke(DispatcherPriority.ApplicationIdle,new Action(()=>frame.Continue=false));Dispatcher.PushFrame(frame);}
    static void RoutedCatalogInput(MainWindow window,Store store)
    {
        // The visible window contains synthetic fixtures only. Restore its position and cursor.
        GetCursorPos(out CatalogPoint cursor);double left=window.Left,top=window.Top;bool topmost=window.Topmost;string selected=store.State.Selected;
        try
        {
            window.Left=20;window.Top=20;window.Topmost=true;window.UpdateLayout();window.Activate();CatalogPump();CatalogPump();ListBox list=Visuals(window).OfType<ListBox>().Single();var scroll=Visuals(list).OfType<ScrollViewer>().Single();scroll.ScrollToTop();CatalogPump();NodeRow target=(NodeRow)list.Items[1];var row=(ListBoxItem)list.ItemContainerGenerator.ContainerFromIndex(1);Point start=row.PointToScreen(new Point(Math.Min(130,row.ActualWidth/2),row.ActualHeight/2));
            if(Environment.GetEnvironmentVariable("CLICKHIDE_NATIVE_INPUT_QA")=="1")
            {
            int downs=0,ups=0,moves=0;list.AddHandler(System.Windows.Input.Mouse.PreviewMouseDownEvent,new System.Windows.Input.MouseButtonEventHandler((_,e)=>{downs++;Console.WriteLine("INPUT down "+e.GetPosition(list)+" source="+e.OriginalSource?.GetType().Name+" handled="+e.Handled);}),true);list.AddHandler(System.Windows.Input.Mouse.PreviewMouseUpEvent,new System.Windows.Input.MouseButtonEventHandler((_,e)=>{ups++;Console.WriteLine("INPUT up "+e.GetPosition(list)+" capture="+list.IsMouseCaptured+" handled="+e.Handled);}),true);list.AddHandler(System.Windows.Input.Mouse.PreviewMouseMoveEvent,new System.Windows.Input.MouseEventHandler((_,e)=>moves++),true);
            foreach(int dx in new[]{70,-70})
            {
                SetCursorPos((int)start.X,(int)start.Y);CatalogPump();mouse_event(0x0002,0,0,0,UIntPtr.Zero);CatalogPump();Check(store.State.Selected==selected,"Native mouse down defers row selection until click or swipe intent");SetCursorPos((int)start.X+dx,(int)start.Y);CatalogPump();mouse_event(0x0004,0,0,0,UIntPtr.Zero);CatalogPump();Console.WriteLine("INPUT state down="+downs+" up="+ups+" moves="+moves+" action="+target.RevealAction+" selected="+(store.State.Selected==selected));Check(target.RevealAction==(dx>0?"ping":"delete")&&store.State.Selected==selected,"Native routed mouse drag reveals "+(dx>0?"ping":"delete")+" without activating server");
            }
            SetCursorPos((int)start.X,(int)start.Y);CatalogPump();mouse_event(0x0002,0,0,0,UIntPtr.Zero);CatalogPump();mouse_event(0x0004,0,0,0,UIntPtr.Zero);CatalogPump();Check(store.State.Selected==target.Model.Id,"Native short click still selects target after gesture handling");
            }
            store.State.Selected=selected;typeof(MainWindow).GetMethod("UpdateCatalog",System.Reflection.BindingFlags.Instance|System.Reflection.BindingFlags.NonPublic)!.Invoke(window,null);window.UpdateLayout();Point touchAt=row.TranslatePoint(new Point(130,row.ActualHeight/2),window);
            foreach(int dx in new[]{70,-70}){CatalogTouch touch=new(window,dx>0?9401:9402);touch.Down(touchAt);CatalogPump();touch.Move(new Point(touchAt.X+dx,touchAt.Y));CatalogPump();touch.Up(new Point(touchAt.X+dx,touchAt.Y));CatalogPump();Check(target.RevealAction==(dx>0?"ping":"delete")&&store.State.Selected==selected,"Routed synthetic touch reveals "+(dx>0?"ping":"delete")+" without selecting row");}
        }
        finally
        {
            mouse_event(0x0004,0,0,0,UIntPtr.Zero);SetCursorPos(cursor.X,cursor.Y);window.Left=left;window.Top=top;window.Topmost=topmost;store.State.Selected=selected;typeof(MainWindow).GetMethod("UpdateCatalog",System.Reflection.BindingFlags.Instance|System.Reflection.BindingFlags.NonPublic)!.Invoke(window,null);window.UpdateLayout();
        }
    }
}
