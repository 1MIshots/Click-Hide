package app.aster.vpn;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

final class StoreConsent {
    private static final String MESSAGE =
            "Click использует VPN Android. При подключении интернет-трафик, включённый в VPN, "
            + "передаётся в зашифрованном виде на выбранный вами сервер. Его оператор обрабатывает "
            + "запросы для передачи трафика. Приложения и адреса с прямым маршрутом обходят VPN.\n\n"
            + "При загрузке и обновлении подписки Click передаёт по HTTPS на сервер подписки "
            + "адрес подписки, идентификатор установки (HWID), модель устройства, версии Android "
            + "и приложения. Это нужно для получения списка серверов и проверки доступа. "
            + "Автообновление можно отключить в настройках.\n\n"
            + "Сведения о приложениях на устройстве используются локально для выбора маршрутов. "
            + "Проверка задержки обращается к серверу, а в режиме HTTP — также к указанному в настройках адресу проверки.";
    private static final String POLICY =
            MESSAGE + "\n\nClick сохраняет добавленные ключи и настройки на устройстве. "
            + "В разделе резервного копирования можно вручную создать зашифрованную копию. "
            + "В разделе «Сообщить о баге» можно подготовить письмо с диагностикой и проверить его перед отправкой. "
            + "Удалить подписки, настройки и локальные данные можно через настройки Click или Android. "
            + "Вопросы о данных Click можно направить на " + AppInfo.BUG_EMAIL + ". "
            + "По поводу данных, которые хранит оператор выбранной подписки или VPN-сервера, обращайтесь к этому оператору.";
    private static final String ACCEPTED = "accepted_v1";
    private static final String ANSWERED = "answered_v1";

    private StoreConsent() {}

    static boolean allowed(Context context) {
        return !Distribution.PLAY || preferences(context).getBoolean(ACCEPTED, false);
    }

    static boolean unanswered(Context context) {
        return Distribution.PLAY && !preferences(context).getBoolean(ANSWERED, false);
    }

    static boolean require(Activity activity, Runnable afterApproval) {
        if (allowed(activity)) return true;
        show(activity, afterApproval);
        return false;
    }

    static void show(Activity activity, Runnable afterApproval) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        SharedPreferences consent = preferences(activity);
        AppDialog dialog = new AppDialog(activity);
        dialog.setTitle("VPN и данные подключения").setMessage(MESSAGE);
        if (allowed(activity)) {
            dialog.setPositiveButton("Закрыть", null);
            dialog.setNegativeButton("Отозвать согласие", (view, button) -> {
                if (TunnelService.running || TunnelService.busy || SubscriptionRefresh.hasActiveWork()) {
                    Toast.makeText(activity, "Отключите VPN и дождитесь конца обновления подписки",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                consent.edit().putBoolean(ACCEPTED, false).apply();
                ProviderPings.cancel();
                HttpProbeClient.cancelAll();
                SubscriptionUpdater.requestSchedule(activity);
            });
        } else {
            dialog.setNegativeButton("Отказаться", (view, button) ->
                    consent.edit().putBoolean(ANSWERED, true).apply());
            dialog.setPositiveButton("Согласен", (view, button) -> {
                consent.edit().putBoolean(ANSWERED, true).putBoolean(ACCEPTED, true).apply();
                SubscriptionUpdater.requestSchedule(activity);
                if (afterApproval != null) afterApproval.run();
            });
        }
        dialog.show();
    }

    static void showPolicy(Activity activity) {
        new AppDialog(activity).setTitle("Политика данных Click").setMessage(POLICY)
                .setPositiveButton("Закрыть", null).show();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("clickhide.privacy", Context.MODE_PRIVATE);
    }
}
