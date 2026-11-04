package app.aster.vpn;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;

/** Seeds disposable emulator data or waits for and interrupts a live sidecar. */
public final class AlwaysOnFixtureTest extends Instrumentation {
    private Bundle args;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            if ("recover".equals(args.getString("phase"))) {
                recover();
            } else if ("manual-memory".equals(args.getString("phase"))) {
                manualMemory();
            } else {
                seed();
            }
            result.putString("stream", "PASS " + args.getString("phase") + "\n");
            finish(-1, result);
        } catch (Exception e) {
            result.putString("stream", "FAILED " + e + "\n" + TunnelService.logs());
            finish(1, result);
        }
    }

    private void seed() throws Exception {
        Context context = getTargetContext();
        AppSettings settings = new AppSettings();
        settings.tunnelMode = args.getString("mode", "tun");
        settings.ruDirect = false;
        settings.bypassLan = false;
        settings.sniff = false;
        settings.updateAuto = false;
        settings.backgroundUpdates = false;
        settings.disconnectOnLock = true;
        settings.logLevel = "diagnostic";
        if (Boolean.parseBoolean(args.getString("exclude", "false"))) {
            settings.appMode = "exclude";
            settings.directPackages.add("ru.clickhide.qa.tunnel");
        }
        settings.save(context);
        ProfileStore store = new ProfileStore(context);
        store.replaceState(new ProfileStore.State());
        java.util.List<Profile> profiles = Profile.parse(
                "vless://a8b77547-1193-4013-b19c-e755a9aefc10@10.0.2.2:"
                + Integer.parseInt(args.getString("port")) + "?security=tls&sni=localhost&type=tcp#LockdownFixture");
        java.io.File certificate = new java.io.File(context.getExternalFilesDir("qa"), "probe-cert.pem");
        org.json.JSONArray lines = new org.json.JSONArray(java.nio.file.Files.readAllLines(certificate.toPath()));
        profiles.get(0).config.getJSONObject("streamSettings").getJSONObject("tlsSettings")
                .put("certificates", new org.json.JSONArray().put(new org.json.JSONObject()
                        .put("usage", "verify").put("certificate", lines)));
        store.addCustom(profiles);
        Profile selected = store.load().get(0);
        if (!context.getSharedPreferences("aster", 0).edit().putString("selected", selected.id).commit()) {
            throw new Exception("Failed to persist fixture selection");
        }
    }

    private void recover() throws Exception {
        await(() -> TunnelService.running && TunnelService.managedByAndroid(), 25000);
        long connectedAt = TunnelService.connectedAt;
        Context context = getTargetContext();
        context.startService(new Intent(context, TunnelService.class).setAction("stop"));
        Thread.sleep(500);
        if (!TunnelService.running || TunnelService.connectedAt != connectedAt) {
            throw new Exception("Manual stop affected the system-managed VPN");
        }
        forceMemoryCheck();
        if (!TunnelService.running || TunnelService.busy || TunnelService.connectedAt != connectedAt) {
            throw new Exception("Memory watchdog affected the system-managed VPN");
        }
        android.util.Log.i("ClickHideLockdownQA", "PASS managed VPN ignores the memory stop threshold");
        java.lang.reflect.Field current = TunnelService.class.getDeclaredField("current");
        current.setAccessible(true);
        TunnelService service = (TunnelService) current.get(null);
        var generation = TunnelService.class.getDeclaredField("generation");
        generation.setAccessible(true);
        var token = (java.util.concurrent.atomic.AtomicInteger) generation.get(service);
        var oldCommands = service.new CoreCommands(token.get());
        String profile = TunnelService.activeProfileId;
        long beforeReload = connectedAt;
        oldCommands.serviceReload();
        await(() -> TunnelService.running && !TunnelService.busy
                && TunnelService.connectedAt > beforeReload, 20000);
        if (current.get(null) != service || !TunnelService.managedByAndroid()
                || !profile.equals(TunnelService.activeProfileId)) {
            throw new Exception("Reload replaced the VPN service or active profile");
        }
        android.util.Log.i("ClickHideLockdownQA", "PASS native reload preserves the system-managed VPN service");
        long reloadedAt = TunnelService.connectedAt;
        oldCommands.serviceStop();
        oldCommands.serviceReload();
        runOnMainSync(() -> {});
        if (TunnelService.busy || !TunnelService.running || TunnelService.connectedAt != reloadedAt) {
            throw new Exception("Stale core command modified the replacement TUN");
        }
        android.util.Log.i("ClickHideLockdownQA", "PASS stale core stop and reload leave the replacement TUN active");
        java.lang.reflect.Field sidecar = TunnelService.class.getDeclaredField("sidecar");
        sidecar.setAccessible(true);
        java.lang.reflect.Field process = Sidecar.class.getDeclaredField("process");
        process.setAccessible(true);
        ((java.lang.Process)process.get(sidecar.get(current.get(null)))).destroyForcibly();
        await(() -> TunnelService.running && TunnelService.connectedAt > reloadedAt, 20000);
        android.util.Log.i("ClickHideLockdownQA", "recovered");
        Thread.sleep(26000);
        android.util.Log.i("ClickHideLockdownQA", TunnelService.logs());
    }

    private void manualMemory() throws Exception {
        Context context = getTargetContext();
        context.startForegroundService(new Intent(context, TunnelService.class));
        await(() -> TunnelService.running && !TunnelService.busy, 12000);
        if (TunnelService.managedByAndroid()) throw new Exception("Expected a manual connection");
        forceMemoryCheck();
        await(() -> !TunnelService.running && !TunnelService.busy, 12000);
        if (!TunnelService.error.contains("порог памяти")) throw new Exception("Expected memory stop");
    }

    private void forceMemoryCheck() throws Exception {
        var current = TunnelService.class.getDeclaredField("current");
        var settings = TunnelService.class.getDeclaredField("activeSettings");
        var watchdog = TunnelService.class.getDeclaredField("watchdog");
        var lastCheck = TunnelService.class.getDeclaredField("lastMemoryCheck");
        for (var field : new java.lang.reflect.Field[]{current, settings, watchdog, lastCheck}) field.setAccessible(true);
        var service = (TunnelService) current.get(null);
        var active = (AppSettings) settings.get(service);
        var check = (Runnable) watchdog.get(service);
        if (AppMemory.read(service).kb <= 1024) throw new Exception("Invalid memory sample");
        runOnMainSync(() -> {
            int previous = active.memoryLimitMB;
            try {
                active.memoryLimitMB = 1; // Exercise the threshold without inducing memory pressure.
                lastCheck.setLong(service, SystemClock.elapsedRealtime() - 120000);
                check.run();
            } catch (IllegalAccessException failure) {
                throw new AssertionError(failure);
            } finally {
                active.memoryLimitMB = previous;
            }
        });
    }

    private static void await(java.util.function.BooleanSupplier condition, long timeout) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(50);
        if (!condition.getAsBoolean()) throw new Exception("VPN state timeout");
    }
}
