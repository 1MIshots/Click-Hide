package app.aster.vpn;

/** Named DoH endpoints preserve TLS verification and the existing proxy detour. */
final class DnsPresets {
    static final String[] KEYS={"cloudflare","google","quad9","custom"};
    static final String[] NAMES={"Cloudflare","Google","Quad9","Свой DNS"};
    static final String[] IPS={"1.1.1.1","8.8.8.8","9.9.9.9"};
    static final String[] HOSTS={"cloudflare-dns.com","dns.google","dns.quad9.net"};
    static String selected(AppSettings settings){for(int i=0;i<IPS.length;i++)if(IPS[i].equals(settings.dnsIp)&&HOSTS[i].equals(settings.dnsName))return KEYS[i];return "custom";}
    static void apply(String key,AppSettings settings){for(int i=0;i<IPS.length;i++)if(KEYS[i].equals(key)){settings.dnsIp=IPS[i];settings.dnsName=HOSTS[i];return;}}
    static String name(AppSettings settings){String key=selected(settings);return NAMES[java.util.Arrays.asList(KEYS).indexOf(key)];}
}
