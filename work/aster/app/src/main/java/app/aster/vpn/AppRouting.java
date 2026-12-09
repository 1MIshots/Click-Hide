package app.aster.vpn;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.util.*;
import java.util.regex.Pattern;

/** Package names only: never import shell commands, paths or application permissions. */
final class AppRouting {
    private static final Set<String> DIRECT_DEFAULTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "ru.oneme.app", "ru.gosuslugi.gosuslugi", "ru.yandex.music", "com.yandex.browser",
            "com.vkontakte.android", "ru.ozon.app.android", "com.wildberries.ru", "com.avito.android",
            "com.gnivts.selfemployed", "ru.yandex.yandexmaps", "ru.dublgis.dgismobile", "ru.yandex.taxi",
            "ru.vk.store",
            "ru.beru.android" /* Яндекс Маркет */,
            "ru.foodfox.client" /* Яндекс Еда */,
            "ru.sbcs.store" /* Самокат */,
            "ru.pyaterochka.app.browser" /* Пятёрочка */,
            "ru.tander.magnit" /* Магнит */,
            "com.icemobile.lenta.prod" /* Лента */,
            "com.apegroup.mcdonaldsrussia" /* Вкусно — и точка */,
            "com.vk.vkvideo" /* VK Видео */,
            "com.uma.musicvk" /* VK Музыка */,
            "ru.rutube.app" /* Rutube */,
            "ru.ok.android" /* Одноклассники */,
            "ru.zen.android" /* Дзен */,
            "ru.kinopoisk" /* Кинопоиск */,
            "ru.ivi.client" /* Иви */,
            "ru.more.play" /* Okko */,
            "com.sdkit.search.app" /* ГигаЧат */,
            "ru.mts.mymts" /* МТС */,
            "ru.megafon.mlk" /* МегаФон */,
            "ru.beeline.services" /* Билайн */,
            "ru.tele2.mytele2" /* t2 / Tele2 */,
            "com.dartit.RTcabinet" /* Ростелеком */,
            "ru.yota.android" /* Yota */,
            "ru.filit.motiv.app" /* Мотив */,
            "ru.sber.telecom" /* СберМобайл */,
            "ru.megamarket.marketplace" /* Мегамаркет */,
            "ru.goods.marketplace" /* Мегамаркет — предыдущий пакет */,
            "com.logistic.sdek" /* СДЭК */,
            "ru.vkusvill" /* ВкусВилл */,
            "ru.myauchan.droid" /* Ашан */,
            "ru.perekrestok.app" /* Перекрёсток */,
            "ru.burgerking" /* Бургер Кинг */,
            "ru.dodopizza.app" /* Додо Пицца */,
            "ru.gosuslugi.goskey" /* Госключ */)));

    static Set<String> automaticDirect(Context context, AppSettings settings) {
        if(!settings.automaticDirectApps)return Collections.emptySet();
        PackageManager manager=context.getPackageManager();
        Set<String> names=new LinkedHashSet<>(DIRECT_DEFAULTS);
        names.addAll(settings.vpnPackages);
        List<ApplicationInfo> installed=new ArrayList<>();
        for(String name:names)try{installed.add(manager.getApplicationInfo(name,0));}
        catch(PackageManager.NameNotFoundException missing){}
        return automaticDirect(installed,settings.vpnPackages);
    }

    static Set<String> automaticDirect(Collection<ApplicationInfo> installed, Set<String> vpn) {
        if(installed.isEmpty())return Collections.emptySet();
        Set<Integer> vpnUids=new HashSet<>();
        for(ApplicationInfo app:installed)if(vpn.contains(app.packageName))vpnUids.add(app.uid);
        Set<String> result=new LinkedHashSet<>();
        for(ApplicationInfo app:installed)
            if(DIRECT_DEFAULTS.contains(app.packageName)&&!vpnUids.contains(app.uid))result.add(app.packageName);
        return result;
    }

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
