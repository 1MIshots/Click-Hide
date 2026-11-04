package app.aster.vpn;

import android.content.Context;
import io.nekohasekai.libbox.Libbox;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.function.Consumer;
import java.util.*;

/** Optional bundled rules. Runtime installation uses only assets, never the network. */
final class RussianRules {
    static final String GEOIP="geoip-ru.srs",GEOSITE="geosite-category-ru.srs";
    static final String GOSUSLUGI="ru.gosuslugi.gosuslugi";
    static Set<String> directDomains(AppSettings settings)throws Exception{Set<String> domains=new LinkedHashSet<>(Arrays.asList("ru","xn--p1ai"));for(String domain:settings.ruDirectDomains)domains.add(NetworkRules.domain(domain));return domains;}
    static Set<String> bypassApps(Context context,AppSettings settings){return Collections.emptySet();}
    interface Source { InputStream open(String name)throws IOException; }
    static final class Installed {
        final File geoip,geosite;
        Installed(File directory){geoip=new File(directory,GEOIP).getAbsoluteFile();geosite=new File(directory,GEOSITE).getAbsoluteFile();}
        boolean available(){return geoip.isFile()&&geoip.canRead()&&geoip.length()>0&&geosite.isFile()&&geosite.canRead()&&geosite.length()>0;}
    }
    static Installed prepare(Context context){
        try{String version=AppInfo.VERSION+":"+context.getPackageManager().getPackageInfo(context.getPackageName(),0).lastUpdateTime;
            return install(new File(context.getFilesDir(),"rules"),version,name->context.getAssets().open("rules/"+name),RussianRules::warning);
        }catch(Exception unavailable){warning("Локальные российские правила недоступны. VPN будет работать без обхода российских сайтов.");return null;}
    }
    static synchronized Installed install(File directory,String version,Source assets,Consumer<String> warn){
        File marker=new File(directory,"ru-assets.version");Installed files=new Installed(directory);
        try{
            if(files.available()&&marker.isFile()&&version.equals(new String(Files.readAllBytes(marker.toPath()),StandardCharsets.UTF_8)))return files;
            if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Rules directory");
            // The marker is committed only after both copies succeed. Old cached files
            // cannot silently stand in for a missing asset from a newer APK.
            Files.deleteIfExists(marker.toPath());
            for(String name:new String[]{GEOIP,GEOSITE})try(InputStream in=assets.open(name)){copy(in,new File(directory,name));}
            try(InputStream in=new ByteArrayInputStream(version.getBytes(StandardCharsets.UTF_8))){copy(in,marker);}
            return files;
        }catch(Exception unavailable){warn.accept("Локальные российские правила не установлены. Добавьте оба файла .srs в assets/rules; VPN работает без обхода российских сайтов.");return null;}
    }
    private static void copy(InputStream in,File target)throws IOException{
        File temporary=File.createTempFile("ru-rules-",".tmp",target.getParentFile());
        try{
            long length=0;try(FileOutputStream out=new FileOutputStream(temporary)){byte[] buffer=new byte[32768];int count;while((count=in.read(buffer))!=-1){out.write(buffer,0,count);length+=count;}out.getFD().sync();}if(length==0)throw new IOException("Empty rule asset");
            try{Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException unavailable){Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temporary.toPath());}
    }
    static String checkedConfig(Profile profile,int sidecarPort,String user,String password,AppSettings preferences,ProfileStore.ProxyIdentity identity,Installed files,Consumer<String> warn)throws Exception{
        String config=ConfigBuilder.build(profile,sidecarPort,user,password,preferences,identity,files);
        try{Libbox.checkConfig(config);return config;}catch(Exception invalid){
            if(!preferences.ruDirect||files==null)throw invalid;
            warn.accept("Российские правила не прошли проверку ядра. VPN будет работать без обхода российских сайтов.");
            try{Files.deleteIfExists(new File(files.geoip.getParentFile(),"ru-assets.version").toPath());}catch(IOException ignored){}
            String fallback=ConfigBuilder.build(profile,sidecarPort,user,password,preferences,identity,null);Libbox.checkConfig(fallback);return fallback;
        }
    }
    static void warning(String value){String message="Предупреждение: "+value;android.util.Log.w("ClickHide",message);TunnelService.log(message);}
}
