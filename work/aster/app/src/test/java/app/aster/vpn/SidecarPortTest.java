package app.aster.vpn;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicInteger;

public final class SidecarPortTest extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try (ServerSocket busy = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            Thread foreign = new Thread(() -> serveOpenProxy(busy), "fixture-foreign-socks");
            foreign.setDaemon(true);
            foreign.start();
            Profile xray = Profile.parse("vless://a8b77547-1193-4013-b19c-e7557a9aefc1@127.0.0.1:9?security=tls&type=tcp&sni=localhost").get(0);
            Profile mieru = Profile.parse("mierus://fixture:fixture@127.0.0.1?port=12345&protocol=TCP").get(0);
            for (Profile profile : new Profile[]{xray, mieru}) {
                AtomicInteger attempts = new AtomicInteger();
                try (Sidecar sidecar = new Sidecar(getTargetContext())) {
                    sidecar.start(profile, new AppSettings(), () ->
                            attempts.incrementAndGet() == 1 ? busy.getLocalPort() : freePort());
                    if (attempts.get() != 2 || sidecar.port == busy.getLocalPort() || !sidecar.alive()) {
                        throw new IOException("Occupied port was not retried for " + profile.protocol);
                    }
                }
            }
            AtomicInteger attempts = new AtomicInteger();
            try (Sidecar sidecar = new Sidecar(getTargetContext())) {
                try {
                    sidecar.start(xray, new AppSettings(), () -> {
                        attempts.incrementAndGet();
                        return busy.getLocalPort();
                    });
                    throw new IllegalStateException("Foreign SOCKS accepted");
                } catch (IOException expected) {
                    if (attempts.get() != 3 || sidecar.alive()) throw expected;
                }
            }
            result.putString("stream", "PASS Xray and Mieru retried occupied port\nPASS foreign SOCKS rejected after three attempts\n");
            finish(-1, result);
        } catch (Exception failure) {
            result.putString("stream", "FAILED " + failure);
            finish(1, result);
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private static void serveOpenProxy(ServerSocket listener) {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept()) {
                socket.setSoTimeout(1000);
                DataInputStream in = new DataInputStream(socket.getInputStream());
                OutputStream out = socket.getOutputStream();
                in.readFully(new byte[3]);
                out.write(new byte[]{5, 2});
                in.readUnsignedByte();
                in.readFully(new byte[in.readUnsignedByte()]);
                in.readFully(new byte[in.readUnsignedByte()]);
                out.write(new byte[]{1, 0});
            } catch (IOException ignored) {}
        }
    }
}
