package app.aster.vpn;

import android.content.Context;
import org.json.*;
import java.net.*;
import java.util.*;

/** User preferences contain no profile passwords or installation identity. */
public final class AppSettings {
    public String theme="dark",appMode="off",stack="gvisor",dnsIp="8.8.8.8",dnsName="dns.google",bootstrapDns="8.8.8.8",dnsStrategy="ipv4_only",fingerprint="",logLevel="events",defaultUserAgent="";
    public Set<String> packages=new LinkedHashSet<>();
    public String appProxyMode="exclude",defaultAppRoute="vpn";
    public Set<String> directPackages=new LinkedHashSet<>(),vpnPackages=new LinkedHashSet<>();
    public boolean automaticDirectApps=true;
    public boolean batterySaver=true;
    public boolean hideSystemApps=true,subscriptionReminders=true,notifyProviderUpdates=false,updateOnLaunch=true,pingOnLaunch=false,pingOnUpdate=false;
    public boolean ipv6=false,strictRoute=true,sniff=true,bypassLan=false,disconnectOnLock=true,memoryMonitor=false,pingAuto=false,providerSettings=true,backgroundUpdates=true,tcpFastOpen=false;
    public boolean ruDirect=true;
    public boolean secureDirectDns=false;
    /** Retained only to read old backups; the removed per-app bypass is always disabled. */
    @Deprecated public boolean ruGovBypass=false;
    public Set<String> ruDirectDomains=new LinkedHashSet<>(Arrays.asList("gosuslugi.ru","2ip.io"));
    public int mtu=1400,pingTimeout=2000,pingRounds=1,pingInterval=60,logHours=1,rating=0,defaultRefreshHours=1;
    public int proxyPingTimeout=5000;
    public String pingDisplay="time";
    public String pingMethod="http",pingUrl="https://www.gstatic.com/generate_204",tunnelMode="tun",updateUrl="https://click.cs2-stats.ru/updates/latest.json",updateMirrorUrl="";
    public boolean proxyBindLan=false,socksAuth=true,httpAuth=true,keepAwake=false,speedNotification=false,routingEnabled=false,blockUdp=false,routeOnly=true,fragmentEnabled=false,muxEnabled=false,updateAuto=true;
    public int socksPort=10808,httpPort=10809,fragmentMin=100,fragmentMax=200,fragmentDelayMin=10,fragmentDelayMax=20,muxTcp=8,muxUdp=16,xrayIdle=300,xrayBufferKB=0,udpTimeout=0,memoryLimitMB=0,updateIntervalHours=24;
    public Set<String> excludedRoutes=new LinkedHashSet<>(),directDomains=new LinkedHashSet<>(),proxyDomains=new LinkedHashSet<>(),blockDomains=new LinkedHashSet<>();
    public boolean noiseEnabled=false;
    public String fragmentPackets="tlshello",noiseType="rand",noisePacket="1-8192",muxQuic="reject";
    public int fragmentSplitMin=100,fragmentSplitMax=200,noiseDelayMin=10,noiseDelayMax=16;
    public int settingsVersion=9;
    public String accent="mint",connectionPosition="bottom";
    public int textScale=100;
    public boolean dynamicColors=false,haptics=true;
    public int cornerRadius=20,serverTextSize=15;
    public boolean compactServers=true,showAnnouncement=true,showConnectionHint=false;
    public String customAccent="#41E6BD",connectionStyle="gradient",appIcon="classic";
    public boolean reduceMotion=false;
    public static AppSettings load(Context context){AppSettings settings;try{settings=read(new JSONObject(context.getSharedPreferences("clickhide.settings",0).getString("settings","{}")));}catch(Exception invalid){settings=new AppSettings();}Appearance.applyGlobal(settings);return settings;}
    public void save(Context context)throws Exception{if(SettingsReset.inProgress)throw new Exception("Приложение сбрасывается");validate();if(!context.getSharedPreferences("clickhide.settings",0).edit().putString("settings",json().toString()).commit())throw new Exception("Настройки не сохранены");Appearance.applyGlobal(this);AppIcons.apply(context,appIcon);new ProfileStore(context).applyProviderDefaults(this);SubscriptionUpdater.schedule(context);UpdateJob.schedule(context);SubscriptionReminders.requestCheck(context);}
    public static void reset(Context context)throws Exception{new AppSettings().save(context);}
    public void recommended(){ruDirect=true;ruGovBypass=false;secureDirectDns=false;connectionPosition="bottom";pingMethod="http";disconnectOnLock=true;memoryLimitMB=0;ipv6=false;DnsPresets.apply("google",this);bootstrapDns="8.8.8.8";}
    static AppSettings forProbe(JSONObject value){AppSettings settings=read(value);settings.pingUrl=value.optString("pingUrl",settings.pingUrl);settings.pingRounds=value.optInt("pingRounds",1);return settings;}
    public JSONObject json()throws JSONException{JSONObject result=new JSONObject();try{for(java.lang.reflect.Field f:AppSettings.class.getFields()){if(java.lang.reflect.Modifier.isStatic(f.getModifiers()))continue;Object value=f.get(this);result.put(f.getName(),value instanceof Set?new JSONArray((Set<?>)value):value);}}catch(IllegalAccessException failure){throw new JSONException("Cannot serialize settings");}return result;}
    public static AppSettings read(JSONObject o){AppSettings settings=new AppSettings();try{for(java.lang.reflect.Field f:AppSettings.class.getFields()){if(java.lang.reflect.Modifier.isStatic(f.getModifiers())||!o.has(f.getName()))continue;String key=f.getName();if(f.getType()==String.class)f.set(settings,o.optString(key,(String)f.get(settings)));else if(f.getType()==int.class)f.setInt(settings,o.optInt(key,f.getInt(settings)));else if(f.getType()==boolean.class)f.setBoolean(settings,o.optBoolean(key,f.getBoolean(settings)));else if(Set.class.isAssignableFrom(f.getType())){JSONArray a=o.optJSONArray(key);if(a!=null){Set<String> values=new LinkedHashSet<>();for(int i=0;i<a.length();i++)values.add(a.optString(i));f.set(settings,values);}}}}catch(IllegalAccessException ignored){}
        if(o.optInt("settingsVersion",0)<6)settings.updateAuto=true;
        // Existing saved preferences keep the previous opt-in policy; an empty object
        // represents a fresh installation and uses the new recommended defaults.
        if(o.length()>0&&!o.has("ruDirect"))settings.ruDirect=false;
        if(o.optInt("settingsVersion",0)<8)settings.appMode="off";
        AppRouting.migrate(settings,o.optInt("settingsVersion",0));settings.settingsVersion=9;settings.ruGovBypass=false;
        if(android.os.Build.VERSION.SDK_INT<31)settings.dynamicColors=false;
        if(Distribution.PLAY&&settings.tunnelMode.equals("proxy"))settings.tunnelMode="tun";
        settings.serverTextSize=15;settings.compactServers=true;settings.showAnnouncement=true;settings.showConnectionHint=false;settings.pingRounds=1;settings.pingAuto=false;settings.routingEnabled=false;settings.excludedRoutes.clear();settings.directDomains.clear();settings.proxyDomains.clear();settings.blockDomains.clear();settings.defaultUserAgent="";settings.updateUrl=AppInfo.UPDATE_URL;settings.updateMirrorUrl="";settings.updateIntervalHours=24;
        return settings;}
    public void validate()throws Exception{
        if(Distribution.PLAY&&tunnelMode.equals("proxy"))throw new Exception("Выберите режим с VPN");
        ruGovBypass=false;
        AppRouting.prepare(this);AppRouting.validate(packages);if(!Arrays.asList("exclude","include").contains(appProxyMode))throw new Exception("Некорректный режим прокси по приложениям");
        if(!Arrays.asList(Appearance.THEMES).contains(theme)||!Arrays.asList("off","include","exclude").contains(appMode)||!Arrays.asList("gvisor","system","mixed").contains(stack))throw new Exception("Некорректный режим приложения или туннеля");
        if(!Arrays.asList("bottom","card").contains(connectionPosition)||!Arrays.asList(90,100,110).contains(textScale))throw new Exception("Некорректные параметры интерфейса");
        if(!Arrays.asList(Appearance.ACCENTS).contains(accent)&&!accent.equals(Appearance.CUSTOM)||!customAccent.matches("#[0-9A-Fa-f]{6}")||!Arrays.asList(Appearance.BUTTON_STYLES).contains(connectionStyle)||!Arrays.asList(AppIcons.KEYS).contains(appIcon)||!Arrays.asList(12,20,28).contains(cornerRadius)||serverTextSize<13||serverTextSize>17)throw new Exception("Некорректные параметры оформления");
        if(!Arrays.asList("ipv4_only","prefer_ipv4","prefer_ipv6").contains(dnsStrategy)||!Arrays.asList("","chrome","firefox","safari","ios","android","random").contains(fingerprint)||!Arrays.asList("none","errors","events","diagnostic").contains(logLevel))throw new Exception("Некорректные параметры сети");
        if(mtu<1280||mtu>9000)throw new Exception("MTU: от 1280 до 9000");if(pingTimeout<500||pingTimeout>10000||pingRounds<1||pingRounds>5||pingInterval<15||pingInterval>3600)throw new Exception("Пинг: таймаут 500–10000 мс, 1–5 попыток, интервал 15–3600 с");
        if(proxyPingTimeout<5000||proxyPingTimeout>15000||!Arrays.asList("time","status","both").contains(pingDisplay))throw new Exception("Прокси-пинг: таймаут от 5 до 15 секунд; проверьте вид результата");
        if(logHours<1||logHours>8760||rating<0||rating>5||defaultRefreshHours<1||defaultRefreshHours>168)throw new Exception("Некорректный интервал или оценка");
        if(!Arrays.asList("tcp","http","head").contains(pingMethod)||!Arrays.asList("tun","both","proxy").contains(tunnelMode))throw new Exception("Некорректный метод пинга или режим туннеля");NetworkRules.webUrl(pingUrl,false);
        if(!updateUrl.isEmpty())NetworkRules.webUrl(updateUrl,true);if(!updateMirrorUrl.isEmpty())NetworkRules.webUrl(updateMirrorUrl,true);if(updateIntervalHours<1||updateIntervalHours>168)throw new Exception("Проверка обновлений: 1–168 часов");
        if(socksPort<1024||socksPort>65535||httpPort<1024||httpPort>65535||socksPort==httpPort)throw new Exception("Порты SOCKS5/HTTP: разные значения от 1024 до 65535");if(proxyBindLan&&(!socksAuth||!httpAuth))throw new Exception("Для доступа из локальной сети включите авторизацию SOCKS5 и HTTP");
        if(fragmentMin<1||fragmentMax<fragmentMin||fragmentMax>4096||fragmentDelayMin<0||fragmentDelayMax<fragmentDelayMin||fragmentDelayMax>1000)throw new Exception("Параметры фрагментации: длина 1–4096 байт, задержка 0–1000 мс");
        if(muxTcp< -1||muxTcp>128||muxUdp< -1||muxUdp>1024||xrayIdle<10||xrayIdle>86400||xrayBufferKB<0||xrayBufferKB>1024||udpTimeout<0||udpTimeout>86400||memoryLimitMB<0||(memoryLimitMB>0&&memoryLimitMB<40)||memoryLimitMB>2048)throw new Exception("Некорректные лимиты соединений или памяти");
        if(!Arrays.asList("tlshello","1-3","1-5").contains(fragmentPackets)||!Arrays.asList("reject","allow","skip").contains(muxQuic)||!Arrays.asList("rand","str","hex","base64").contains(noiseType))throw new Exception("Некорректный режим Xray");
        if(fragmentSplitMin<1||fragmentSplitMax<fragmentSplitMin||fragmentSplitMax>1024||noiseDelayMin<0||noiseDelayMax<noiseDelayMin||noiseDelayMax>1000||noisePacket.length()>16384)throw new Exception("Проверьте число фрагментов и задержку шума");
        if(noiseType.equals("rand")){String[] parts=noisePacket.split("-",-1);try{int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[parts.length-1]);if(parts.length>2||a<1||b<a||b>8192)throw new Exception();}catch(Exception invalid){throw new Exception("Длина шума: 1–8192 байт или диапазон");}}
        else if(noiseType.equals("hex")){if(noisePacket.isEmpty()||noisePacket.length()%2!=0||!noisePacket.matches("[0-9a-fA-F]+"))throw new Exception("Некорректный пакет Hex");}
        else if(noiseType.equals("base64")){if(noisePacket.isEmpty())throw new Exception("Укажите пакет Base64");try{java.util.Base64.getDecoder().decode(noisePacket);}catch(Exception invalid){throw new Exception("Некорректный пакет Base64");}}
        else if(noisePacket.isEmpty())throw new Exception("Укажите текст пакета");
        if(excludedRoutes.size()>1000)throw new Exception("Слишком много исключённых маршрутов");for(String cidr:excludedRoutes)NetworkRules.cidr(cidr);for(Set<String> domains:Arrays.asList(directDomains,proxyDomains,blockDomains)){if(domains.size()>1000)throw new Exception("Слишком много доменных правил");for(String domain:domains)NetworkRules.domain(domain);}
        if(ruDirectDomains.size()>200)throw new Exception("Слишком много дополнительных сайтов");for(String domain:ruDirectDomains)NetworkRules.domain(domain);
        if(!ip(dnsIp)||(!secureDirectDns&&!ip(bootstrapDns)))throw new Exception("Для DNS укажите IP-адрес IPv4 или IPv6");if(!dnsName.matches("[A-Za-z0-9.-]{1,253}"))throw new Exception("Некорректное TLS-имя DNS");SubscriptionClient.userAgent(defaultUserAgent);
        if(appMode.equals("include")&&packages.isEmpty())throw new Exception("Выберите хотя бы одно приложение для VPN");
    }
    private static boolean ip(String value){try{if(value.contains(":"))return value.matches("[0-9a-fA-F:]+")&&InetAddress.getByName(value) instanceof Inet6Address;if(!value.matches("[0-9.]+"))return false;String[] parts=value.split("\\.",-1);if(parts.length!=4)return false;for(String p:parts)if(p.isEmpty()||Integer.parseInt(p)>255)return false;return true;}catch(Exception invalid){return false;}}
}
