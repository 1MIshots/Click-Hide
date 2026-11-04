package app.aster.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import org.json.JSONObject;
import java.util.function.BooleanSupplier;

public final class DnsRouteTest extends Instrumentation {
    private boolean checkNetworkLoss;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        checkNetworkLoss = args != null && "true".equals(args.getString("checkNetworkLoss"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Context context = getTargetContext();
        ProfileStore store = new ProfileStore(context);
        Activity screen = null;
        try {
            ProfileStore.State previous = store.loadState();
            String selected = store.selected();
            AppSettings original = AppSettings.load(context);
            Profile profile = Profile.parse("anytls://fixture@127.0.0.1:9#DNS-route-fixture").get(0);
            AppSettings settings = new AppSettings();
            settings.updateAuto = false;
            settings.backgroundUpdates = false;
            settings.tunnelMode = "tun";
            settings.ruDirect = false;
            settings.bootstrapDns = "192.0.2.53";
            settings.secureDirectDns = false;
            try {
                ProfileStore.State fixture = new ProfileStore.State();
                fixture.profiles.add(profile);
                store.replaceState(fixture);
                store.select(profile.id);
                settings.save(context);
                require(TunnelService.dnsRouteStatus().isEmpty(), "Disconnected status is not empty");
                context.startForegroundService(new Intent(context, TunnelService.class));
                await(() -> TunnelService.running && !TunnelService.busy);
                if (checkNetworkLoss) {
                    verifyNetworkLoss();
                    verifyClosedNetworkMonitor(context);
                }
                String live = TunnelService.dnsRouteStatus();
                require(live.contains("VPN (TUN)") && live.contains("через VPN · DoH")
                        && live.contains("напрямую · UDP · 192.0.2.53")
                        && !live.contains("правил РФ"), "Live TUN summary does not match applied config");
                settings.secureDirectDns = true;
                settings.save(context);
                require(live.equals(TunnelService.dnsRouteStatus()), "Draft settings changed the live route");
                TunnelService service = liveService();
                runOnMainSync(() -> {
                    service.onStartCommand(new Intent("switch"), 0, 0);
                    service.onStartCommand(new Intent("stop"), 0, 0);
                });
                await(() -> !TunnelService.running && !TunnelService.busy);
                require(TunnelService.dnsRouteStatus().isEmpty(), "Stopped TUN kept a stale route");

                context.startForegroundService(new Intent(context, TunnelService.class));
                await(() -> TunnelService.running && !TunnelService.busy);
                verifyOffMainRevocation();
                require(TunnelService.dnsRouteStatus().isEmpty(), "Revoked TUN kept a stale route");

                settings.tunnelMode = "proxy";
                settings.ruDirect = true;
                String config = ConfigBuilder.build(profile, 0, "", "", settings, store.proxyIdentity(),
                        RussianRules.prepare(context));
                String proxy = DnsRouteStatus.describe(new JSONObject(config));
                require(proxy.contains("Режим локального прокси") && proxy.contains("через прокси · DoH")
                        && proxy.contains("правил РФ напрямую · DoH"), "Proxy / direct DoH summary is incorrect");

                screen = startActivitySync(new Intent(context, SettingsActivity.class)
                        .putExtra("page", "dns").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                View root = screen.getWindow().getDecorView();
                require(UiReleaseTest.desc(root, "Показать маршрут DNS") != null
                        && UiReleaseTest.desc(root, "Тест DNS в браузере") != null, "DNS actions missing from settings");
                Intent browser = DnsRouteStatus.browserTest();
                require(Intent.ACTION_VIEW.equals(browser.getAction())
                        && browser.hasCategory(Intent.CATEGORY_BROWSABLE)
                        && "https://www.dnsleaktest.com/".equals(browser.getDataString()),
                        "Browser test must use the fixed HTTPS endpoint");
            } finally {
                if (TunnelService.running) {
                    context.startService(new Intent(context, TunnelService.class).setAction("stop"));
                    await(() -> !TunnelService.running && !TunnelService.busy);
                }
                if (screen != null) {
                    Activity closing = screen;
                    runOnMainSync(closing::finish);
                }
                store.replaceState(previous);
                store.select(selected);
                original.save(context);
            }
            result.putString("stream", String.join("\n",
                    "PASS live TUN route and disconnected state",
                    "PASS draft changes do not alter the active route",
                    "PASS proxy mode and direct DoH for Russian rules",
                    "PASS DNS settings and fixed external test URL",
                    checkNetworkLoss ? "PASS Android clears and restores the VPN underlying network" : "",
                    checkNetworkLoss ? "PASS a closed network monitor cannot change the replacement TUN" : "",
                    "PASS off-main VPN revocation is queued on the lifecycle thread",
                    "PASS stopping during a switch discards the pending connection",
                    "PASSED " + (checkNetworkLoss ? 8 : 6) + " DNS route checks", ""));
            finish(-1, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAILED " + android.util.Log.getStackTraceString(failure));
            finish(1, result);
        }
    }

    private static TunnelService liveService() throws Exception {
        var current = TunnelService.class.getDeclaredField("current");
        current.setAccessible(true);
        TunnelService service = (TunnelService) current.get(null);
        require(service != null, "Missing live VPN service");
        return service;
    }

    private void verifyOffMainRevocation() throws Exception {
        TunnelService service = liveService();
        runOnMainSync(() -> {
            var callback = new java.util.concurrent.FutureTask<Void>(() -> {
                service.onRevoke();
                return null;
            });
            new Thread(callback, "test-vpn-revocation").start();
            try {
                callback.get(3, java.util.concurrent.TimeUnit.SECONDS);
                require(TunnelService.running && !TunnelService.busy,
                        "Revocation mutated VPN state before the lifecycle thread processed it");
            } catch (Exception failure) {
                throw new AssertionError(failure);
            }
        });
        await(() -> !TunnelService.running && !TunnelService.busy);
    }

    // Run only on a disposable Wi-Fi-only emulator with Wi-Fi initially enabled.
    private void verifyNetworkLoss() throws Exception {
        awaitUnderlying("[0-9]+");
        try {
            shell("svc wifi disable");
            awaitUnderlying("[]");
            require(TunnelService.running, "Losing the advertised network stopped the tunnel");
        } finally {
            shell("svc wifi enable");
        }
        awaitUnderlying("[0-9]+");
    }

    private void verifyClosedNetworkMonitor(Context context) throws Exception {
        var monitor = TunnelService.class.getDeclaredField("networkMonitor");
        monitor.setAccessible(true);
        TunnelService service = liveService();
        var previous = (android.net.ConnectivityManager.NetworkCallback) monitor.get(service);
        var connectivity = context.getSystemService(android.net.ConnectivityManager.class);
        var network = connectivity.getActiveNetwork();
        require(previous != null && network != null, "Missing Wi-Fi monitor fixture");
        long connectedAt = TunnelService.connectedAt;
        context.startForegroundService(new Intent(context, TunnelService.class).setAction("switch"));
        await(() -> TunnelService.running && !TunnelService.busy && TunnelService.connectedAt > connectedAt);
        require(monitor.get(service) != previous, "Replacement TUN reused the previous network monitor");
        previous.onLost(network);
        awaitUnderlying("[0-9]+");
    }

    private void awaitUnderlying(String expected) throws Exception {
        String value = expected.equals("[]") ? "\\[\\]" : "\\[" + expected + "\\]";
        long end = SystemClock.elapsedRealtime() + 15000;
        do {
            if (shell("dumpsys connectivity").lines().anyMatch(line -> line.startsWith("  NetworkAgentInfo")
                    && line.matches(".*Transports: [A-Z_|& ]*\\bVPN\\b.*UnderlyingNetworks: " + value + ".*"))) return;
            Thread.sleep(300);
        } while (SystemClock.elapsedRealtime() < end);
        throw new Exception("VPN underlying networks did not reach " + expected);
    }

    private String shell(String command) throws Exception {
        try (var input = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                getUiAutomation().executeShellCommand(command))) {
            return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static void await(BooleanSupplier ready) throws Exception {
        long end = SystemClock.elapsedRealtime() + 12000;
        while (!ready.getAsBoolean() && SystemClock.elapsedRealtime() < end) Thread.sleep(60);
        require(ready.getAsBoolean(), "VPN state timeout");
    }

    private static void require(boolean condition, String message) throws Exception {
        if (!condition) throw new Exception(message);
    }
}
