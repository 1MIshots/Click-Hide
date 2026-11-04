package app.aster.vpn;

import android.content.Intent;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

final class DnsRouteStatus {
    private static final String TEST_URL = "https://www.dnsleaktest.com/";

    static Intent browserTest() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(TEST_URL)).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    static String describe(JSONObject config) {
        JSONArray inbounds = config.optJSONArray("inbounds");
        boolean tun = false;
        if (inbounds != null) for (int i = 0; i < inbounds.length(); i++) {
            JSONObject inbound = inbounds.optJSONObject(i);
            if (inbound != null && "tun".equals(inbound.optString("type"))) tun = true;
        }
        StringBuilder result = new StringBuilder(tun ? "Режим VPN (TUN)" : "Режим локального прокси");
        JSONObject dns = config.optJSONObject("dns");
        JSONArray servers = dns == null ? null : dns.optJSONArray("servers");
        if (servers != null) for (int i = 0; i < servers.length(); i++) {
            JSONObject server = servers.optJSONObject(i);
            if (server == null) continue;
            String type = server.optString("type");
            String transport = "https".equals(type) ? "DoH" : "udp".equals(type) ? "UDP" : type;
            JSONObject tls = server.optJSONObject("tls");
            String endpoint = server.optString("server");
            if (tls != null && !tls.optString("server_name").isEmpty()) {
                endpoint = tls.optString("server_name") + " (" + endpoint + ")";
            }
            switch (server.optString("tag")) {
                case "remote":
                    result.append(tun ? "\nОсновной DNS через VPN · " : "\nОсновной DNS через прокси · ")
                            .append(transport).append(" · ").append(endpoint);
                    break;
                case "bootstrap":
                    result.append("\nBootstrap ядра ClickHide напрямую · ").append(transport).append(" · ").append(endpoint);
                    break;
                case "ru-dns":
                    result.append("\nDNS для правил РФ напрямую · ").append(transport).append(" · ").append(endpoint);
                    break;
            }
        }
        return result.toString();
    }
}
