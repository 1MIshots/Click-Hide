package app.aster.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;

public final class BackNavigationTest extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            AppSettings settings = AppSettings.load(context);
            settings.updateAuto = false;
            settings.backgroundUpdates = false;
            settings.save(context);
            ProfileStore store = new ProfileStore(context);
            int profiles = store.load().size();

            Activity home = startActivitySync(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(() -> focused(home));
            Activity nested = open(ImportActivity.class, () -> home.startActivity(new Intent(home, ImportActivity.class)));
            require(!nested.isTaskRoot(), "Expected import above home");
            shell("input keyevent KEYCODE_BACK");
            await(() -> nested.isDestroyed() && focused(home));

            Activity settingsPage = open(SettingsActivity.class,
                    () -> home.startActivity(new Intent(home, SettingsActivity.class).putExtra("page", "updates")));
            swipeBack(settingsPage);
            await(() -> settingsPage.isDestroyed() && focused(home));

            Intent external = new Intent(Intent.ACTION_VIEW, Uri.parse("vless://fixture@127.0.0.1:9"))
                    .setPackage(context.getPackageName()).addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            Activity root = open(ImportActivity.class, () -> context.startActivity(external));
            require(root.isTaskRoot(), "Expected import at task root");
            Activity restoredHome = open(MainActivity.class, () -> swipeBack(root));
            await(() -> root.isDestroyed() && focused(restoredHome));
            require(store.load().size() == profiles, "Back committed a draft import");

            swipeBack(restoredHome);
            await(() -> !focused(restoredHome));
            result.putString("stream", String.join("\n",
                    "PASS Back button returns from nested import",
                    "PASS edge gesture returns from Settings",
                    "PASS edge gesture from task-root import opens ClickHide home without saving",
                    "PASS system handles Back gesture from home",
                    "PASSED 4 back navigation scenarios", ""));
            finish(-1, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAILED " + android.util.Log.getStackTraceString(failure));
            finish(1, result);
        }
    }

    private interface Action { void run() throws Exception; }

    private Activity open(Class<? extends Activity> screen, Action action) throws Exception {
        ActivityMonitor monitor = addMonitor(screen.getName(), null, false);
        try {
            action.run();
            Activity activity = waitForMonitorWithTimeout(monitor, 6000);
            require(activity != null, "Missing " + screen.getSimpleName());
            await(() -> focused(activity));
            return activity;
        } finally {
            removeMonitor(monitor);
        }
    }

    private void swipeBack(Activity activity) throws Exception {
        int y = activity.getResources().getDisplayMetrics().heightPixels / 2;
        shell("input swipe 1 " + y + " 240 " + y + " 350");
    }

    private void shell(String command) throws Exception {
        try (ParcelFileDescriptor.AutoCloseInputStream output =
                     new ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand(command))) {
            while (output.read() != -1) {}
        }
    }

    private static boolean focused(Activity activity) {
        return !activity.isFinishing() && !activity.isDestroyed() && activity.hasWindowFocus();
    }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 7000;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50);
        require(condition.getAsBoolean(), "Navigation did not reach the expected window");
        waitForIdleSync();
    }

    private static void require(boolean condition, String message) throws Exception {
        if (!condition) throw new Exception(message);
    }
}
