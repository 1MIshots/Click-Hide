using System;
using System.Windows;
using System.Text;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Markup;

namespace ClickHide;
internal sealed class Palette
{
    public Brush Bg,Card,Field,Border,Text,Muted,Accent,Selected;public bool Light;
    public Palette(Preferences p){Light=p.Theme=="light"||p.Theme=="system"&&(int?)(Microsoft.Win32.Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize","AppsUseLightTheme",0))==1;Bg=U.Brush(Light?"#F0F3F8":p.Theme=="amoled"?"#000000":p.Theme=="forest"?"#0A1610":"#0E1422");Card=U.Brush(Light?"#FFFFFF":p.Theme=="forest"?"#14271E":"#1B2435");Field=U.Brush(Light?"#E8EDF5":"#141C2B");Border=U.Brush(Light?"#B7C3D4":"#43516A");Text=U.Brush(Light?"#182337":"#F1F5FB");Muted=U.Brush(Light?"#63718A":"#9AA9C0");Accent=U.Brush(p.Accent);Color c=((SolidColorBrush)Accent).Color;Selected=new SolidColorBrush(Color.FromArgb(Light?(byte)35:(byte)45,c.R,c.G,c.B));}
    public void Install(FrameworkElement root){root.Resources["CH.Card"]=Card;root.Resources["CH.Field"]=Field;root.Resources["CH.Border"]=Border;root.Resources["CH.Text"]=Text;root.Resources["CH.Muted"]=Muted;root.Resources["CH.Accent"]=Accent;root.Resources["CH.Selected"]=Selected;string styles="""
<ResourceDictionary xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml">
 <Style TargetType="Button"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="BorderThickness" Value="1"/><Setter Property="Padding" Value="12,8"/><Setter Property="FontSize" Value="13"/><Setter Property="Cursor" Value="Hand"/><Setter Property="HorizontalContentAlignment" Value="Center"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="Button"><Border x:Name="surface" Background="{TemplateBinding Background}" BorderBrush="{TemplateBinding BorderBrush}" BorderThickness="{TemplateBinding BorderThickness}" CornerRadius="12" Padding="{TemplateBinding Padding}"><ContentPresenter TextElement.Foreground="{TemplateBinding Foreground}" RecognizesAccessKey="True" HorizontalAlignment="{TemplateBinding HorizontalContentAlignment}" VerticalAlignment="Center"/></Border><ControlTemplate.Triggers><Trigger Property="IsMouseOver" Value="True"><Setter TargetName="surface" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/></Trigger><Trigger Property="IsPressed" Value="True"><Setter TargetName="surface" Property="Opacity" Value="0.75"/></Trigger><Trigger Property="IsEnabled" Value="False"><Setter TargetName="surface" Property="Opacity" Value="0.45"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="TextBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="BorderThickness" Value="1"/><Setter Property="Padding" Value="10,8"/><Setter Property="FontSize" Value="13"/><Setter Property="CaretBrush" Value="{DynamicResource CH.Accent}"/></Style>
 <Style TargetType="PasswordBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="Padding" Value="10,8"/><Setter Property="FontSize" Value="13"/></Style>
 <Style TargetType="CheckBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="FontSize" Value="13"/><Setter Property="VerticalContentAlignment" Value="Center"/><Setter Property="Cursor" Value="Hand"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="CheckBox"><Border x:Name="track" Width="40" Height="22" CornerRadius="11" Background="{DynamicResource CH.Border}" BorderBrush="{DynamicResource CH.Border}" BorderThickness="1"><Ellipse x:Name="knob" Width="16" Height="16" Margin="2" HorizontalAlignment="Left" Fill="{DynamicResource CH.Text}"/></Border><ControlTemplate.Triggers><Trigger Property="IsChecked" Value="True"><Setter TargetName="track" Property="Background" Value="{DynamicResource CH.Accent}"/><Setter TargetName="track" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/><Setter TargetName="knob" Property="HorizontalAlignment" Value="Right"/><Setter TargetName="knob" Property="Fill" Value="#101822"/></Trigger><Trigger Property="IsEnabled" Value="False"><Setter TargetName="track" Property="Opacity" Value="0.4"/></Trigger><Trigger Property="IsKeyboardFocused" Value="True"><Setter TargetName="track" Property="BorderThickness" Value="2"/><Setter TargetName="track" Property="BorderBrush" Value="{DynamicResource CH.Text}"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="ListBoxItem"><Setter Property="Padding" Value="10,7"/><Setter Property="Margin" Value="0"/><Setter Property="HorizontalContentAlignment" Value="Stretch"/><Setter Property="Background" Value="{DynamicResource CH.Card}"/><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="ListBoxItem"><Border x:Name="row" Padding="{TemplateBinding Padding}" Background="{TemplateBinding Background}" BorderThickness="0,0,0,1" BorderBrush="{DynamicResource CH.Border}"><ContentPresenter/></Border><ControlTemplate.Triggers><Trigger Property="IsSelected" Value="True"><Setter TargetName="row" Property="Background" Value="{DynamicResource CH.Selected}"/><Setter TargetName="row" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/><Setter TargetName="row" Property="BorderThickness" Value="3,0,1,1"/></Trigger><Trigger Property="IsMouseOver" Value="True"><Setter TargetName="row" Property="Background" Value="{DynamicResource CH.Selected}"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>

 <Style TargetType="ScrollBar"><Setter Property="Width" Value="12"/><Setter Property="Background" Value="Transparent"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="ScrollBar"><Grid Background="Transparent"><Track x:Name="PART_Track" IsDirectionReversed="True" Orientation="{TemplateBinding Orientation}"><Track.DecreaseRepeatButton><RepeatButton Command="ScrollBar.PageUpCommand" Opacity="0" Focusable="False"/></Track.DecreaseRepeatButton><Track.Thumb><Thumb><Thumb.Template><ControlTemplate TargetType="Thumb"><Border Background="{DynamicResource CH.Border}" CornerRadius="5" Margin="3,0"/></ControlTemplate></Thumb.Template></Thumb></Track.Thumb><Track.IncreaseRepeatButton><RepeatButton Command="ScrollBar.PageDownCommand" Opacity="0" Focusable="False"/></Track.IncreaseRepeatButton></Track></Grid></ControlTemplate></Setter.Value></Setter></Style>
</ResourceDictionary>
""";root.Resources.MergedDictionaries.Add((ResourceDictionary)XamlReader.Parse(styles));}
}
internal static partial class U
{
    private static readonly System.Text.RegularExpressions.Regex FlagPattern=new(@"(?:\uD83C[\uDDE6-\uDDFF]){2}");
    public static string WithoutFlag(string text)=>Flag(text)==null?text:FlagPattern.Replace(text,"").Trim();
    public static ImageSource? Flag(string name)
    {
        var match=FlagPattern.Match(name);if(!match.Success)return null;
        string code="";foreach(var rune in match.Value.EnumerateRunes())code+=(char)('A'+rune.Value-0x1F1E6);
        string[]? colors=code switch{"DE"=>new[]{"#151515","#D93935","#F5CE3E"},"NL"=>new[]{"#D54242","#FFFFFF","#285CB5"},"RU"=>new[]{"#FFFFFF","#285CB5","#D54242"},"FR"=>new[]{"#285CB5","#FFFFFF","#D54242"},"AT"=>new[]{"#D54242","#FFFFFF","#D54242"},_=>null};
        if(colors==null)return null;
        DrawingGroup drawing=new();for(int i=0;i<3;i++)drawing.Children.Add(new GeometryDrawing(Brush(colors[i]),null,new RectangleGeometry(code=="FR"?new Rect(i*8,0,8,17):new Rect(0,i*17.0/3,24,17.0/3))));drawing.Freeze();DrawingImage image=new(drawing);image.Freeze();return image;
    }
    public static Brush Brush(string color)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(color));
    public static TextBlock Text(string value,double size,Brush color,bool bold=false)=>new(){Text=value,FontSize=size,Foreground=color,FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,TextWrapping=TextWrapping.Wrap,VerticalAlignment=VerticalAlignment.Center};
    public static StackPanel Stack(params UIElement[] elements){StackPanel p=new();foreach(var e in elements)p.Children.Add(e);return p;}
    public static Border Card(Palette p,UIElement content,int padding=14)=>new(){Background=p.Card,BorderBrush=p.Border,BorderThickness=new Thickness(1),CornerRadius=new CornerRadius(12),Padding=new Thickness(padding),Child=content,Margin=new Thickness(0,0,0,10)};
    public static Button Button(string label,Action action,Palette p,bool primary=false){Button b=new(){Content=label,Margin=new Thickness(0,4,0,4),MinHeight=34};if(primary){b.Background=p.Accent;b.Foreground=Brush("#081A19");b.BorderBrush=p.Accent;b.FontWeight=FontWeights.SemiBold;}b.Click+=(_,_)=>action();return b;}
    public static ScrollViewer Scroll(UIElement child)=>new(){Content=child,VerticalScrollBarVisibility=ScrollBarVisibility.Auto,HorizontalScrollBarVisibility=ScrollBarVisibility.Disabled};
    public static Image Logo(double size)=>new(){Source=new BitmapImage(new Uri("pack://application:,,,/ClickHide;component/Assets/logo.png")),Width=size,Height=size,Margin=new Thickness(0,0,12,0)};
    public static TextBox Field(string value,bool multiline=false)=>new(){Text=value,AcceptsReturn=multiline,TextWrapping=multiline?TextWrapping.Wrap:TextWrapping.NoWrap,MinHeight=multiline?90:34,Margin=new Thickness(0,7,0,12),VerticalScrollBarVisibility=multiline?ScrollBarVisibility.Auto:ScrollBarVisibility.Hidden};
    public static Grid Pair(UIElement left,UIElement right){Grid g=new();g.ColumnDefinitions.Add(new(){Width=new GridLength(1,GridUnitType.Star)});g.ColumnDefinitions.Add(new(){Width=GridLength.Auto});g.Children.Add(left);Grid.SetColumn(right,1);g.Children.Add(right);return g;}
    public static void Gap(Panel panel,int height=12)=>panel.Children.Add(new Border{Height=height});
}
// Detail pages live in the main navigation host, not separate modal windows.
internal sealed class Sheet
{
    public StackPanel Body{get;}=new();private StackPanel Footer{get;}=new();
    private readonly Palette colors;private readonly MainWindow owner;private readonly Grid view;
    private readonly TextBlock error;
    public Sheet(Window owner,Palette p,string title,string subtitle="")
    {
        this.owner=(MainWindow)owner;colors=p;
        view=new(){Background=p.Bg};view.RowDefinitions.Add(new(){Height=GridLength.Auto});view.RowDefinitions.Add(new(){Height=new GridLength(1,GridUnitType.Star)});view.RowDefinitions.Add(new(){Height=GridLength.Auto});
        StackPanel header=U.Stack(U.Pair(U.Text(title,22,p.Text,true),U.Button("← Назад",Close,p)));
        if(subtitle.Length>0){U.Gap(header,10);header.Children.Add(U.Text(subtitle,13,p.Muted));}
        error=U.Text("",13,U.Brush("#ECA68E"));error.Visibility=Visibility.Collapsed;header.Children.Add(error);header.Margin=new Thickness(0,0,0,18);view.Children.Add(header);
        ScrollViewer scroll=U.Scroll(Body);Grid.SetRow(scroll,1);view.Children.Add(scroll);Grid.SetRow(Footer,2);view.Children.Add(Footer);
    }
    public void ShowDialog()=>owner.OpenDetail(this,view);
    public void Close()=>owner.CloseDetail(this);
    public void Error(string value){error.Text=value;error.Visibility=Visibility.Visible;}
    public void Paragraph(string text){Body.Children.Add(U.Text(text,13,colors.Muted));U.Gap(Body);}
    public Button Primary(string title,Action action){Button b=U.Button(title,action,colors,true);b.Margin=new Thickness(0,18,0,0);Footer.Children.Add(b);return b;}
}
