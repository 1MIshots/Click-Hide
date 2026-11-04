package app.aster.vpn;

import android.net.Uri;
import android.util.Base64;
import java.security.MessageDigest;
import java.util.*;

/** Self-contained encrypted links, no upload service. Chunked QR has a bounded collector. */
final class BackupLink {
    private static final int MAX_ENCRYPTED = 64 * 1024;
    private static final int MAX_PAYLOAD = (MAX_ENCRYPTED * 4 + 2) / 3;
    static final int MAX_TEXT=131072,CHUNK=1200,MAX_PARTS=(MAX_PAYLOAD+CHUNK-1)/CHUNK;
    private static final String PREFIX="clickhide://backup#";
    static boolean isBackup(String text){return text!=null&&text.trim().startsWith(PREFIX);}
    static String encode(byte[] encrypted)throws Exception{if(encrypted.length>MAX_ENCRYPTED)throw new Exception("Для такой большой копии используйте экспорт в файл");return PREFIX+Base64.encodeToString(encrypted,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);}
    static byte[] decode(String text)throws Exception{
        if(text==null||text.length()>MAX_TEXT||!isBackup(text))throw new Exception("Нужна ссылка резервной копии ClickHide");String value=text.trim().substring(PREFIX.length());
        if(value.length()>MAX_PAYLOAD)throw new Exception("Некорректный размер копии");
        if(!value.matches("[A-Za-z0-9_-]+"))throw new Exception("Ссылка резервной копии повреждена");byte[] bytes=Base64.decode(value,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
        if(bytes.length<50||bytes.length>MAX_ENCRYPTED)throw new Exception("Некорректный размер копии");return bytes;
    }
    private static String digest(String text)throws Exception{
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII));StringBuilder out=new StringBuilder();for(int i=0;i<12;i++)out.append(String.format(Locale.ROOT,"%02x",hash[i]));return out.toString();
    }
    static List<String> frames(byte[] encrypted)throws Exception{
        String link=encode(encrypted);if(link.length()<=CHUNK)return Collections.singletonList(link);String data=link.substring(PREFIX.length());int count=(data.length()+CHUNK-1)/CHUNK;
        if(count>MAX_PARTS)throw new Exception("Для этой копии используйте файл или ссылку: требуется слишком много QR-кодов");String id=digest(data);List<String> result=new ArrayList<>();
        for(int i=0;i<count;i++)result.add("clickhide://backup-part?id="+id+"&i="+i+"&n="+count+"#"+data.substring(i*CHUNK,Math.min(data.length(),(i+1)*CHUNK)));return result;
    }
    static final class Collector {
        private String id;private String[] parts;private int received;
        int received(){return received;}int count(){return parts==null?0:parts.length;}
        String accept(String value)throws Exception{
            if(isBackup(value)){decode(value);return value;}if(value==null||value.length()>CHUNK+160)throw new Exception("Нужен QR-код резервной копии");
            Uri uri=Uri.parse(value);if(!"clickhide".equals(uri.getScheme())||!"backup-part".equals(uri.getHost())||uri.getUserInfo()!=null||uri.getPort()!=-1)throw new Exception("Нужен QR-код резервной копии");
            String incoming=uri.getQueryParameter("id"),part=uri.getFragment();int index,total;try{index=Integer.parseInt(uri.getQueryParameter("i"));total=Integer.parseInt(uri.getQueryParameter("n"));}catch(Exception invalid){throw new Exception("Некорректная часть QR");}
            if(incoming==null||!incoming.matches("[a-f0-9]{24}")||total<2||total>MAX_PARTS||index<0||index>=total||part==null||part.length()>CHUNK||!part.matches("[A-Za-z0-9_-]+"))throw new Exception("Некорректная часть QR");
            if ((index < total-1 && part.length() != CHUNK)
                    || (index == total-1 && (total-1)*CHUNK + part.length() > MAX_PAYLOAD)) {
                throw new Exception("Некорректная длина части QR");
            }
            if(id!=null&&(!id.equals(incoming)||parts.length!=total))throw new Exception("Это QR другой копии. Завершите сканирование текущей или откройте сканер заново.");
            if(id==null){id=incoming;parts=new String[total];}if(parts[index]==null){parts[index]=part;received++;}else if(!parts[index].equals(part))throw new Exception("Часть QR повреждена");
            if(received<parts.length)return null;
            String data=String.join("",parts), expected=id;
            id=null;parts=null;received=0;
            if(!digest(data).equals(expected))throw new Exception("QR-копия повреждена. Просканируйте части заново.");
            String link=PREFIX+data;decode(link);return link;
        }
    }
}
