using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Media;
using System.Windows.Media.Animation;

namespace ClickHide;
/// <summary>
/// Shared motion tokens for the Windows client, matching the Android curves and durations.
/// Animations run only in the live window and only when Windows "Show animations" is on;
/// preview windows used by tests and screenshots always render final states.
/// </summary>
internal static class Motion
{
    /// <summary>Set by the live main window. Preview windows leave it off.</summary>
    internal static bool Live;
    /// <summary>In-app "Less motion" preference, applied whenever the palette is installed.</summary>
    internal static bool Reduced;
    internal static bool Enabled=>Live&&!Reduced&&SystemParameters.ClientAreaAnimation&&RenderCapability.Tier>0;
    /// <summary>Material 3 emphasized decelerate: elements arriving.</summary>
    internal static readonly IEasingFunction Enter=Freeze(new Bezier(0.05,0.7,0.1,1));
    /// <summary>Material 3 emphasized accelerate: elements leaving.</summary>
    internal static readonly IEasingFunction Exit=Freeze(new Bezier(0.3,0,0.8,0.15));
    /// <summary>Material 3 standard: on-screen changes.</summary>
    internal static readonly IEasingFunction Standard=Freeze(new Bezier(0.2,0,0,1));
    internal static readonly Duration Short=new(TimeSpan.FromMilliseconds(150)),Medium=new(TimeSpan.FromMilliseconds(250)),Long=new(TimeSpan.FromMilliseconds(350));
    private static IEasingFunction Freeze(Bezier curve){curve.Freeze();return curve;}

    private static bool hooked;
    /// <summary>Installs class-wide handlers once: toggle switches slide instead of jumping.</summary>
    internal static void Install()
    {
        if(hooked)return;hooked=true;
        EventManager.RegisterClassHandler(typeof(CheckBox),ToggleButton.CheckedEvent,new RoutedEventHandler((s,_)=>Slide((CheckBox)s,true)));
        EventManager.RegisterClassHandler(typeof(CheckBox),ToggleButton.UncheckedEvent,new RoutedEventHandler((s,_)=>Slide((CheckBox)s,false)));
    }
    private static void Slide(CheckBox box,bool on)
    {
        if(!Enabled||!box.IsLoaded||box.Template?.FindName("knob",box) is not FrameworkElement knob)return;
        // The template already moved the knob to its final side; start it from the old side and glide back.
        TranslateTransform shift=Translate(knob);double travel=Math.Max(0,(knob.Parent as FrameworkElement)?.ActualWidth-knob.ActualWidth-knob.Margin.Left-knob.Margin.Right??18);
        shift.BeginAnimation(TranslateTransform.XProperty,new DoubleAnimation(on?-travel:travel,0,Medium){EasingFunction=Standard,FillBehavior=FillBehavior.Stop});
        if(box.Template.FindName("glow",box) is UIElement glow)glow.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(on?0:1,on?1:0,Medium){EasingFunction=Standard,FillBehavior=FillBehavior.Stop});
    }

    internal static TranslateTransform Translate(UIElement element)
    {
        if(element.RenderTransform is TranslateTransform existing&&!existing.IsFrozen)return existing;
        TranslateTransform created=new();element.RenderTransform=created;return created;
    }

    /// <summary>New content settles in: fades up from a small offset.</summary>
    internal static void Arrive(UIElement element,double dx,double dy,double delayMs=0)
    {
        if(!Enabled)return;
        TimeSpan delay=TimeSpan.FromMilliseconds(delayMs);
        element.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(0,1,Medium){BeginTime=delay,EasingFunction=Standard});
        TranslateTransform shift=Translate(element);
        if(dx!=0)shift.BeginAnimation(TranslateTransform.XProperty,new DoubleAnimation(dx,0,Long){BeginTime=delay,EasingFunction=Enter});
        if(dy!=0)shift.BeginAnimation(TranslateTransform.YProperty,new DoubleAnimation(dy,0,Long){BeginTime=delay,EasingFunction=Enter});
    }

    /// <summary>A value that changed (status text, ping) pops in instead of jumping.</summary>
    internal static void Changed(UIElement element)
    {
        if(!Enabled)return;
        element.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(0.25,1,Medium){EasingFunction=Enter});
        Translate(element).BeginAnimation(TranslateTransform.YProperty,new DoubleAnimation(-4,0,Medium){EasingFunction=Enter});
    }

    /// <summary>Blends a background between two colours instead of swapping it.</summary>
    internal static Brush Blend(Brush? from,Brush to)
    {
        if(!Enabled||from is not SolidColorBrush a||to is not SolidColorBrush b||a.Color==b.Color)return to;
        SolidColorBrush live=new(a.Color);live.BeginAnimation(SolidColorBrush.ColorProperty,new ColorAnimation(a.Color,b.Color,Medium){EasingFunction=Standard});return live;
    }

    /// <summary>Soft breathing while something is in progress; stops on the next call with false.</summary>
    internal static void Breathe(UIElement element,bool on)
    {
        if(!on||!Enabled){element.BeginAnimation(UIElement.OpacityProperty,null);return;}
        element.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(1,0.55,new Duration(TimeSpan.FromMilliseconds(700))){AutoReverse=true,RepeatBehavior=RepeatBehavior.Forever,EasingFunction=Standard});
    }

    /// <summary>Returns a swiped row home with a light, damped overshoot.</summary>
    internal static void Settle(UIElement element,double target=0)
    {
        TranslateTransform shift=Translate(element);
        if(!Enabled){shift.BeginAnimation(TranslateTransform.XProperty,null);shift.X=target;return;}
        double from=shift.X;shift.BeginAnimation(TranslateTransform.XProperty,null);shift.X=from;
        shift.BeginAnimation(TranslateTransform.XProperty,new DoubleAnimation(from,target,new Duration(TimeSpan.FromMilliseconds(380))){EasingFunction=new BackEase{Amplitude=0.25,EasingMode=EasingMode.EaseOut},FillBehavior=FillBehavior.Stop});
        shift.X=target;
    }

    /// <summary>Resistance past the limit so the row never stops dead against an edge.</summary>
    internal static double Rubber(double raw,double limit)
    {
        double size=Math.Abs(raw);if(size<=limit)return raw;double excess=size-limit;
        return Math.Sign(raw)*(limit+excess/(1+excess/(limit*0.35))*0.45);
    }

    /// <summary>CSS-style cubic-bezier easing.</summary>
    private sealed class Bezier:EasingFunctionBase
    {
        private readonly double x1,y1,x2,y2;
        public Bezier(double x1,double y1,double x2,double y2){this.x1=x1;this.y1=y1;this.x2=x2;this.y2=y2;EasingMode=EasingMode.EaseIn;}
        protected override Freezable CreateInstanceCore()=>new Bezier(x1,y1,x2,y2);
        protected override double EaseInCore(double t)
        {
            if(t<=0)return 0;if(t>=1)return 1;
            double u=t;for(int i=0;i<8;i++){double x=Curve(u,x1,x2)-t,d=Slope(u,x1,x2);if(Math.Abs(x)<1e-5)break;if(Math.Abs(d)<1e-6)break;u-=x/d;}
            double lo=0,hi=1;if(u<0||u>1||Math.Abs(Curve(u,x1,x2)-t)>1e-4){u=t;for(int i=0;i<30;i++){double x=Curve(u,x1,x2);if(Math.Abs(x-t)<1e-5)break;if(x<t)lo=u;else hi=u;u=(lo+hi)/2;}}
            return Curve(u,y1,y2);
        }
        private static double Curve(double u,double a,double b)=>((1-3*b+3*a)*u+(3*b-6*a))*u*u+3*a*u;
        private static double Slope(double u,double a,double b)=>3*(1-3*b+3*a)*u*u+2*(3*b-6*a)*u+3*a;
    }
}
