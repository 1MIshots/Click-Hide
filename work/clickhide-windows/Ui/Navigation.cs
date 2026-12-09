using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;

namespace ClickHide;
internal sealed partial class MainWindow
{
    private sealed class DetailEntry
    {
        public required object Key;public required UIElement[] Previous;
    }
    private readonly List<DetailEntry> details=new();
    private bool pageDirty;
    internal int DetailCount=>details.Count;
    internal void OpenDetail(object key,FrameworkElement view)
    {
        if(closed)return;
        UIElement[] previous=pageHost.Children.Cast<UIElement>().ToArray();
        pageHost.Children.Clear();details.Add(new(){Key=key,Previous=previous});
        pageHost.Children.Add(view);Motion.Arrive(view,28,0);UpdateTicker();
    }
    internal void CloseDetail(object key)
    {
        int index=details.FindIndex(d=>ReferenceEquals(d.Key,key));if(index<0)return;
        DetailEntry item=details[index];
        if(index<details.Count-1){details[index+1].Previous=item.Previous;details.RemoveAt(index);return;}
        details.RemoveAt(index);pageHost.Children.Clear();
        if(details.Count==0&&pageDirty){pageDirty=false;RenderPage();foreach(UIElement element in pageHost.Children)Motion.Arrive(element,-18,0);}
        else foreach(UIElement element in item.Previous){pageHost.Children.Add(element);Motion.Arrive(element,-18,0);}
        UpdateTicker();
    }
    private void Confirm(string title,string description,string button,Func<Task> action)
    {
        Sheet sheet=new(this,p,title);sheet.Paragraph(description);Button? commit=null;
        commit=sheet.Primary(button,()=>Perform(async()=>{commit!.IsEnabled=false;try{await action();sheet.Close();}finally{commit.IsEnabled=true;}}));
        sheet.Body.Children.Add(U.Button("Отмена",sheet.Close,p));sheet.ShowDialog();
    }
    private void DetailKeys(object sender,KeyEventArgs e)
    {
        if(details.Count>0&&(e.Key==Key.Escape||e.SystemKey==Key.Left&&Keyboard.Modifiers==ModifierKeys.Alt)){CloseDetail(details[^1].Key);e.Handled=true;}
    }
}
