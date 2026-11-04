package app.aster.vpn;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

final class BugReport {
    static Intent compose(Context context, String description, boolean includeDiagnostics) {
        String subject = "ClickHide " + AppInfo.VERSION + " — сообщение о баге";
        String body = "Что произошло:\n" + description.trim()
                + "\n\nКак повторить:\n\nОжидаемый результат:\n\nClickHide " + AppInfo.VERSION
                + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nУстройство: " + Build.MANUFACTURER + " " + Build.MODEL;
        if (includeDiagnostics) {
            body += "\n\nДиагностика\n" + lastExit(context) + "\n" + eventSummary(TunnelService.logs());
        }
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + AppInfo.BUG_EMAIL
                + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body)));
    }

    private static String lastExit(Context context) {
        if (Build.VERSION.SDK_INT < 30) return "История завершений доступна с Android 11.";
        try {
            return ExitHistory.read(context);
        } catch (RuntimeException unavailable) {
            return "Android не предоставил историю завершений.";
        }
    }

    // Copy only known categories. Native log text and arguments can contain addresses and credentials.
    private static String eventSummary(String log) {
        ArrayDeque<String> recent = new ArrayDeque<>();
        for (String line : log.split("\n")) {
            if (!line.matches("[0-9]{2}:[0-9]{2}:[0-9]{2}  .*")) continue;
            String event = line.substring(10);
            String label;
            if (event.startsWith("Подключение:")) label = "Запуск подключения";
            else if (event.startsWith("VPN запущен")) label = "VPN запущен";
            else if (event.startsWith("VPN остановлен")) label = "VPN остановлен";
            else if (event.startsWith("Переподключение VPN")) label = "Переподключение";
            else if (event.startsWith("Блокировка:")) label = "Отключение при блокировке экрана";
            else if (event.startsWith("Ошибка")) label = "Ошибка";
            else if (event.startsWith("Предупреждение")) label = "Предупреждение";
            else continue;
            if (recent.size() == 10) recent.removeFirst();
            recent.addLast(line.substring(0, 8) + "  " + label);
        }
        return recent.isEmpty() ? "В текущем процессе нет событий VPN."
                : "События текущего процесса\n" + String.join("\n", recent);
    }

    private static final class ExitHistory {
        static String read(Context context) {
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            if (manager != null) {
                String app = context.getPackageName();
                for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(app, 0, 16)) {
                    if (!app.equals(exit.getProcessName())) continue;
                    String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
                            .format(new Date(exit.getTimestamp()));
                    return "Последнее завершение основного процесса\n" + time + " · " + reason(exit);
                }
            }
            return "Записи о завершении основного процесса отсутствуют.";
        }

        private static String reason(ApplicationExitInfo exit) {
            switch (exit.getReason()) {
                case ApplicationExitInfo.REASON_LOW_MEMORY: return "Android освободил память";
                case ApplicationExitInfo.REASON_CRASH: return "Необработанная ошибка Java";
                case ApplicationExitInfo.REASON_CRASH_NATIVE: return "Сбой нативного кода";
                case ApplicationExitInfo.REASON_ANR: return "Приложение не отвечало";
                case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "Ошибка запуска процесса";
                case ApplicationExitInfo.REASON_USER_REQUESTED: return "Завершение по запросу пользователя";
                case ApplicationExitInfo.REASON_USER_STOPPED: return "Android остановил сеанс пользователя";
                case ApplicationExitInfo.REASON_PACKAGE_UPDATED: return "Приложение обновлено";
                case ApplicationExitInfo.REASON_EXIT_SELF: return "Процесс завершился самостоятельно";
                case ApplicationExitInfo.REASON_SIGNALED: return "Процесс завершён сигналом " + exit.getStatus();
                default: return "Другая системная причина (код " + exit.getReason() + ")";
            }
        }
    }
}
