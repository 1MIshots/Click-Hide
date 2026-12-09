using System;
using System.Globalization;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
namespace ClickHide;
// One outline icon family shared with Android: 24-unit grid, 1.9 stroke, round caps and joins.
// Icons are drawn geometry, so they never depend on font symbols that render differently between PCs.
internal static partial class U
{
    private static string Gear()
    {
        StringBuilder path=new();
        for(int i=0;i<8;i++)
        {
            double a=i*Math.PI/4;double[] r={7.4,9.6,9.6,7.4};double[] d={-17,-8.5,8.5,17};
            for(int k=0;k<4;k++){double t=a+d[k]*Math.PI/180;path.Append(i==0&&k==0?"M":" L").Append((12+Math.Cos(t)*r[k]).ToString("0.##",CultureInfo.InvariantCulture)).Append(',').Append((12+Math.Sin(t)*r[k]).ToString("0.##",CultureInfo.InvariantCulture));}
        }
        return path.Append(" Z M15,12 A3,3 0 1 1 9,12 A3,3 0 1 1 15,12").ToString();
    }
    private static (string Stroke,string Fill) Shape(string name)=>name switch
    {
        "home"=>("M3.5,10.5 L12,3.8 L20.5,10.5 M5.5,9.2 L5.5,18.5 Q5.5,20.5 7.5,20.5 L16.5,20.5 Q18.5,20.5 18.5,18.5 L18.5,9.2 M9.8,20.5 L9.8,15 Q9.8,14 10.8,14 L13.2,14 Q14.2,14 14.2,15 L14.2,20.5",""),
        "settings"=>(Gear(),""),
        "refresh"=>("M18.5,15.75 A7.5,7.5 0 1 1 18.5,8.25 M19.9,5.1 L18.9,8.9 L15.1,7.9",""),
        "ping"=>("M3.5,17 A8.5,8.5 0 0 1 20.5,17 M12,16 L16.5,9","M12,14 A2,2 0 1 1 12,18 A2,2 0 1 1 12,14"),
        "more"=>("","M5,10.3 A1.7,1.7 0 1 1 5,13.7 A1.7,1.7 0 1 1 5,10.3 M12,10.3 A1.7,1.7 0 1 1 12,13.7 A1.7,1.7 0 1 1 12,10.3 M19,10.3 A1.7,1.7 0 1 1 19,13.7 A1.7,1.7 0 1 1 19,10.3"),
        "add"=>("M12,5 L12,19 M5,12 L19,12",""),
        "back"=>("M15,5 L8,12 L15,19",""),
        "chevron-down"=>("M6,9 L12,15 L18,9",""),
        "check"=>("M5,12.5 L10,17.5 L19,7.5",""),
        "scan"=>("M5.3,3.5 L8.7,3.5 Q10.5,3.5 10.5,5.3 L10.5,8.7 Q10.5,10.5 8.7,10.5 L5.3,10.5 Q3.5,10.5 3.5,8.7 L3.5,5.3 Q3.5,3.5 5.3,3.5 Z M15.3,3.5 L18.7,3.5 Q20.5,3.5 20.5,5.3 L20.5,8.7 Q20.5,10.5 18.7,10.5 L15.3,10.5 Q13.5,10.5 13.5,8.7 L13.5,5.3 Q13.5,3.5 15.3,3.5 Z M5.3,13.5 L8.7,13.5 Q10.5,13.5 10.5,15.3 L10.5,18.7 Q10.5,20.5 8.7,20.5 L5.3,20.5 Q3.5,20.5 3.5,18.7 L3.5,15.3 Q3.5,13.5 5.3,13.5 Z",
                 "M5.9,5.9 H8.1 V8.1 H5.9 Z M15.9,5.9 H18.1 V8.1 H15.9 Z M5.9,15.9 H8.1 V18.1 H5.9 Z M13.5,13.5 H16.5 V16.5 H13.5 Z M17.5,13.5 H20.5 V16.5 H17.5 Z M13.5,17.5 H16.5 V20.5 H13.5 Z M17.5,17.5 H20.5 V20.5 H17.5 Z"),
        "external"=>("M11,5 L7,5 Q4.5,5 4.5,7.5 L4.5,17 Q4.5,19.5 7,19.5 L16.5,19.5 Q19,19.5 19,17 L19,13 M14,4.5 L19.5,4.5 L19.5,10 M19.5,4.5 L11,13",""),
        "bug"=>("M8.5,9 Q8.5,6 12,6 Q15.5,6 15.5,9 L15.5,15 Q15.5,19.5 12,19.5 Q8.5,19.5 8.5,15 Z M12,10 L12,19.5 M8.5,12 L4.5,12 M15.5,12 L19.5,12 M8.6,8.5 L5.5,6 M15.4,8.5 L18.5,6 M8.6,16 L5.5,18.5 M15.4,16 L18.5,18.5 M10,6.3 L9,4 M14,6.3 L15,4",""),
        _=>("M12,3.5 A8.5,8.5 0 1 1 12,20.5 A8.5,8.5 0 1 1 12,3.5 M12,8 L12,13","M12,15.3 A1.1,1.1 0 1 1 12,17.5 A1.1,1.1 0 1 1 12,15.3")
    };
    /// <summary>Drawn icon on a fixed 24×24 frame, so every icon lines up the same way at any size.</summary>
    public static Image Icon(string name,Brush color,double size=16)
    {
        var (stroke,fill)=Shape(name);DrawingGroup drawing=new();
        drawing.Children.Add(new GeometryDrawing(Brushes.Transparent,null,new RectangleGeometry(new Rect(0,0,24,24))));
        if(stroke.Length>0){Pen pen=new(color,1.9){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round,LineJoin=PenLineJoin.Round};drawing.Children.Add(new GeometryDrawing(null,pen,Geometry.Parse(stroke)));}
        if(fill.Length>0)drawing.Children.Add(new GeometryDrawing(color,null,Geometry.Parse(fill)));
        drawing.Freeze();return new Image{Source=new DrawingImage(drawing),Width=size,Height=size,VerticalAlignment=VerticalAlignment.Center,SnapsToDevicePixels=true};
    }
    /// <summary>Icon and text side by side with an even gap, centred on the same line.</summary>
    public static StackPanel IconLabel(string icon,string label,Brush color,double size=16,double fontSize=13,bool bold=false)
    {
        StackPanel row=new(){Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};Image image=Icon(icon,color,size);image.Margin=new(0,0,8,0);row.Children.Add(image);
        TextBlock text=Text(label,fontSize,color,bold);text.TextWrapping=TextWrapping.NoWrap;row.Children.Add(text);return row;
    }
    /// <summary>Clips content to the rounded inside of its card, so rows never poke past the corners.</summary>
    public static void RoundClip(FrameworkElement content,double radius)
    {
        void Update(){content.Clip=new RectangleGeometry(new Rect(0,0,content.ActualWidth,content.ActualHeight),radius,radius);}
        content.SizeChanged+=(_,_)=>Update();
    }
    /// <summary>Menu-button content: label followed by a drawn chevron, both on one centre line.</summary>
    public static StackPanel Dropdown(string label,Brush color,double fontSize=11.5)
    {
        StackPanel row=new(){Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};TextBlock text=Text(label,fontSize,color);text.TextWrapping=TextWrapping.NoWrap;text.TextTrimming=TextTrimming.CharacterEllipsis;row.Children.Add(text);
        Image chevron=Icon("chevron-down",color,12);chevron.Margin=new(6,1,0,0);row.Children.Add(chevron);return row;
    }
    /// <summary>Header button that returns to the previous page: drawn back arrow and a short label.</summary>
    public static Button Back(string label,Action action,Palette p){Button b=Button(label,action,p);b.Content=IconLabel("back",label,p.Text,14);b.Padding=new(10,7,14,7);System.Windows.Automation.AutomationProperties.SetName(b,label);return b;}
    /// <summary>Square icon-only button with the same corner radius as the rest of the controls.</summary>
    public static Button IconButton(string icon,string description,Action action,Palette p,double size=32)
    {
        Button b=Button("",action,p);b.Content=Icon(icon,p.Text,size>=32?17:15);b.Width=size;b.Height=size;b.MinHeight=size;b.Padding=new(0);b.Margin=new(6,0,0,0);b.ToolTip=description;
        System.Windows.Automation.AutomationProperties.SetName(b,description);return b;
    }
}
