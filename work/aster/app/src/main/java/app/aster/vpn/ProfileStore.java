package app.aster.vpn;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** One atomic Keystore-encrypted document holds subscriptions and their cached servers. */
public final class ProfileStore {
    private static final String KEY_ALIAS = "aster.profiles.v1";
    private static final Object LOCK=new Object();
    private final Context context;
    public static final class State {
        public long revision;
        public String proxyUser="",proxyPassword="";
        public List<Profile> profiles=new ArrayList<>();
        public List<Subscription> subscriptions=new ArrayList<>();
        final Map<String,Profile> lastWorking=new HashMap<>();
        public JSONObject json()throws JSONException{
            JSONArray ps=new JSONArray(),ss=new JSONArray();for(Profile p:profiles)ps.put(p.json());for(Subscription s:subscriptions)ss.put(s.json());
            JSONObject recovery=new JSONObject();
            for(Profile profile:lastWorking.values())recovery.put(profile.subscriptionId,profile.json());
            return new JSONObject().put("schema",2).put("profiles",ps).put("subscriptions",ss).put("proxyUser",proxyUser).put("proxyPassword",proxyPassword).put("lastWorking",recovery);
        }
        public static State read(Object document)throws Exception{
            State state=new State();JSONArray ps;
            if(document instanceof JSONArray)ps=(JSONArray)document;
            else{JSONObject root=(JSONObject)document;state.proxyUser=root.optString("proxyUser");state.proxyPassword=root.optString("proxyPassword");ps=root.getJSONArray("profiles");JSONArray ss=root.optJSONArray("subscriptions");if(ss!=null)for(int i=0;i<ss.length();i++)state.subscriptions.add(Subscription.read(ss.getJSONObject(i)));}
            for(int i=0;i<ps.length();i++){JSONObject saved=ps.getJSONObject(i);Profile p=Profile.read(saved);if(document instanceof JSONArray&&!saved.has("userRenamed"))p.userRenamed=true;state.profiles.add(p);}
            for(Profile p:state.profiles){
                if(p.source.isEmpty()||!p.subscriptionId.isEmpty())continue;Subscription found=null;
                for(Subscription s:state.subscriptions)if(s.url.equals(p.source)){found=s;break;}
                if(found==null){found=new Subscription();found.id=UUID.nameUUIDFromBytes(p.source.getBytes(StandardCharsets.UTF_8)).toString();found.url=p.source;found.name=found.host();found.userAgent=p.sourceUserAgent;state.subscriptions.add(found);}p.subscriptionId=found.id;
            }
            if(document instanceof JSONObject){
                JSONObject recovery=((JSONObject)document).optJSONObject("lastWorking");
                if(recovery!=null)for(Subscription sub:state.subscriptions){
                    JSONObject saved=recovery.optJSONObject(sub.id);
                    if(saved!=null)try{
                        Profile profile=Profile.read(saved);
                        if(sub.id.equals(profile.subscriptionId)&&sub.url.equals(profile.source))state.lastWorking.put(sub.id,profile);
                    }catch(Exception invalid){}
                }
            }
            return state;
        }
    }
    public ProfileStore(Context c){context=c.getApplicationContext();}
    static final class Unreadable extends IOException {
        final boolean invalidated;

        Unreadable(boolean invalidated, Throwable cause) {
            super("Хранилище подписок и ключей не удалось расшифровать.", cause);
            this.invalidated = invalidated;
        }
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        return keys;
    }

    private SecretKey key(boolean create) throws Exception {
        KeyStore keys = keyStore();
        if (!keys.containsAlias(KEY_ALIAS)) {
            if (!create) throw new Unreadable(false, null);
            KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            return generator.generateKey();
        }
        SecretKey existing = (SecretKey) keys.getKey(KEY_ALIAS, null);
        if (existing == null) throw new IOException("Ключ хранилища временно недоступен.");
        return existing;
    }
    private AtomicFile file(){return new AtomicFile(new File(context.getFilesDir(),"profiles.enc"));}
    public State loadState()throws Exception{synchronized(LOCK){State state=readState();state.revision=revision();return state;}}
    private State readState()throws Exception{
        if(SettingsReset.inProgress)throw new IOException("Приложение сбрасывается");
        AtomicFile f=file();if(!f.getBaseFile().exists()&&!new File(f.getBaseFile()+".bak").exists())return new State();
        byte[] bytes=f.readFully();
        if (bytes.length < 29) throw new Unreadable(false, null);
        byte[] plaintext;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false),
                    new GCMParameterSpec(128, Arrays.copyOfRange(bytes, 0, 12)));
            plaintext = cipher.doFinal(bytes, 12, bytes.length - 12);
        } catch (AEADBadTagException damaged) {
            throw new Unreadable(false, damaged);
        } catch (Exception failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof KeyPermanentlyInvalidatedException) throw new Unreadable(true, failure);
            }
            throw failure;
        }
        return State.read(JsonLimits.stored(new String(plaintext, StandardCharsets.UTF_8)));
    }

    /** Recheck under the store lock before acting on a confirmation from the UI. */
    boolean recoverUnreadable() throws Exception {
        synchronized (LOCK) {
            if (TunnelService.running || TunnelService.busy) throw new IOException("Сначала отключите VPN.");
            try {
                readState();
                return false;
            } catch (Unreadable unreadable) {
                Path directory = context.getNoBackupFilesDir().toPath();
                Path staged = Files.createTempFile(directory, "profiles-unreadable-", ".tmp");
                try {
                    Files.copy(file().getBaseFile().toPath(), staged, StandardCopyOption.REPLACE_EXISTING);
                    try (FileOutputStream archive = new FileOutputStream(staged.toFile(), true)) {
                        archive.getFD().sync();
                    }
                    Files.move(staged, directory.resolve("profiles-unreadable.enc"),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(staged);
                }
                if (unreadable.invalidated) keyStore().deleteEntry(KEY_ALIAS);
                writeState(new State());
                readState();
                context.getSharedPreferences("aster", 0).edit().remove("accountSelection").apply();
                return true;
            }
        }
    }

    private void writeState(State state)throws Exception{writeState(state,selected());}
    private void writeState(State state,String chosen)throws Exception{
        if(SettingsReset.inProgress)throw new IOException("Приложение сбрасывается");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));AtomicFile f=file();FileOutputStream out=null;
        try{out=f.startWrite();out.write(c.getIV());out.write(c.doFinal(state.json().toString().getBytes(StandardCharsets.UTF_8)));f.finishWrite(out);}catch(Exception e){if(out!=null)f.failWrite(out);throw e;}
        android.content.SharedPreferences prefs=context.getSharedPreferences("aster",0);prefs.edit().putLong("nextSubscriptionUpdateAt",nextRefreshAt(state)).putLong("revision",prefs.getLong("revision",0)+1).apply();
        boolean found=false;for(Profile p:state.profiles)if(p.id.equals(chosen)){found=true;break;}select(found?chosen:state.profiles.isEmpty()?"":state.profiles.get(0).id);
    }
    public void replaceState(State state)throws Exception{synchronized(LOCK){writeState(state);}}
    void rememberWorking(Profile profile)throws Exception{
        synchronized(LOCK){
            State state=readState();
            Subscription sub=find(state,profile.subscriptionId);
            if(sub==null||!sub.url.equals(profile.source)||!SubscriptionRecovery.usable(sub))return;
            Profile previous=state.lastWorking.get(sub.id);
            if(previous!=null&&SubscriptionSync.identity(previous).equals(SubscriptionSync.identity(profile)))return;
            state.lastWorking.put(sub.id,profile);
            writeState(state);
        }
    }
    static void eraseForReset(Context context)throws Exception{synchronized(LOCK){SettingsReset.inProgress=true;new ProfileStore(context).file().delete();KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);keys.deleteEntry(KEY_ALIAS);}}
    void applyProviderDefaults(AppSettings settings)throws Exception{synchronized(LOCK){State state=readState();boolean changed=false;for(Subscription sub:state.subscriptions)if(sub.followProvider){int hours=settings.providerSettings&&sub.providerRefreshHours>=0?sub.providerRefreshHours:settings.defaultRefreshHours;if(sub.refreshHours!=hours){sub.refreshHours=hours;changed=true;}}if(changed)writeState(state);}}
    public List<Profile> load()throws Exception{return loadState().profiles;}
    public void save(List<Profile> profiles)throws Exception{synchronized(LOCK){State s=readState();s.profiles=new ArrayList<>(profiles);writeState(s);}}
    public int addCustom(List<Profile> profiles)throws Exception{
        synchronized(LOCK){State s=readState();int added=0;Set<String> known=new HashSet<>();for(Profile p:s.profiles)known.add(SubscriptionSync.identity(p));for(Profile p:profiles){p.validate();if(known.add(SubscriptionSync.identity(p))){Profile copy=Profile.read(new JSONObject(p.json().toString()));copy.source="";copy.sourceUserAgent="";copy.subscriptionId="";s.profiles.add(copy);added++;}}if(added>0)writeState(s);return added;}
    }
    public static final class Duplicate extends Exception{public final String existingId;Duplicate(String id){super("Эта подписка уже добавлена");existingId=id;}}
    public Subscription addSubscription(Subscription incoming)throws Exception{synchronized(LOCK){incoming.validate();for(Subscription existing:readState().subscriptions)if(ImportLink.key(existing.url).equals(ImportLink.key(incoming.url)))throw new Duplicate(existing.id);return putSubscription(incoming);}}
    public Subscription putSubscription(Subscription incoming)throws Exception{
        synchronized(LOCK){incoming.validate();State state=readState();Subscription existing=find(state,incoming.id),sameUrl=null;for(Subscription s:state.subscriptions)if(ImportLink.key(s.url).equals(ImportLink.key(incoming.url))){sameUrl=s;break;}
            if(sameUrl!=null&&existing==null)return sameUrl;
            if(sameUrl!=null&&!sameUrl.id.equals(incoming.id))throw new Exception("Этот адрес уже добавлен в другую подписку");
            if(existing==null){state.subscriptions.add(incoming);writeState(state);return incoming;}
            boolean sameRequest = existing.requestKey().equals(incoming.requestKey());
            if(sameRequest){incoming.account=existing.account;incoming.accountUpdated=existing.accountUpdated;incoming.accountAttempt=existing.accountAttempt;incoming.accountError=existing.accountError;}else clearAccount(incoming);
            incoming.lastUpdated=existing.lastUpdated;incoming.lastAttempt=sameRequest?existing.lastAttempt:0;incoming.lastError=sameRequest?existing.lastError:"";incoming.refreshToken=sameRequest?existing.refreshToken:"";
            if(existing.url.equals(incoming.url)){incoming.uploaded=existing.uploaded;incoming.downloaded=existing.downloaded;incoming.total=existing.total;incoming.expires=existing.expires;incoming.announce=existing.announce;incoming.webUrl=existing.webUrl;incoming.supportUrl=existing.supportUrl;}
            else {
                state.lastWorking.remove(incoming.id);
                incoming.uploaded = incoming.downloaded = incoming.total = -1;
                incoming.expires = 0;
                incoming.announce = incoming.webUrl = incoming.supportUrl = "";
                incoming.providerRefreshHours = -1;
            }
            state.subscriptions.set(state.subscriptions.indexOf(existing),incoming);writeState(state);return incoming;}
    }
    public void savePayment(String id,String key,String url)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.accountRequestKey().equals(key))return;JSONObject account=SubscriptionAccount.cached(sub);account.remove("payment");account.put("paymentUrl",url).put("paymentAt",System.currentTimeMillis());sub.account=account.toString();writeState(state);}}
    public void savePayment(String id,String key,JSONObject response,JSONObject fallback)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.accountRequestKey().equals(key))return;JSONObject account=SubscriptionAccount.cached(sub),details=response.optJSONObject("payment");if(details==null)details=fallback;JSONObject payment=new JSONObject();for(String field:new String[]{"kind","optionId","method","title","amount","currency","days","deviceLimit","methodLabel","createdAt","expiresAt","baselineExpiresAt","renewalPrice","renewalDays"})if(details!=null&&details.has(field))payment.put(field,details.get(field));account.put("paymentUrl",SubscriptionClient.safeWebUrl(response.optString("redirect"))).put("paymentAt",System.currentTimeMillis()).put("payment",payment);sub.account=account.toString();writeState(state);}}
    public void clearPayment(String id,String key)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.accountRequestKey().equals(key))return;JSONObject account=SubscriptionAccount.cached(sub);for(String field:new String[]{"paymentUrl","paymentAt","payment"})account.remove(field);sub.account=account.toString();writeState(state);}}
    public boolean saveAccount(String id,String requestKey,JSONObject account,String error,long now)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.accountRequestKey().equals(requestKey))return false;sub.accountAttempt=now;if(account!=null){JSONObject previous=SubscriptionAccount.cached(sub);boolean fulfilled=SubscriptionAccount.paymentFulfilled(previous,account);for(String key:new String[]{"paymentUrl","paymentAt","payment"}){account.remove(key);if(previous.has(key)&&!fulfilled)account.put(key,previous.get(key));}sub.account=account.toString();sub.accountUpdated=now;if(account.optLong("expiresAt")>0)sub.expires=account.optLong("expiresAt");}sub.accountError=error;writeState(state);return true;}}
    public boolean completeSubscription(String id,String requestKey,SubscriptionClient.Result result,long now)throws Exception{
        return completeSubscription(id, requestKey, null, result, now);
    }
    private boolean completeSubscription(String id,String requestKey,String token,SubscriptionClient.Result result,long now)throws Exception{
        synchronized(LOCK){State state=readState();Subscription s=find(state,id);if(s==null||!s.requestKey().equals(requestKey)||(token!=null&&!s.refreshToken.equals(token)))return false;
            String chosen=selected();
            Profile previous=null;
            for(Profile profile:state.profiles)if(profile.id.equals(chosen)&&s.id.equals(profile.subscriptionId)){previous=profile;break;}
            state.profiles=SubscriptionSync.merge(state.profiles,s,result.profiles);s.lastAttempt=now;s.lastUpdated=now;s.lastError="";if(s.providerName&&!result.title.isEmpty())s.name=result.title;
            if(previous!=null){
                Profile replacement=null;
                for(Profile profile:state.profiles)if(s.id.equals(profile.subscriptionId)){
                    if(profile.id.equals(previous.id)){replacement=profile;break;}
                    if(replacement==null||profile.name.equals(previous.name))replacement=profile;
                }
                if(replacement!=null)chosen=replacement.id;
            }
            s.uploaded=result.uploaded;s.downloaded=result.downloaded;s.total=result.total;if(result.expires>0)s.expires=result.expires;
            if (!s.webUrl.equals(result.webUrl)) clearAccount(s);
            s.announce=result.announce;s.webUrl=result.webUrl;s.supportUrl=result.supportUrl;
            if(result.refreshHours>=0){s.providerRefreshHours=result.refreshHours;if(s.followProvider&&AppSettings.load(context).providerSettings)s.refreshHours=result.refreshHours;}
            if(result.skipped>0)s.lastError="Пропущено неподдерживаемых или повреждённых записей: "+result.skipped;
            if (token != null) s.refreshToken = "";
            writeState(state,chosen);return true;}
    }
    private static void clearAccount(Subscription subscription) {
        subscription.account = "";
        subscription.accountUpdated = 0;
        subscription.accountAttempt = 0;
        subscription.accountError = "";
    }
    public void failSubscription(String id,String requestKey,String message,long now)throws Exception{synchronized(LOCK){State state=readState();Subscription s=find(state,id);if(s==null||!s.requestKey().equals(requestKey))return;s.lastAttempt=now;s.lastError=message;writeState(state);}}
    public boolean beginRefresh(String id,String key,String token,long now)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.requestKey().equals(key))return false;sub.refreshToken=token;sub.lastAttempt=now;writeState(state);return true;}}
    public boolean completeRefresh(String id,String key,String token,SubscriptionClient.Result result,long now)throws Exception{
        return completeSubscription(id, key, java.util.Objects.requireNonNull(token), result, now);
    }
    public void failRefresh(String id,String key,String token,String error,long now)throws Exception{failRefresh(id,key,token,error,now,false);}
    void failRefresh(String id,String key,String token,String error,long now,boolean denied)throws Exception{synchronized(LOCK){State state=readState();Subscription sub=find(state,id);if(sub==null||!sub.requestKey().equals(key)||!sub.refreshToken.equals(token))return;sub.refreshToken="";sub.lastAttempt=now;sub.lastError=error;if(denied)state.lastWorking.remove(id);writeState(state);}}
    public void recoverRefreshes()throws Exception{synchronized(LOCK){State state=readState();boolean changed=false;for(Subscription sub:state.subscriptions)if(!sub.refreshToken.isEmpty()){sub.refreshToken="";sub.lastAttempt=0;sub.lastError="Обновление было прервано. Повторите загрузку.";changed=true;}if(changed)writeState(state);}}
    public void deleteSubscription(String id)throws Exception{synchronized(LOCK){State s=readState();s.subscriptions.removeIf(x->x.id.equals(id));s.profiles.removeIf(p->p.subscriptionId.equals(id));s.lastWorking.remove(id);writeState(s);}}
    public void renameSubscription(String id,String name)throws Exception{synchronized(LOCK){if(name==null||name.trim().isEmpty()||name.length()>200)throw new Exception("Название: от 1 до 200 символов");State state=readState();Subscription sub=find(state,id);if(sub==null)throw new Exception("Подписка уже удалена");sub.name=SubscriptionLabels.clean(name,200);if(sub.name.isEmpty())throw new Exception("Введите название подписки");sub.providerName=false;writeState(state);}}
    public void renameProfile(String id,String name)throws Exception{synchronized(LOCK){State s=readState();for(Profile p:s.profiles)if(p.id.equals(id)){if(!p.subscriptionId.isEmpty())throw new Exception("Ключи подписки доступны только для чтения");p.name=name.trim();p.userRenamed=true;p.validate();writeState(s);return;}throw new Exception("Сервер уже удалён");}}
    public void editCustom(String id,Profile replacement)throws Exception{synchronized(LOCK){State s=readState();for(int i=0;i<s.profiles.size();i++)if(s.profiles.get(i).id.equals(id)){if(!s.profiles.get(i).subscriptionId.isEmpty())throw new Exception("Ключи подписки доступны только для чтения");replacement.validate();s.profiles.set(i,replacement);writeState(s);ProviderPings.cancel();return;}throw new Exception("Сервер уже удалён");}}
    /** Explicitly remove only the cached local key; the provider and remote account stay intact. */
    public void removeLocalProfile(String id)throws Exception{synchronized(LOCK){if(TunnelService.running||TunnelService.busy)throw new Exception("Сначала отключите VPN");State s=readState();if(!s.profiles.removeIf(p->p.id.equals(id)))throw new Exception("Сервер уже удалён");s.lastWorking.values().removeIf(p->p.id.equals(id));writeState(s);ProviderPings.cancel();}}
    public void removeProfile(String id)throws Exception{synchronized(LOCK){State s=readState();for(Profile p:s.profiles)if(p.id.equals(id)&&!p.subscriptionId.isEmpty())throw new Exception("Ключи подписки доступны только для чтения");s.profiles.removeIf(p->p.id.equals(id));writeState(s);}}
    public Subscription subscription(String id)throws Exception{return find(loadState(),id);}
    private static Subscription find(State s,String id){for(Subscription sub:s.subscriptions)if(sub.id.equals(id))return sub;return null;}
    public String selected(){return context.getSharedPreferences("aster",0).getString("selected","");}
    public long revision(){return context.getSharedPreferences("aster",0).getLong("revision",0);}
    static long nextRefreshAt(State state){long next=Long.MAX_VALUE;for(Subscription sub:state.subscriptions)if(sub.refreshHours>0)next=Math.min(next,sub.lastAttempt+sub.refreshHours*3600000L);return next==Long.MAX_VALUE?-1:next;}
    long nextRefreshAt()throws Exception{synchronized(LOCK){android.content.SharedPreferences prefs=context.getSharedPreferences("aster",0);if(prefs.contains("nextSubscriptionUpdateAt"))return prefs.getLong("nextSubscriptionUpdateAt",-1);long next=nextRefreshAt(readState());prefs.edit().putLong("nextSubscriptionUpdateAt",next).apply();return next;}}
    public static final class ProxyIdentity{public final String user,password;ProxyIdentity(String user,String password){this.user=user;this.password=password;}}
    public ProxyIdentity proxyIdentity()throws Exception{synchronized(LOCK){State s=readState();if(s.proxyUser.isEmpty()||s.proxyPassword.isEmpty()){s.proxyUser="clickhide_"+UUID.randomUUID().toString().substring(0,8);s.proxyPassword=UUID.randomUUID().toString().replace("-","");writeState(s);}return new ProxyIdentity(s.proxyUser,s.proxyPassword);}}
    public ProxyIdentity resetProxyIdentity() throws Exception {
        synchronized (LOCK) {
            if (TunnelService.running || TunnelService.busy) {
                throw new Exception("Остановите VPN или локальный прокси перед сбросом логина и пароля");
            }
            State s = readState();
            s.proxyUser = "clickhide_" + UUID.randomUUID().toString().substring(0, 8);
            s.proxyPassword = UUID.randomUUID().toString().replace("-", "");
            writeState(s);
            return new ProxyIdentity(s.proxyUser, s.proxyPassword);
        }
    }
    public void select(String id){context.getSharedPreferences("aster",0).edit().putString("selected",id).apply();}
    public Profile active()throws Exception{for(Profile p:load())if(p.id.equals(selected()))return p;return null;}
}
