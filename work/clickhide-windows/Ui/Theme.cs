using System;
using System.Linq;
using System.Windows;
using System.Text;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Markup;

namespace ClickHide;
internal sealed class Palette
{
    public static readonly string[] Themes={"dark","light","amoled","forest","system","midnight","graphite","warm","contrast"};
    public Brush Bg,Card,Field,Border,Text,Muted,Accent,Selected;public bool Light;public double Radius;public string ButtonStyle;public bool ReduceMotion;
    public Palette(Preferences p)
    {
        Light=p.Theme=="light"||p.Theme=="warm"||p.Theme=="system"&&(int?)(Microsoft.Win32.Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize","AppsUseLightTheme",0))==1;
        // Background, card, field, border, text, muted.
        string[] n=p.Theme switch{
            "amoled"=>new[]{"#000000","#1B2435","#141C2B","#43516A","#F1F5FB","#9AA9C0"},
            "forest"=>new[]{"#0A1610","#14271E","#141C2B","#43516A","#F1F5FB","#9AA9C0"},
            "midnight"=>new[]{"#070B1D","#111836","#0C1330","#323D6B","#EEF1FF","#9AA3C7"},
            "graphite"=>new[]{"#151515","#212121","#1B1B1B","#444444","#F2F2F2","#A6A6A6"},
            "warm"=>new[]{"#F5EEE3","#FFFAF2","#F1E8DA","#CDBBA2","#2B2118","#76634E"},
            "contrast"=>new[]{"#000000","#0D0D0D","#000000","#9A9A9A","#FFFFFF","#DEDEDE"},
            _=>Light?new[]{"#F0F3F8","#FFFFFF","#E8EDF5","#B7C3D4","#182337","#63718A"}:new[]{"#0E1422","#1B2435","#141C2B","#43516A","#F1F5FB","#9AA9C0"}};
        Bg=U.Brush(n[0]);Card=U.Brush(n[1]);Field=U.Brush(n[2]);Border=U.Brush(n[3]);Text=U.Brush(n[4]);Muted=U.Brush(n[5]);
        Color accent=(Color)ColorConverter.ConvertFromString(p.Accent);bool tuned=!Presets.Any(c=>string.Equals(c.Hex,p.Accent,StringComparison.OrdinalIgnoreCase));
        if(p.SystemAccent&&WindowsAccent() is Color system){accent=system;tuned=true;}
        if(tuned||p.Theme=="contrast")accent=Light?Deepen(accent,.32):Lift(accent,p.Theme=="contrast"?.55:.38);
        Accent=new SolidColorBrush(accent);Color c=accent;Selected=new SolidColorBrush(Color.FromArgb(Light?(byte)35:(byte)45,c.R,c.G,c.B));
        Radius=p.CornerRadius/20.0;ButtonStyle=p.ButtonStyle;ReduceMotion=p.ReduceMotion;
    }
    public static readonly (string Hex,string Name)[] Presets={("#39DFC0","Мята"),("#77A9FF","Синий"),("#B79AFF","Лиловый"),("#F39FBE","Розовый"),("#E5C46C","Золотой"),("#A4D75E","Лайм"),("#62C8D8","Бирюза"),("#F1A46B","Персик")};
    public static readonly (string Value,string Label)[] ThemeNames={("dark","Тёмная"),("light","Светлая"),("amoled","Чёрная"),("forest","Лесная"),("midnight","Полночь"),("graphite","Графит"),("warm","Тёплая"),("contrast","Контраст"),("system","Как в Windows")};
    /// <summary>Windows personalisation accent (Settings → Personalisation → Colours), stored by DWM as ABGR.</summary>
    public static Color? WindowsAccent()
    {
        try{if(Microsoft.Win32.Registry.GetValue(@"HKEY_CURRENT_USER\Software\Microsoft\Windows\DWM","AccentColor",null) is int abgr){uint v=unchecked((uint)abgr);return Color.FromRgb((byte)(v&0xFF),(byte)((v>>8)&0xFF),(byte)((v>>16)&0xFF));}}catch(Exception){}
        return null;
    }
    public double R(double radius)=>Math.Round(radius*Radius,1);
    public static double Luminance(Color c)=>(.2126*c.R+.7152*c.G+.0722*c.B)/255;
    public static Color Mix(Color a,Color b,double t)=>Color.FromRgb((byte)Math.Round(a.R*(1-t)+b.R*t),(byte)Math.Round(a.G*(1-t)+b.G*t),(byte)Math.Round(a.B*(1-t)+b.B*t));
    /// <summary>Brightens a colour until it reads well on a dark background.</summary>
    public static Color Lift(Color c,double min){for(int i=0;i<10&&Luminance(c)<min;i++)c=Mix(c,Colors.White,.12);return c;}
    /// <summary>Darkens a colour until it reads well on a light background.</summary>
    public static Color Deepen(Color c,double max){for(int i=0;i<10&&Luminance(c)>max;i++)c=Mix(c,Colors.Black,.12);return c;}
    /// <summary>Applies the chosen idle style to the main connect button: solid, gradient or outline.</summary>
    public void StyleConnect(Button b)
    {
        Color c=((SolidColorBrush)Accent).Color;
        if(ButtonStyle=="outline"){b.Background=Card;b.Foreground=Accent;b.BorderBrush=Accent;b.BorderThickness=new Thickness(2);}
        else if(ButtonStyle=="gradient"){b.Background=new LinearGradientBrush(c,Mix(c,Light?Colors.Black:Colors.White,.18),new Point(0,0),new Point(1,1));b.Foreground=U.Brush("#081A19");b.BorderBrush=Accent;b.BorderThickness=new Thickness(1);}
        else{b.Background=Accent;b.Foreground=U.Brush("#081A19");b.BorderBrush=Accent;}
    }
    public void Install(FrameworkElement root){root.Resources["CH.Card"]=Card;root.Resources["CH.Field"]=Field;root.Resources["CH.Border"]=Border;root.Resources["CH.Text"]=Text;root.Resources["CH.Muted"]=Muted;root.Resources["CH.Accent"]=Accent;root.Resources["CH.Selected"]=Selected;string styles="""
<ResourceDictionary xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation" xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml">
 <Style TargetType="Button"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="BorderThickness" Value="1"/><Setter Property="Padding" Value="12,8"/><Setter Property="FontSize" Value="13"/><Setter Property="Cursor" Value="Hand"/><Setter Property="HorizontalContentAlignment" Value="Center"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="Button"><Border x:Name="surface" RenderTransformOrigin="0.5,0.5" Background="{TemplateBinding Background}" BorderBrush="{TemplateBinding BorderBrush}" BorderThickness="{TemplateBinding BorderThickness}" CornerRadius="12" Padding="{TemplateBinding Padding}"><Border.RenderTransform><ScaleTransform/></Border.RenderTransform><ContentPresenter TextElement.Foreground="{TemplateBinding Foreground}" RecognizesAccessKey="True" HorizontalAlignment="{TemplateBinding HorizontalContentAlignment}" VerticalAlignment="Center"/></Border><ControlTemplate.Triggers><Trigger Property="IsMouseOver" Value="True"><Setter TargetName="surface" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/></Trigger><Trigger Property="IsPressed" Value="True"><Setter TargetName="surface" Property="Opacity" Value="0.9"/><Trigger.EnterActions><BeginStoryboard><Storyboard><DoubleAnimation Storyboard.TargetName="surface" Storyboard.TargetProperty="(UIElement.RenderTransform).(ScaleTransform.ScaleX)" To="0.96" Duration="0:0:0.09"><DoubleAnimation.EasingFunction><CubicEase EasingMode="EaseOut"/></DoubleAnimation.EasingFunction></DoubleAnimation><DoubleAnimation Storyboard.TargetName="surface" Storyboard.TargetProperty="(UIElement.RenderTransform).(ScaleTransform.ScaleY)" To="0.96" Duration="0:0:0.09"><DoubleAnimation.EasingFunction><CubicEase EasingMode="EaseOut"/></DoubleAnimation.EasingFunction></DoubleAnimation></Storyboard></BeginStoryboard></Trigger.EnterActions><Trigger.ExitActions><BeginStoryboard><Storyboard><DoubleAnimation Storyboard.TargetName="surface" Storyboard.TargetProperty="(UIElement.RenderTransform).(ScaleTransform.ScaleX)" To="1" Duration="0:0:0.28"><DoubleAnimation.EasingFunction><BackEase Amplitude="0.4" EasingMode="EaseOut"/></DoubleAnimation.EasingFunction></DoubleAnimation><DoubleAnimation Storyboard.TargetName="surface" Storyboard.TargetProperty="(UIElement.RenderTransform).(ScaleTransform.ScaleY)" To="1" Duration="0:0:0.28"><DoubleAnimation.EasingFunction><BackEase Amplitude="0.4" EasingMode="EaseOut"/></DoubleAnimation.EasingFunction></DoubleAnimation></Storyboard></BeginStoryboard></Trigger.ExitActions></Trigger><Trigger Property="IsEnabled" Value="False"><Setter TargetName="surface" Property="Opacity" Value="0.45"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="TextBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="BorderThickness" Value="1"/><Setter Property="Padding" Value="10,8"/><Setter Property="FontSize" Value="13"/><Setter Property="VerticalContentAlignment" Value="Center"/><Setter Property="CaretBrush" Value="{DynamicResource CH.Accent}"/><Setter Property="SelectionBrush" Value="{DynamicResource CH.Accent}"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="TextBox"><Border x:Name="box" CornerRadius="10" Background="{TemplateBinding Background}" BorderBrush="{TemplateBinding BorderBrush}" BorderThickness="{TemplateBinding BorderThickness}" SnapsToDevicePixels="True"><ScrollViewer x:Name="PART_ContentHost" Focusable="False" Margin="0" HorizontalScrollBarVisibility="Hidden" VerticalScrollBarVisibility="Hidden"/></Border><ControlTemplate.Triggers><Trigger Property="IsMouseOver" Value="True"><Setter TargetName="box" Property="BorderBrush" Value="{DynamicResource CH.Muted}"/></Trigger><Trigger Property="IsKeyboardFocused" Value="True"><Setter TargetName="box" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/></Trigger><Trigger Property="IsEnabled" Value="False"><Setter TargetName="box" Property="Opacity" Value="0.5"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="PasswordBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Background" Value="{DynamicResource CH.Field}"/><Setter Property="BorderBrush" Value="{DynamicResource CH.Border}"/><Setter Property="BorderThickness" Value="1"/><Setter Property="Padding" Value="10,8"/><Setter Property="FontSize" Value="13"/><Setter Property="VerticalContentAlignment" Value="Center"/><Setter Property="CaretBrush" Value="{DynamicResource CH.Accent}"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="PasswordBox"><Border x:Name="box" CornerRadius="10" Background="{TemplateBinding Background}" BorderBrush="{TemplateBinding BorderBrush}" BorderThickness="{TemplateBinding BorderThickness}" SnapsToDevicePixels="True"><ScrollViewer x:Name="PART_ContentHost" Focusable="False" Margin="0" HorizontalScrollBarVisibility="Hidden" VerticalScrollBarVisibility="Hidden"/></Border><ControlTemplate.Triggers><Trigger Property="IsMouseOver" Value="True"><Setter TargetName="box" Property="BorderBrush" Value="{DynamicResource CH.Muted}"/></Trigger><Trigger Property="IsKeyboardFocused" Value="True"><Setter TargetName="box" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="CheckBox"><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="FontSize" Value="13"/><Setter Property="VerticalContentAlignment" Value="Center"/><Setter Property="Cursor" Value="Hand"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="CheckBox"><Border x:Name="track" Width="40" Height="22" CornerRadius="11" Background="{DynamicResource CH.Border}" BorderBrush="{DynamicResource CH.Border}" BorderThickness="1"><Grid><Border x:Name="glow" CornerRadius="10.0" Background="{DynamicResource CH.Accent}" Opacity="0" IsHitTestVisible="False"/><Ellipse x:Name="knob" Width="16" Height="16" Margin="2" HorizontalAlignment="Left" Fill="{DynamicResource CH.Text}"><Ellipse.RenderTransform><TranslateTransform/></Ellipse.RenderTransform></Ellipse></Grid></Border><ControlTemplate.Triggers><Trigger Property="IsChecked" Value="True"><Setter TargetName="glow" Property="Opacity" Value="1"/><Setter TargetName="track" Property="BorderBrush" Value="{DynamicResource CH.Accent}"/><Setter TargetName="knob" Property="HorizontalAlignment" Value="Right"/><Setter TargetName="knob" Property="Fill" Value="#FFFFFF"/></Trigger><Trigger Property="IsEnabled" Value="False"><Setter TargetName="track" Property="Opacity" Value="0.4"/></Trigger><Trigger Property="IsKeyboardFocused" Value="True"><Setter TargetName="track" Property="BorderThickness" Value="2"/><Setter TargetName="track" Property="BorderBrush" Value="{DynamicResource CH.Text}"/></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>
 <Style TargetType="ListBoxItem"><Setter Property="Padding" Value="10,7"/><Setter Property="Margin" Value="0"/><Setter Property="HorizontalContentAlignment" Value="Stretch"/><Setter Property="Background" Value="{DynamicResource CH.Card}"/><Setter Property="Foreground" Value="{DynamicResource CH.Text}"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="ListBoxItem"><Border x:Name="row" Padding="{TemplateBinding Padding}" Background="{TemplateBinding Background}" BorderThickness="0,0,0,1" BorderBrush="{DynamicResource CH.Border}"><Grid><Border x:Name="hover" Margin="-10,-7,-10,-7" Background="{DynamicResource CH.Selected}" Opacity="0" IsHitTestVisible="False"/><Border x:Name="bar" Width="3" Margin="-8,1,0,1" HorizontalAlignment="Left" CornerRadius="1.5" Background="{DynamicResource CH.Accent}" Visibility="Hidden" IsHitTestVisible="False"/><ContentPresenter/></Grid></Border><ControlTemplate.Triggers><Trigger Property="IsSelected" Value="True"><Setter TargetName="row" Property="Background" Value="{DynamicResource CH.Selected}"/><Setter TargetName="bar" Property="Visibility" Value="Visible"/></Trigger><Trigger Property="IsMouseOver" Value="True"><Trigger.EnterActions><BeginStoryboard><Storyboard><DoubleAnimation Storyboard.TargetName="hover" Storyboard.TargetProperty="Opacity" To="1" Duration="0:0:0.15"/></Storyboard></BeginStoryboard></Trigger.EnterActions><Trigger.ExitActions><BeginStoryboard><Storyboard><DoubleAnimation Storyboard.TargetName="hover" Storyboard.TargetProperty="Opacity" To="0" Duration="0:0:0.25"/></Storyboard></BeginStoryboard></Trigger.ExitActions></Trigger></ControlTemplate.Triggers></ControlTemplate></Setter.Value></Setter></Style>

 <Style TargetType="ScrollBar"><Setter Property="Width" Value="12"/><Setter Property="Background" Value="Transparent"/><Setter Property="Template"><Setter.Value><ControlTemplate TargetType="ScrollBar"><Grid Background="Transparent"><Track x:Name="PART_Track" IsDirectionReversed="True" Orientation="{TemplateBinding Orientation}"><Track.DecreaseRepeatButton><RepeatButton Command="ScrollBar.PageUpCommand" Opacity="0" Focusable="False"/></Track.DecreaseRepeatButton><Track.Thumb><Thumb><Thumb.Template><ControlTemplate TargetType="Thumb"><Border Background="{DynamicResource CH.Border}" CornerRadius="5" Margin="3,0"/></ControlTemplate></Thumb.Template></Thumb></Track.Thumb><Track.IncreaseRepeatButton><RepeatButton Command="ScrollBar.PageDownCommand" Opacity="0" Focusable="False"/></Track.IncreaseRepeatButton></Track></Grid></ControlTemplate></Setter.Value></Setter></Style>
</ResourceDictionary>
""";styles=styles.Replace("CornerRadius=\"12\"","CornerRadius=\""+R(12).ToString(System.Globalization.CultureInfo.InvariantCulture)+"\"").Replace("CornerRadius=\"10\"","CornerRadius=\""+R(10).ToString(System.Globalization.CultureInfo.InvariantCulture)+"\"");
        if(ReduceMotion)styles=System.Text.RegularExpressions.Regex.Replace(styles,"Duration=\"0:0:0\\.\\d+\"","Duration=\"0:0:0\"");
        Motion.Reduced=ReduceMotion;root.Resources.MergedDictionaries.Add((ResourceDictionary)XamlReader.Parse(styles));}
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
    public static Border Card(Palette p,UIElement content,int padding=14)=>new(){Background=p.Card,BorderBrush=p.Border,BorderThickness=new Thickness(1),CornerRadius=new CornerRadius(p.R(14)),Padding=new Thickness(padding),Child=content,Margin=new Thickness(0,0,0,10)};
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
        Button back=U.Back("Назад",Close,p);StackPanel header=U.Stack(U.Pair(U.Text(title,22,p.Text,true),back));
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
