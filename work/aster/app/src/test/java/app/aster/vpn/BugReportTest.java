package app.aster.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;

public final class BugReportTest extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            AppSettings settings = new AppSettings();
            settings.logLevel = "events";
            TunnelService.configureLogging(settings);
            TunnelService.clearLogs();
            for (int i = 0; i < 12; i++) TunnelService.log("Подключение: private-fixture.local 192.0.2.19");
            TunnelService.log("Ошибка: token=fixture-hidden");
            TunnelService.log("Чужая строка fixture-ignored");

            Intent plain = BugReport.compose(context, "fixture-description", false);
            require(Intent.ACTION_SENDTO.equals(plain.getAction()) && "mailto".equals(plain.getData().getScheme()),
                    "Report must be an email draft");
            require(!body(plain).contains("Диагностика") && body(plain).contains("fixture-description"),
                    "Plain report contains diagnostics");

            String diagnostics = body(BugReport.compose(context, "fixture-description", true));
            require(diagnostics.contains("Последнее завершение основного процесса")
                    && diagnostics.contains("Завершение по запросу пользователя"), "Actual force-stop record missing");
            require(diagnostics.contains("События текущего процесса")
                    && diagnostics.split("Запуск подключения", -1).length == 10,
                    "Journal is not limited to ten events");
            for (String privateText : new String[]{"private-fixture.local", "192.0.2.19", "fixture-hidden", "fixture-ignored"}) {
                require(!diagnostics.contains(privateText), "Unfiltered log text entered the draft");
            }

            Activity page = startActivitySync(new Intent(context, SettingsActivity.class)
                    .putExtra("page", "bugs").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            View option = UiReleaseTest.text(page.getWindow().getDecorView(), "Добавить диагностику отключения");
            require(option instanceof CheckBox && !((CheckBox) option).isChecked(),
                    "Diagnostics must default to off");
            runOnMainSync(page::finish);
            result.putString("stream", String.join("\n",
                    "PASS report stays a user-controlled email draft",
                    "PASS real Android force-stop appears in the report",
                    "PASS only ten categorized events and no private log text enter the draft",
                    "PASS diagnosis checkbox defaults to off",
                    "PASSED 4 diagnostics checks", ""));
            finish(-1, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAILED " + android.util.Log.getStackTraceString(failure));
            finish(1, result);
        }
    }

    private static String body(Intent intent) {
        String data = intent.getData().getEncodedSchemeSpecificPart();
        return Uri.decode(data.substring(data.indexOf("&body=") + 6));
    }

    private static void require(boolean condition, String message) throws Exception {
        if (!condition) throw new Exception(message);
    }
}
