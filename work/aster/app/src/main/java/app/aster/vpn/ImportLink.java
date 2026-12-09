package app.aster.vpn;
import android.net.Uri;
import java.net.*;
import java.util.*;

/** A deep link is data to import, never an arbitrary Android intent to execute. */
final class ImportLink {
    final String value;final boolean subscription;
    private ImportLink(String value,boolean subscription){this.value=value;this.subscription=subscription;}
    static ImportLink parse(String input)throws Exception{
        if(input==null)throw new Exception("Вставьте ссылку подписки или сервера");String value=input.trim().replace("\uFEFF","").replace("\\://","://");if(value.isEmpty()||value.length()>131072)throw new Exception("Ссылка пуста или слишком длинная");
        for(int depth=0;depth<3;depth++){
            String lower=value.toLowerCase(Locale.ROOT);
            if(lower.startsWith("intent://")){
                int marker=value.indexOf("#Intent;");
                if(marker<0||!validIntentFields(value.substring(marker+8)))throw new Exception("Этот QR предназначен для другого приложения");
                value="clickhide"+value.substring(6,marker);continue;
            }
            if(lower.startsWith("clickhide:")||lower.startsWith("happ:")||lower.startsWith("incy:")){
                Uri uri=Uri.parse(value);String command=uri.getHost();if(uri.isOpaque()||command==null||!command.equalsIgnoreCase(uri.getEncodedAuthority()))throw new Exception("Некорректная ссылка добавления");
                if(!Arrays.asList("import","add","add-subscription","add-profile").contains(command.toLowerCase(Locale.ROOT)))throw new Exception("Нужен QR с HTTPS-ссылкой подписки или обычной ссылкой сервера");
                String nested=null;
                String path=uri.getEncodedPath();
                if(path!=null&&path.length()>1){int start=value.indexOf('/',value.indexOf("://")+3);nested=value.substring(start+1);if(!nested.matches("(?i)^(https|vless|trojan|tuic|anytls|naive\\+https|naive\\+quic|hy2|hysteria2|mieru|mierus)://.*"))nested=Uri.decode(nested);}
                else {
                    List<String> urls=uri.getQueryParameters("url"), configs=uri.getQueryParameters("config");
                    if(urls.size()+configs.size()>1)throw new Exception("Укажите один адрес для импорта");
                    if(!urls.isEmpty())nested=urls.get(0);else if(!configs.isEmpty())nested=configs.get(0);
                }
                if(nested==null||nested.isEmpty())throw new Exception("В ссылке нет адреса подписки");value=nested.trim();continue;
            }
            if(lower.startsWith("https://"))return new ImportLink(subscriptionUrl(value),true);
            if(lower.matches("^(vless|trojan|tuic|anytls|naive\\+https|naive\\+quic|hy2|hysteria2|mieru|mierus)://.*"))return new ImportLink(value,false);
            throw new Exception("Нужна HTTPS-ссылка подписки или поддерживаемая ссылка сервера");
        }
        throw new Exception("Слишком много вложенных ссылок");
    }
    private static boolean validIntentFields(String fields) {
        String scheme=null, packageName=null;
        for(String field:fields.split(";")){
            if(field.startsWith("scheme=")){if(scheme!=null)return false;scheme=field.substring(7);}
            if(field.startsWith("package=")){if(packageName!=null)return false;packageName=field.substring(8);}
        }
        return "clickhide".equals(scheme)&&("app.aster.vpn".equals(packageName)||"ru.clickhide.click".equals(packageName));
    }
    static String subscriptionUrl(String input)throws Exception{
        String value=input.trim();if(value.length()>8192||value.matches("(?s).*[\\p{Cntrl}].*"))throw new Exception("Некорректный адрес подписки");URL url=new URL(value);url.toURI();if(!url.getProtocol().equalsIgnoreCase("https")||url.getHost().isEmpty()||url.getUserInfo()!=null||url.getPort()==0||url.getPort()>65535)throw new Exception("Нужна HTTPS-ссылка подписки без логина и пароля");int fragment=value.indexOf('#');return fragment<0?value:value.substring(0,fragment);
    }
    static String key(String input)throws Exception{
        URL url=new URL(subscriptionUrl(input));String host=url.getHost().toLowerCase(Locale.ROOT);if(!host.contains(":"))host=IDN.toASCII(host);if(host.endsWith("."))host=host.substring(0,host.length()-1);String path=new URI(null,null,url.getPath().isEmpty()?"/":url.getPath(),null).normalize().getRawPath();
        // Constructing a URI from the raw path escapes percent signs; retain original escapes.
        path=path.replace("%25","%");path=unreserved(path);if(path.matches("/(?:api/)?sub/[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}/?"))path=path.replaceFirst("^/api/sub/","/sub/").replaceFirst("/$","").toLowerCase(Locale.ROOT);
        return "https://"+host+(url.getPort()<0||url.getPort()==443?"":":"+url.getPort())+path+(url.getQuery()==null?"":"?"+unreserved(url.getQuery()));
    }
    private static String unreserved(String value){StringBuilder out=new StringBuilder();for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c=='%'&&i+2<value.length())try{int b=Integer.parseInt(value.substring(i+1,i+3),16);if(b>='a'&&b<='z'||b>='A'&&b<='Z'||b>='0'&&b<='9'||"-._~".indexOf(b)>=0)out.append((char)b);else out.append(String.format(Locale.ROOT,"%%%02X",b));i+=2;continue;}catch(Exception ignored){}out.append(c);}return out.toString();}
}
