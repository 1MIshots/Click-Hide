package app.aster.vpn;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import java.util.Arrays;

final class Appearance {
    static final String[] ACCENTS={"mint","blue","purple","pink","coral","amber","cyan","lime"};
    static final String[] ACCENT_NAMES={"Мятный","Синий","Фиолетовый","Розовый","Коралловый","Янтарный","Голубой","Лаймовый"};
    static final int[] DARK={0xff41e6bd,0xff76a7ff,0xffba9aff,0xffff8bc5,0xffff987d,0xffffcb66,0xff65d9f5,0xffcae86b};
    static final int[] LIGHT={0xff087c66,0xff245fce,0xff7440c4,0xffb72c75,0xffb94830,0xff946100,0xff067f9c,0xff527400};
    /** Accent value that uses {@link AppSettings#customAccent}. */
    static final String CUSTOM="custom";
    static final String[] THEMES={"system","light","dark","amoled","forest","midnight","graphite","warm","contrast"};
    static final String[] THEME_NAMES={"Системная","Светлая","Тёмная","AMOLED","Зелёная","Полночь","Графит","Тёплая","Контраст"};
    static final String[] BUTTON_STYLES={"gradient","fill","outline"};
    static final String[] BUTTON_STYLE_NAMES={"Градиент","Заливка","Контур"};
    static final int[] RADII={12,20,28};
    static final String[] RADIUS_NAMES={"Строгие","Обычные","Круглые"};

    final boolean light;final int bg,card,text,muted,border,accent,selected,announcement,field;final float radiusScale;final String buttonStyle;
    Appearance(Context context,AppSettings settings){
        String theme=settings.theme;
        light=theme.equals("light")||theme.equals("warm")||theme.equals("system")&&(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES;
        // Neutral palettes: background, surface, outline, inputs, text, muted.
        int[] p;
        switch(theme){
            case "amoled":p=new int[]{Color.BLACK,0xff111318,0xff2d3037,0xff17191f,0xfff2f6fa,0xff9ca8b8};break;
            case "forest":p=new int[]{0xff091a13,0xff11281e,0xff2c4938,0xff0c2118,0xfff2f6fa,0xff9ca8b8};break;
            case "midnight":p=new int[]{0xff070b1d,0xff111836,0xff28325c,0xff0c1330,0xffeef1ff,0xff9aa3c7};break;
            case "graphite":p=new int[]{0xff151515,0xff212121,0xff3a3a3a,0xff1b1b1b,0xfff2f2f2,0xffa6a6a6};break;
            case "warm":p=new int[]{0xfff5eee3,0xfffffaf2,0xffe0d2bd,0xfff8f1e6,0xff2b2118,0xff76634e};break;
            case "contrast":p=new int[]{Color.BLACK,0xff0d0d0d,0xff9a9a9a,0xff000000,0xffffffff,0xffdedede};break;
            default:p=light?new int[]{0xfff3f6fa,Color.WHITE,0xffd1dbe5,0xfff6f8fb,0xff172333,0xff586a7e}:new int[]{0xff101522,0xff1b2233,0xff31394c,0xff171f2e,0xfff2f6fa,0xff9ca8b8};
        }
        int background=p[0],surface=p[1],outline=p[2],inputs=p[3];
        int highlight=accentFor(settings.accent,settings.customAccent,light);
        if(theme.equals("contrast"))highlight=lift(highlight,.55f);
        boolean neutralTheme=Arrays.asList("system","light","dark","amoled").contains(theme);
        if(settings.dynamicColors&&android.os.Build.VERSION.SDK_INT>=31){highlight=context.getColor(light?android.R.color.system_accent1_600:android.R.color.system_accent1_200);if(neutralTheme){background=theme.equals("amoled")?Color.BLACK:context.getColor(light?android.R.color.system_neutral1_10:android.R.color.system_neutral1_900);surface=context.getColor(light?android.R.color.system_neutral1_0:android.R.color.system_neutral1_800);outline=context.getColor(light?android.R.color.system_neutral1_200:android.R.color.system_neutral1_700);inputs=mix(surface,background,.6f);}}
        bg=background;card=surface;border=outline;field=inputs;text=p[4];muted=p[5];accent=highlight;selected=mix(card,accent,light?.13f:.17f);announcement=mix(card,accent,.09f);radiusScale=settings.cornerRadius/20f;
        buttonStyle=Arrays.asList(BUTTON_STYLES).contains(settings.connectionStyle)?settings.connectionStyle:"gradient";
    }
    /** Accent tuned for the theme brightness: preset tones, or the user's own colour kept readable on the background. */
    static int accentFor(String accent,String custom,boolean light){
        if(CUSTOM.equals(accent)){int color=parse(custom,DARK[0]);return light?deepen(color,.32f):lift(color,.38f);}
        int index=Arrays.asList(ACCENTS).indexOf(accent);if(index<0)index=0;return(light?LIGHT:DARK)[index];
    }
    static int parse(String hex,int fallback){if(hex==null||!hex.matches("#[0-9A-Fa-f]{6}"))return fallback;return 0xff000000|Integer.parseInt(hex.substring(1),16);}
    static String hex(int color){return String.format(java.util.Locale.ROOT,"#%06X",color&0xffffff);}
    static float luminance(int c){return(.2126f*Color.red(c)+.7152f*Color.green(c)+.0722f*Color.blue(c))/255f;}
    /** Mixes towards white until the colour is bright enough for a dark background. */
    static int lift(int color,float min){int c=color;for(int i=0;i<10&&luminance(c)<min;i++)c=mix(c,Color.WHITE,.12f);return c;}
    /** Mixes towards black until the colour is dark enough for a light background. */
    static int deepen(int color,float max){int c=color;for(int i=0;i<10&&luminance(c)>max;i++)c=mix(c,Color.BLACK,.12f);return c;}
    static String themeName(String theme){int i=Arrays.asList(THEMES).indexOf(theme);return i<0?"Тёмная":THEME_NAMES[i];}
    /** Applies process-wide appearance choices that every screen reads: corner radius and reduced motion. */
    static void applyGlobal(AppSettings settings){Ui.RADIUS=settings.cornerRadius/20f;Motion.reduced=settings.reduceMotion;}
    static int mix(int a,int b,float amount){return Color.rgb(Math.round(Color.red(a)*(1-amount)+Color.red(b)*amount),Math.round(Color.green(a)*(1-amount)+Color.green(b)*amount),Math.round(Color.blue(a)*(1-amount)+Color.blue(b)*amount));}
}
