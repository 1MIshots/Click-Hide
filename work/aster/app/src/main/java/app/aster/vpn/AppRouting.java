package app.aster.vpn;

import java.util.*;
import java.util.regex.Pattern;

/** Package names only: never import shell commands, paths or application permissions. */
final class AppRouting {
    static void migrate(AppSettings s,int version){
        if(version<9){String mode=s.appMode.equals("off")?s.appProxyMode:s.appMode;s.defaultAppRoute=mode.equals("include")?"direct":"vpn";if(mode.equals("include"))s.vpnPackages.addAll(s.packages);else s.directPackages.addAll(s.packages);}
    }
    static void prepare(AppSettings s)throws Exception{
        if(!s.defaultAppRoute.equals("vpn")&&!s.defaultAppRoute.equals("direct"))throw new Exception("Выберите маршрут для остальных приложений");
        if(s.directPackages.isEmpty()&&s.vpnPackages.isEmpty()){if(s.appMode.equals("include")){s.defaultAppRoute="direct";s.vpnPackages.addAll(s.packages);}else s.directPackages.addAll(s.packages);}
        validate(s.directPackages);validate(s.vpnPackages);Set<String> overlap=new HashSet<>(s.directPackages);overlap.retainAll(s.vpnPackages);if(!overlap.isEmpty())throw new Exception("Приложение не может одновременно идти напрямую и через VPN");
        if(!s.appMode.equals("off")){s.appMode=s.defaultAppRoute.equals("direct")?"include":"exclude";s.packages=new LinkedHashSet<>(s.appMode.equals("include")?s.vpnPackages:s.directPackages);}
        if(!s.appMode.equals("off")&&s.defaultAppRoute.equals("vpn")&&!s.vpnPackages.isEmpty()&&android.os.Build.VERSION.SDK_INT<29)throw new Exception("Приоритетный маршрут отдельных приложений через VPN требует Android 10 или новее");
    }
    static void validateInstalled(android.content.Context context,AppSettings s)throws Exception{if(s.appMode.equals("off"))return;Map<Integer,String> owners=new HashMap<>();for(Set<String> list:Arrays.asList(s.directPackages,s.vpnPackages))for(String name:list){int uid;try{uid=context.getPackageManager().getApplicationInfo(name,0).uid;}catch(android.content.pm.PackageManager.NameNotFoundException missing){continue;}String route=list==s.directPackages?"direct":"vpn";String previous=owners.put(uid,route);if(previous!=null&&!previous.equals(route))throw new Exception("Приложения с общим системным ID должны использовать один маршрут");}}
    static String route(AppSettings s,String name){return s.directPackages.contains(name)?"direct":s.vpnPackages.contains(name)?"vpn":"default";}
    private static final Pattern PACKAGE=Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*");
    static void validate(Set<String> packages)throws Exception {
        if(packages.size()>2000)throw new Exception("В списке может быть до 2000 приложений");
        for(String name:packages)if(name.length()>255||!PACKAGE.matcher(name).matches())throw new Exception("Некорректное имя пакета приложения");
    }
    static Set<String> parse(String text)throws Exception {
        if(text==null||text.length()>512*1024)throw new Exception("Список приложений слишком большой");
        Set<String> result=new LinkedHashSet<>();
        for(String item:text.split("[\\s,;]+"))if(!item.isEmpty())result.add(item);
        validate(result);return result;
    }
    static String export(Set<String> packages){List<String> sorted=new ArrayList<>(packages);Collections.sort(sorted);return String.join("\n",sorted);}
}
