package app.aster.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import java.util.List;

public final class AppearanceReleaseTest extends Instrumentation {
    private Activity page;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Context context=getTargetContext();
        AppSettings previous=AppSettings.load(context);
        Bundle result=new Bundle();
        int exit=Activity.RESULT_CANCELED;
        try {
            AppSettings defaults=new AppSettings();
            defaults.updateAuto=false;
            defaults.backgroundUpdates=false;
            defaults.save(context);
            openAppearance();
            check(launcher().endsWith(".LauncherClassic"),"Classic launcher is active");
            for (String name : AppIcons.NAMES) {
                TextView choice=(TextView)find("Иконка: "+name);
                check(choice.getLayout()!=null&&choice.getLayout().getEllipsisCount(0)==0,"Icon label fits: "+name);
            }
            click("Тема: Графит");
            click("Цвет: Свой");
            EditText hex=(EditText)find("Свой цвет в HEX");
            runOnMainSync(()->hex.setText("#1234AB"));
            click("Углы: Круглые");
            click("Стиль кнопки: Контур");
            click("Иконка: Мятная");
            Switch animations=(Switch)find("Меньше анимации");
            runOnMainSync(()->animations.setChecked(true));
            check(find("Тема: Графит").isSelected()&&find("Иконка: Мятная").isSelected(),"Draft selection is visible");
            check(AppSettings.load(context).appIcon.equals("classic")&&launcher().endsWith(".LauncherClassic"),"Draft does not change launcher");
            save();
            AppSettings saved=AppSettings.load(context);
            check(saved.theme.equals("graphite")&&saved.accent.equals("custom")&&saved.customAccent.equals("#1234AB")
                    &&saved.cornerRadius==28&&saved.connectionStyle.equals("outline")&&saved.reduceMotion&&!Motion.enabled(),
                    "Theme, exact HEX, corner radius, button style and reduced motion persist");
            check(saved.appIcon.equals("mint")&&launcher().endsWith(".LauncherMint"),"Only the selected launcher is active");
            openAppearance();
            click("Сбросить оформление");
            check(AppSettings.load(context).appIcon.equals("mint"),"Reset remains a draft");
            save();
            AppSettings reset=AppSettings.load(context);
            check(reset.theme.equals(defaults.theme)&&reset.accent.equals(defaults.accent)
                    &&reset.cornerRadius==defaults.cornerRadius&&reset.appIcon.equals("classic")
                    &&reset.reduceMotion==defaults.reduceMotion&&launcher().endsWith(".LauncherClassic"),"Save restores appearance defaults");
            result.putString("stream","\nPASS appearance draft, persistence, reset, launcher and label width\n");
            exit=Activity.RESULT_OK;
        } catch (Throwable failure) {
            result.putString("stream","\nFAIL "+android.util.Log.getStackTraceString(failure)+"\n");
        } finally {
            if (page!=null&&!page.isFinishing()) runOnMainSync(page::finish);
            try { previous.save(context); } catch (Exception failure) {
                result.putString("stream","\nFAIL restoring test settings: "+failure+"\n");
                exit=Activity.RESULT_CANCELED;
            }
            finish(exit,result);
        }
    }

    private void openAppearance() {
        Intent settings=new Intent(getTargetContext(),SettingsActivity.class);
        settings.putExtra("page","appearance").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        page=startActivitySync(settings);
        waitForIdleSync();
    }

    private View find(String description) {
        View item=UiReleaseTest.desc(page.getWindow().getDecorView(),description);
        check(item!=null,"Missing control: "+description);
        return item;
    }

    private void click(String description) {
        View item=find(description);
        runOnMainSync(item::performClick);
        waitForIdleSync();
    }

    private void save() {
        View save=UiReleaseTest.text(page.getWindow().getDecorView(),"Сохранить");
        check(save!=null,"Missing save action");
        runOnMainSync(save::performClick);
        waitForIdleSync();
    }

    private String launcher() {
        Context context=getTargetContext();
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.getPackageName());
        List<ResolveInfo> matches=context.getPackageManager().queryIntentActivities(intent,0);
        check(matches.size()==1,"Expected one launcher entry, found "+matches.size());
        return matches.get(0).activityInfo.name;
    }

    private static void check(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }
}
