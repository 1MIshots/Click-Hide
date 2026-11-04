using System.Windows.Controls;
using System.Windows.Media;
namespace ClickHide;
internal static partial class U
{
    public static Image PingIcon(Brush color)
    {
        DrawingGroup drawing=new();using(var dc=drawing.Open())
        {
            Pen pen=new(color,2){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round};
            PathGeometry arc=new();PathFigure f=new(){StartPoint=new(3,17)};f.Segments.Add(new ArcSegment(new(21,17),new(10,10),0,false,SweepDirection.Clockwise,true));arc.Figures.Add(f);dc.DrawGeometry(null,pen,arc);dc.DrawLine(pen,new(12,16),new(17,8));dc.DrawEllipse(color,null,new(12,16),2,2);
        }
        drawing.Freeze();return new Image{Width=24,Height=24,Source=new DrawingImage(drawing)};
    }
}
