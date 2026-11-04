package app.aster.vpn;

import android.content.Context;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Regression cases for real multi-server subscriptions and encrypted state migration. */
final class SubscriptionTests {
    private final List<String> checks=new ArrayList<>();
    private static final String UUID1="a8b77547-1193-4013-b19c-e7557a9aefc1",UUID2="451aa05c-ad2d-4b23-9952-1fd157c96b1d";
    private static final String KEY="kAvIG4XWV2KcYhLm4_QJlDJPMN6pb3Z51bCnIXG4rQs";
    private void check(boolean value,String name)throws Exception{if(!value)throw new Exception(name);checks.add("PASS "+name);}
    static List<String> run(Context context)throws Exception{return new SubscriptionTests().execute(context);}
    private Profile node(String name)throws Exception{return Profile.parse("anytls://secret@vpn.example:443#"+name).get(0);}
    private Subscription sub(String suffix){Subscription s=new Subscription();s.name="Group "+suffix;s.url="https://example.com/sub/"+suffix;s.refreshHours=0;return s;}
    static List<Profile> manualProfiles()throws Exception{
        List<Profile> result=new ArrayList<>();
        for(String protocol:Arrays.asList("vless","trojan","naive","anytls","mieru","hysteria2")){
            ManualProfile p=new ManualProfile();p.protocol=protocol;p.server="vpn.example";p.name=protocol;p.password=protocol.equals("vless")?UUID1:"secret";p.username="alice";p.transport=protocol.equals("vless")||protocol.equals("trojan")?"grpc":protocol.equals("mieru")?"UDP":"tcp";
            p.security=protocol.equals("vless")?"reality":"tls";p.publicKey=KEY;p.fingerprint="ios";p.serviceName="www_grpc";if(protocol.equals("hysteria2")){p.port="4000-4010,5000";p.obfs="salamander";p.obfsPassword="padding";}result.add(p.build());
        }
        ManualProfile x=new ManualProfile();x.protocol="vless";x.server="vpn.example";x.password=UUID1;x.transport="xhttp";x.security="tls";x.mode="packet-up";x.path="/edge";x.extra="{\"noGRPCHeader\":true}";result.add(x.build());
        return result;
    }
    private List<String> execute(Context context)throws Exception{
        String first="vless://"+UUID1+"@vpn.example:443?encryption=none&type=grpc&serviceName=www_grpc&mode=gun&security=reality&sni=www.example.com&fp=ios&pbk="+KEY+"#First";
        String second=first.replace(UUID1,UUID2).replace("#First","#Second");
        Profile.ParsedSubscription parsed=Profile.parseSubscription(first+"\n"+second+"\nss://unsupported\nanytls://secret@vpn.example:99999");
        check(parsed.profiles.size()==2&&parsed.skipped==2,"Subscription retains different keys on one server and skips bad records");
        Profile escaped=Profile.parse(first.replace("vless://","vless\\://").replace("www.example.com","www\\.example.com")).get(0);
        JSONObject stream=escaped.config.getJSONObject("streamSettings");
        check(stream.getJSONObject("grpcSettings").getString("serviceName").equals("www_grpc")&&!stream.getJSONObject("grpcSettings").getBoolean("multiMode")&&stream.getJSONObject("realitySettings").getString("fingerprint").equals("ios")&&stream.getJSONObject("realitySettings").getString("serverName").equals("www.example.com"),"Shared gRPC Reality link preserves gun mode, ios fingerprint and escaped SNI");
        Profile bad=node("bad");bad.config.put("server_port",99999);
        JSONObject mixed=new JSONObject().put("outbounds",new JSONArray().put(bad.config).put(node("good").config).put(new JSONObject().put("protocol","freedom")));
        Profile.ParsedSubscription json=Profile.parseSubscription(mixed.toString());check(json.profiles.size()==1&&json.skipped==1,"One bad JSON outbound does not discard good servers");
        SubscriptionClient.Result metadata=new SubscriptionClient.Result(parsed.profiles);SubscriptionClient.metadata(metadata,"base64:Rml4dHVyZSBHcm91cA==","upload=100; download=200; total=1000; expire=1800000000000");
        check(metadata.title.equals("Fixture Group")&&metadata.total==1000&&metadata.uploaded+metadata.downloaded==300&&metadata.expires==1800000000L,"Subscription title, traffic and millisecond expiry headers");
        for(Profile p:manualProfiles())check(p.config!=null,"Manual form builds "+p.label());
        Profile rekeyed=Profile.read(parsed.profiles.get(0).json());rekeyed.config.put("tag","new display name");check(SubscriptionSync.identity(rekeyed).equals(SubscriptionSync.identity(parsed.profiles.get(0))),"Display-name changes keep server identity");
        check(!SubscriptionSync.identity(parsed.profiles.get(0)).equals(SubscriptionSync.identity(parsed.profiles.get(1))),"Different credentials are not deduplicated");
        JSONArray apiLinks=new JSONArray().put(first).put(second)
            .put("hy2://secret@hy.example:443#HY2").put("anytls://secret@any.example:443#AnyTLS")
            .put("naive+https://user:secret@naive.example:443#Naive")
            .put("mierus://user:secret@mieru.example?profile=Main&port=443&protocol=TCP#Mieru")
            .put("trojan://secret@trojan.example:443?type=grpc&security=tls&serviceName=proxy#Trojan");
        JSONObject apiUser=new JSONObject().put("trafficUsedBytes","300").put("trafficLimitBytes","1000").put("expiresAt","2027-01-01T00:00:00Z")
            .put("magicToken","never-copy-account-marker").put("email","private@example.com");
        JSONObject api=new JSONObject().put("isFound",true).put("links",apiLinks).put("user",apiUser).put("ssConfLinks",new JSONObject()).put("subscriptionUrl","https://example.com/sub/token");
        Profile.ParsedSubscription apiParsed=Profile.parseSubscription(api.toString());
        check(apiParsed.profiles.size()==7&&apiParsed.skipped==0,"JSON subscription API imports all seven link records");
        check(Profile.parse(api.toString()).size()==7,"JSON API response can also be imported from a file or clipboard");
        check(Profile.parseSubscription(android.util.Base64.encodeToString(api.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),android.util.Base64.NO_WRAP)).profiles.size()==7,"Base64-wrapped JSON API response");
        StringBuilder storedApi=new StringBuilder();for(Profile p:apiParsed.profiles)storedApi.append(p.json());
        check(storedApi.indexOf("never-copy-account-marker")<0&&storedApi.indexOf("private@example.com")<0,"Account-only API fields are not copied into profiles");
        SubscriptionClient.Result apiMetadata=new SubscriptionClient.Result(apiParsed.profiles);SubscriptionClient.jsonMetadata(apiMetadata,api.toString());
        check(apiMetadata.uploaded==0&&apiMetadata.downloaded==300&&apiMetadata.total==1000&&apiMetadata.expires==1798761600L,"JSON API numeric-string traffic and ISO expiry metadata");
        JSONObject partialApi=new JSONObject(api.toString());partialApi.put("links",new JSONArray(apiLinks.toString()).put("ss://unsupported").put(JSONObject.NULL));
        Profile.ParsedSubscription partial=Profile.parseSubscription(partialApi.toString());check(partial.profiles.size()==7&&partial.skipped==2,"Invalid API entries do not discard valid servers");
        boolean notFound=false;try{Profile.parseSubscription(new JSONObject().put("isFound",false).put("links",new JSONArray()).toString());}catch(Profile.SubscriptionDataException expected){notFound=true;}
        check(notFound,"API isFound=false reports a missing subscription");
        boolean badShape=false;try{Profile.parseSubscription(new JSONObject().put("isFound",true).put("links",new JSONObject()).toString());}catch(Profile.SubscriptionDataException expected){badShape=true;}
        check(badShape,"Malformed API link collection is rejected");
        check(Profile.parseSubscription(new JSONObject().put("links",first+"\n"+second).toString()).profiles.size()==2,"API envelope with a text link collection");
        check("https://example.com:8443/api/sub/test_id?format=json".equals(SubscriptionClient.metadataApiUrl("https://example.com:8443/sub/test_id?format=json")),"Metadata fallback preserves HTTPS origin, port and query");
        check(SubscriptionClient.metadataApiUrl("https://example.com/api/sub/test_id")==null&&SubscriptionClient.metadataApiUrl("https://example.com/other/test_id")==null,"Metadata fallback cannot recurse or rewrite unrelated endpoints");
        check(SubscriptionClient.metadataApiUrl("http://example.com/sub/id")==null&&SubscriptionClient.metadataApiUrl("https://user:pass@example.com/sub/id")==null&&SubscriptionClient.metadataApiUrl("https://example.com/sub/../admin")==null,"Metadata fallback excludes insecure, credential and traversal URLs");
        ProfileStore store=new ProfileStore(context);ProfileStore.State original=store.loadState();String originalSelection=store.selected();
        try{
            store.replaceState(new ProfileStore.State());
            Subscription s=store.putSubscription(sub("one"));check(store.loadState().subscriptions.size()==1&&store.load().isEmpty(),"Subscription URL is saved before the first download");
            store.failSubscription(s.id,s.requestKey(),"Provider refused client",10);check(store.subscription(s.id).lastError.equals("Provider refused client")&&store.subscription(s.id).url.equals(s.url),"Failed initial download preserves the subscription card");
            check(store.completeSubscription(s.id,s.requestKey(),metadata,20),"Multi-server subscription update succeeds");
            List<Profile> initial=store.load();check(initial.size()==2&&initial.get(0).subscriptionId.equals(s.id)&&initial.get(1).subscriptionId.equals(s.id),"All keys are assigned to their subscription group");
            String chosen=initial.get(0).id;store.select(chosen);boolean readOnly=false;try{store.renameProfile(chosen,"My server");}catch(Exception expected){readOnly=true;}check(readOnly,"Managed subscription profiles cannot be renamed");readOnly=false;try{store.removeProfile(chosen);}catch(Exception expected){readOnly=true;}check(readOnly,"Managed subscription profiles cannot be individually deleted");
            List<Profile> incoming=Profile.parseSubscription(second+"\n"+first.replace("#First","#ProviderRename")+"\n"+first).profiles;
            store.completeSubscription(s.id,s.requestKey(),new SubscriptionClient.Result(incoming),30);
            check(store.load().size()==2&&store.selected().equals(chosen)&&store.active().name.equals("ProviderRename"),"Refresh deduplicates nodes, preserves selection and applies provider names");
            Subscription other=store.putSubscription(sub("two"));store.completeSubscription(other.id,other.requestKey(),new SubscriptionClient.Result(Arrays.asList(node("Other"))),31);Profile custom=node("Custom");custom.config.put("password","custom-fixture");store.addCustom(Arrays.asList(custom));
            store.completeSubscription(s.id,s.requestKey(),new SubscriptionClient.Result(Arrays.asList(Profile.parse(second).get(0))),40);
            check(store.load().size()==3&&store.loadState().subscriptions.size()==2,"Updating one group keeps other subscriptions and custom servers");
            long lastSuccess=store.subscription(s.id).lastUpdated;int count=store.load().size();store.failSubscription(s.id,s.requestKey(),"Network unavailable",50);
            check(store.load().size()==count&&store.subscription(s.id).lastUpdated==lastSuccess,"Failed refresh keeps cached servers and last success time");
            boolean rejected=false;try{store.completeSubscription(s.id,s.requestKey(),new SubscriptionClient.Result(Arrays.asList(bad)),60);}catch(Exception expected){rejected=true;}
            check(rejected&&store.load().size()==count,"Invalid replacement cannot partially overwrite the cache");
            Subscription duplicate=store.putSubscription(sub("one"));check(duplicate.id.equals(s.id)&&store.loadState().subscriptions.size()==2,"Adding the same URL reuses its existing group");
            Subscription changed=Subscription.read(store.subscription(s.id).json());changed.url="https://example.com/sub/replacement";store.putSubscription(changed);
            check(!store.completeSubscription(s.id,s.requestKey(),metadata,70)&&store.load().size()==count,"Response from an old URL is ignored after editing subscription settings");
            store.deleteSubscription(other.id);check(!store.completeSubscription(other.id,other.requestKey(),metadata,80)&&store.loadState().subscriptions.size()==1,"Deleted subscription is not resurrected by an in-flight download");
            check(store.load().size()==2,"Deleting a group leaves custom servers and the other group intact");
            Profile legacy1=node("Legacy one"),legacy2=Profile.parse(second).get(0);legacy1.source="https://example.com/sub/legacy";legacy2.source=legacy1.source;
            JSONObject legacyJson1=legacy1.json(),legacyJson2=legacy2.json();legacyJson1.remove("userRenamed");legacyJson1.remove("subscriptionId");legacyJson2.remove("userRenamed");legacyJson2.remove("subscriptionId");
            JSONArray legacy=new JSONArray().put(legacyJson1).put(legacyJson2);ProfileStore.State migrated=ProfileStore.State.read(legacy),again=ProfileStore.State.read(legacy);
            check(migrated.subscriptions.size()==1&&migrated.profiles.size()==2&&migrated.profiles.get(0).userRenamed&&migrated.profiles.get(0).subscriptionId.equals(migrated.profiles.get(1).subscriptionId)&&migrated.subscriptions.get(0).id.equals(again.subscriptions.get(0).id),"Legacy migration preserves group IDs and existing display names");
            store.replaceState(migrated);check(store.loadState().subscriptions.size()==1&&store.load().get(0).id.equals(legacy1.id),"New encrypted state format preserves migrated profile IDs");
            Subscription auto=new Subscription();auto.refreshHours=12;auto.lastAttempt=1000;check(!auto.due(1000+3600000)&&auto.due(1000+12*3600000L),"Refresh interval is based on the last attempt");auto.refreshHours=0;check(!auto.due(Long.MAX_VALUE),"Disabled automatic refresh stays disabled");
            store.replaceState(new ProfileStore.State());ProfileStore secondStore=new ProfileStore(context);java.util.concurrent.CountDownLatch gate=new java.util.concurrent.CountDownLatch(1);List<Throwable> errors=Collections.synchronizedList(new ArrayList<>());
            Thread a=new Thread(()->{try{gate.await();store.addCustom(Arrays.asList(node("A")));}catch(Throwable e){errors.add(e);}}),b=new Thread(()->{try{gate.await();Profile p=node("B");p.config.put("server_port",444);secondStore.addCustom(Arrays.asList(p));}catch(Throwable e){errors.add(e);}});a.start();b.start();gate.countDown();a.join(5000);b.join(5000);
            check(errors.isEmpty()&&!a.isAlive()&&!b.isAlive()&&store.load().size()==2,"Concurrent store instances do not lose custom servers");
        }finally{store.replaceState(original);store.select(originalSelection);}
        return checks;
    }
}
