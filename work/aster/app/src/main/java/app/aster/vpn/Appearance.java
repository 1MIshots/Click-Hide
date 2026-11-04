package app.aster.vpn;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;

final class Appearance {
    static final String[] ACCENTS={"mint","blue","purple","pink","coral","amber","cyan","lime"};
    static final String[] ACCENT_NAMES={"Мятный","Синий","Фиолетовый","Розовый","Коралловый","Янтарный","Голубой","Лаймовый"};
    static final int[] DARK={0xff41e6bd,0xff76a7ff,0xffba9aff,0xffff8bc5,0xffff987d,0xffffcb66,0xff65d9f5,0xffcae86b};
    static final int[] LIGHT={0xff087c66,0xff245fce,0xff7440c4,0xffb72c75,0xffb94830,0xff946100,0xff067f9c,0xff527400};
    final boolean light;final int bg,card,text,muted,border,accent,selected,announcement,field;final float radiusScale;
    Appearance(Context context,AppSettings settings){
        light=settings.theme.equals("light")||settings.theme.equals("system")&&(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES;
        boolean black=settings.theme.equals("amoled"),forest=settings.theme.equals("forest");int background=light?0xfff3f6fa:black?Color.BLACK:forest?0xff091a13:0xff101522,surface=light?Color.WHITE:black?0xff111318:forest?0xff11281e:0xff1b2233,outline=light?0xffd1dbe5:black?0xff2d3037:forest?0xff2c4938:0xff31394c,inputs=light?0xfff6f8fb:black?0xff17191f:forest?0xff0c2118:0xff171f2e;
        int index=java.util.Arrays.asList(ACCENTS).indexOf(settings.accent);if(index<0)index=0;int highlight=(light?LIGHT:DARK)[index];
        if(settings.dynamicColors&&android.os.Build.VERSION.SDK_INT>=31){highlight=context.getColor(light?android.R.color.system_accent1_600:android.R.color.system_accent1_200);if(!forest){background=black?Color.BLACK:context.getColor(light?android.R.color.system_neutral1_10:android.R.color.system_neutral1_900);surface=context.getColor(light?android.R.color.system_neutral1_0:android.R.color.system_neutral1_800);outline=context.getColor(light?android.R.color.system_neutral1_200:android.R.color.system_neutral1_700);inputs=mix(surface,background,.6f);}}
        bg=background;card=surface;border=outline;field=inputs;text=light?0xff172333:0xfff2f6fa;muted=light?0xff586a7e:0xff9ca8b8;accent=highlight;selected=mix(card,accent,light?.13f:.17f);announcement=mix(card,accent,.09f);radiusScale=settings.cornerRadius/20f;
    }
    static int mix(int a,int b,float amount){return Color.rgb(Math.round(Color.red(a)*(1-amount)+Color.red(b)*amount),Math.round(Color.green(a)*(1-amount)+Color.green(b)*amount),Math.round(Color.blue(a)*(1-amount)+Color.blue(b)*amount));}
}
