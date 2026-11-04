package app.aster.vpn;

import java.util.*;

/** Presentation only: never changes the selected server or provider order in storage. */
final class ServerCatalog {
    static final String[] SORTS={"default","name","latency"};
    static List<Profile> select(List<Profile> source,List<Subscription> subscriptions,String query,boolean favorites,String sort,Map<String,Long> latency){
        String[] words=(query==null?"":query.trim().toLowerCase(Locale.ROOT)).split("\\s+");
        Map<String,String> providers=new HashMap<>();for(Subscription s:subscriptions)providers.put(s.id,s.name);
        List<Profile> result=new ArrayList<>();
        for(Profile p:source){if(favorites&&!p.favorite)continue;String haystack=(p.name+" "+p.protocol+" "+p.description()+" "+providers.getOrDefault(p.subscriptionId,"")).toLowerCase(Locale.ROOT);boolean match=true;for(String word:words)if(!word.isEmpty()&&!haystack.contains(word)){match=false;break;}if(match)result.add(p);}
        // List.sort is stable: original provider order resolves equal names and measurements.
        if("name".equals(sort))result.sort(Comparator.comparing(p->p.name.toLowerCase(Locale.ROOT)));
        else if("latency".equals(sort))result.sort(Comparator.comparingLong(p->latencyRank(latency.get(p.id))));
        return result;
    }
    static long latencyRank(Long value){return value!=null&&value>=0?value:Long.MAX_VALUE;}
    static String overview(AppSettings s){
        String mode=s.tunnelMode.equals("proxy")?"Локальный прокси":s.tunnelMode.equals("both")?"VPN + локальный прокси":"VPN-туннель";
        if(s.tunnelMode.equals("proxy"))return mode+" · приложения настраиваются отдельно";
        String apps=s.appMode.equals("off")?"приложения по умолчанию: VPN":(s.defaultAppRoute.equals("direct")?"остальные напрямую":"остальные через VPN")+" · напрямую: "+s.directPackages.size()+" · VPN: "+s.vpnPackages.size();
        return mode+" · "+apps+(s.ruDirect?" · RU-сайты напрямую":"")+(s.bypassLan?" · LAN напрямую":"");
    }
}
