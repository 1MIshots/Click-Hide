package app.aster.vpn;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/**
 * Home-screen icon variants. Each variant is an activity-alias of MainActivity with its own
 * adaptive icon; exactly one alias is enabled at a time. The classic alias is enabled in the
 * manifest, so a fresh install or a full reset always shows the original icon.
 */
final class AppIcons {
    private AppIcons(){}
    static final String[] KEYS={"classic","light","mint","ocean","violet"};
    static final String[] NAMES={"Классическая","Светлая","Мятная","Океан","Фиолетовая"};
    /** Background and glyph colours used for the in-app picker; they match res/values/colors.xml. */
    static final int[][] COLORS={{0xff0e0e13,0xffffffff},{0xffffffff,0xff0e0e13},{0xff41e6bd,0xff062a22},{0xff2f6bff,0xffffffff},{0xff7b4dff,0xffffffff}};
    private static final String[] ALIASES={"LauncherClassic","LauncherLight","LauncherMint","LauncherOcean","LauncherViolet"};

    static void apply(Context context,String key){
        int chosen=java.util.Arrays.asList(KEYS).indexOf(key);if(chosen<0)chosen=0;
        PackageManager pm=context.getPackageManager();
        try{
            // Enable the new alias first so the app never has zero launcher entries.
            set(context,pm,chosen,true);
            for(int i=0;i<ALIASES.length;i++)if(i!=chosen)set(context,pm,i,false);
        }catch(RuntimeException ignored){}
    }
    private static void set(Context context,PackageManager pm,int index,boolean on){
        ComponentName component=new ComponentName(context.getPackageName(),"app.aster.vpn."+ALIASES[index]);
        int wanted=on?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        int current=pm.getComponentEnabledSetting(component);
        boolean enabledNow=current==PackageManager.COMPONENT_ENABLED_STATE_ENABLED||current==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT&&index==0;
        if(enabledNow==on)return;
        pm.setComponentEnabledSetting(component,wanted,PackageManager.DONT_KILL_APP);
    }
}
