package app.aster.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.File;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.Arrays;

public final class StorageRecoveryTest extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Activity home = null;
        try {
            Context context = getTargetContext();
            AppSettings settings = AppSettings.load(context);
            settings.updateAuto = false;
            settings.backgroundUpdates = false;
            settings.theme = "amoled";
            String hwid = ClientIdentity.initialize(context).hwid;
            ProfileStore store = new ProfileStore(context);
            ProfileStore.State state = new ProfileStore.State();
            state.profiles.addAll(Profile.parse("anytls://fixture@127.0.0.1:9#RecoveryFixture"));
            store.replaceState(state);
            settings.save(context);
            String profileId = state.profiles.get(0).id;
            store.select(profileId);
            check(!store.recoverUnreadable() && store.selected().equals(profileId), "Healthy store guard");

            File active = new File(context.getFilesDir(), "profiles.enc");
            File archived = new File(context.getNoBackupFilesDir(), "profiles-unreadable.enc");
            byte[] original = Files.readAllBytes(active.toPath());
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            keys.deleteEntry("aster.profiles.v1");
            try {
                store.loadState();
                throw new AssertionError("Missing key accepted");
            } catch (ProfileStore.Unreadable expected) {
                check(!keys.containsAlias("aster.profiles.v1"), "Read generated a new key");
            }

            home = startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            click("Создать новое хранилище");
            node("Создать новое хранилище?");
            click("Отмена");
            waitForIdleSync();
            check(Arrays.equals(original, Files.readAllBytes(active.toPath())), "Cancellation altered original ciphertext");
            check(!keys.containsAlias("aster.profiles.v1"), "Cancellation changed Keystore");
            click("Создать новое хранилище");
            node("Создать новое хранилище?");
            click("Создать");
            long deadline = SystemClock.elapsedRealtime() + 8000;
            while (SystemClock.elapsedRealtime() < deadline) {
                try { if (store.load().isEmpty()) break; } catch (ProfileStore.Unreadable waiting) {}
                Thread.sleep(100);
            }
            check(store.load().isEmpty() && store.selected().isEmpty(), "New profile store is not empty");
            check(keys.containsAlias("aster.profiles.v1"), "Replacement key missing");
            check(Arrays.equals(original, Files.readAllBytes(archived.toPath())), "Encrypted recovery copy was altered");
            check(hwid.equals(ClientIdentity.initialize(context).hwid), "HWID changed");
            check(AppSettings.load(context).theme.equals("amoled"), "Appearance changed");
            store.addCustom(Profile.parse("anytls://new-fixture@127.0.0.1:9#AfterRecovery"));
            check(store.load().size() == 1, "New profile did not persist");
            check(!store.recoverUnreadable(), "Healthy replacement was overwritten");

            byte[] damaged = Files.readAllBytes(active.toPath());
            damaged[damaged.length - 1] ^= 1;
            Files.write(active.toPath(), damaged);
            check(store.recoverUnreadable() && store.load().isEmpty(), "GCM authentication failure recovery failed");
            check(Arrays.equals(damaged, Files.readAllBytes(archived.toPath())), "Damaged ciphertext archive differs");
            result.putString("stream", "PASS missing key and cancellation preserve ciphertext\n"
                    + "PASS confirmed UI recovery preserves HWID and settings\n"
                    + "PASS new profiles persist and healthy data is guarded\n"
                    + "PASS GCM tampering recovery preserves encrypted copy\nPASSED 4 storage recovery scenarios\n");
            finish(-1, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAILED " + android.util.Log.getStackTraceString(failure));
            finish(1, result);
        } finally {
            if (home != null) {
                Activity activity = home;
                runOnMainSync(activity::finish);
            }
        }
    }

    private static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }

    private AccessibilityNodeInfo node(String text) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 8000;
        while (SystemClock.elapsedRealtime() < deadline) {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo item : root.findAccessibilityNodeInfosByText(text)) {
                    if (item.getText() != null && text.equalsIgnoreCase(item.getText().toString())) return item;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Missing UI text: " + text);
    }

    private void click(String text) throws Exception {
        AccessibilityNodeInfo item = node(text);
        while (item != null && !item.isClickable()) item = item.getParent();
        check(item != null && item.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Could not click " + text);
    }
}
