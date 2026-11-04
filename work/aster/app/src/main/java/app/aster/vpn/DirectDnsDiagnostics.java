package app.aster.vpn;

import java.util.Locale;
import java.util.regex.Pattern;

/** Only resolution failures warrant suggesting the opt-in direct DoH switch. */
final class DirectDnsDiagnostics {
    static final String HINT="Не удалось получить адрес сервера через DoH. Попробуйте выключить «Шифровать прямой DNS» в Настройках → Соединение → DNS";
    private static final Pattern DNS=Pattern.compile("dns|lookup|resolv|unknownhost|no such host|name or service not known|nodename nor servname|разрешени[ея] им[её]н"),
        FAILURE=Pattern.compile("fail|error|timeout|timed out|deadline exceeded|refused|unreachable|no such host|unknownhost|nxdomain|servfail|name or service not known|nodename nor servname|ошиб|не удалось");
    static boolean failure(String message){String text=message==null?"":message.toLowerCase(Locale.ROOT);return DNS.matcher(text).find()&&FAILURE.matcher(text).find();}
    static boolean bootstrapFailure(String message,String host){String text=message==null?"":message.toLowerCase(Locale.ROOT);return failure(text)&&(text.contains("bootstrap")||host!=null&&!host.isEmpty()&&text.contains(host.toLowerCase(Locale.ROOT)));}
    static String causes(Throwable error){StringBuilder text=new StringBuilder();for(int i=0;error!=null&&i<8;i++,error=error.getCause())text.append(error.getClass().getSimpleName()).append(": ").append(error.getMessage()).append('\n');return text.toString();}
}
