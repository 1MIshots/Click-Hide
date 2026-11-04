package app.aster.vpn;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import java.util.concurrent.FutureTask;

/** Disposable emulator fixture that deliberately bypasses Java and service cleanup. */
public final class SidecarDeathTest extends Instrumentation {
    private static final String TAG = "ClickHideSidecarQA";
    private String protocol;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        protocol = arguments.getString("protocol", "xray");
        start();
    }

    @Override public void onStart() {
        try (Sidecar sidecar = new Sidecar(getTargetContext())) {
            String uri = protocol.equals("mieru")
                    ? "mierus://fixture:fixture@127.0.0.1?port=12345&protocol=TCP"
                    : "vless://a8b77547-1193-4013-b19c-e755a9aefc10@127.0.0.1:12345?security=tls&sni=localhost&type=tcp";
            Profile profile = Profile.parse(uri).get(0);
            FutureTask<Void> start = new FutureTask<>(() -> {
                sidecar.start(profile, new AppSettings());
                return null;
            });
            Thread requester = new Thread(start, "fixture-short-lived-requester");
            requester.start();
            start.get();
            requester.join();
            if (!sidecar.alive()) throw new IllegalStateException("Core died with requesting thread");
            Log.i(TAG, "READY " + protocol + " " + Process.myPid() + " " + sidecar.port);
            Thread.sleep(7000);
            if (!sidecar.alive()) throw new IllegalStateException("Core died before parent");
            Log.i(TAG, "KILL " + Process.myPid());
            Process.killProcess(Process.myPid());
            throw new IllegalStateException("Process survived SIGKILL");
        } catch (Exception e) {
            Log.e(TAG, "FAILED", e);
            finish(1, new Bundle());
        }
    }
}
