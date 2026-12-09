package app.aster.vpn;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(Ui.scaledContext(base));}

    private int BG=0xff101522,CARD=0xff1b2233,TEXT=0xfff2f6fa,MUTED=0xff9ca8b8,LIME=0xff41e6bd,BORDER=0xff31394c;
    private ProfileStore store;
    private List<Profile> profiles=new ArrayList<>();
    private List<Subscription> subscriptions=new ArrayList<>();
    private final Set<String> updating=new HashSet<>();
    private boolean storeHealthy=true, storeRecoverable, storeRecovering;private int createdTextScale;
    private boolean startRequested=false,launchActionsDone;private long automaticPingRevision=-1;
    private LinearLayout root,body,catalogHost;
    private FrameLayout stage;private final List<View> leaving=new ArrayList<>();private PowerView powerView;private int enterFrom=-1;private float powerLevel=-1,powerGlow,powerTarget=-1;private android.animation.ValueAnimator powerAnimator;
    private TextView allFilter,favoriteFilter;private View sortButton;private String catalogSort="default";private boolean favoritesOnly;private final Map<String,String> profileSignatures=new HashMap<>();
    private TextView timer,memory;
    private AppSettings viewSettings;private boolean lightAppearance;
    private ScrollView contentScroll;
    private final int[] scrollPositions={0,0,0};private String accountSelection="",pendingHomeSubscription="";private int renderedPage=-1;private boolean restoringScroll;
    private long loadedRevision=-1,loadedRefreshRevision=-1,lastMemoryAt=0,lastPingAt=0;
    private final Map<String,Long> latencies=new HashMap<>();private final Map<String,TextView> pingViews=new HashMap<>();
    private final Set<String> pendingPingIds=new HashSet<>();private final Map<String,TextView> groupPingButtons=new HashMap<>();
    private final ThreadPoolExecutor pingWorkers=ResourceExecutors.fixed(4,"latency-probe");
    private final List<Future<?>> pingTasks=new ArrayList<>();private SocksHttp.Cancellation pingCancellation=new SocksHttp.Cancellation();private boolean uiVisible;
    private final List<ServerRows> virtualLists=new ArrayList<>();
    private byte[] pendingBackup;private char[] restorePassword;
    private int page=0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=ResourceExecutors.fixed(1,"main-io");
    private String lastStatus="",lastUpdate="",lastProbeKey="";private int pingGeneration;
    private final Runnable runtimeChanged=()->{if(!uiVisible)return;boolean changed=store.revision()!=loadedRevision||SubscriptionRefresh.revision()!=loadedRefreshRevision;if(changed)load();render();};
    private final Runnable ticker=new Runnable(){public void run(){if(!uiVisible||page!=0||viewSettings==null)return;updateTimer();if(TunnelService.running||viewSettings.memoryMonitor)handler.postDelayed(this,TunnelService.running?Math.max(16,1000-Math.max(0,SystemClock.elapsedRealtime()-TunnelService.connectedAt)%1000):5000);}};
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);IdleShutdown.resume(this);accountSelection=getSharedPreferences("aster",0).getString("accountSelection","");createdTextScale=AppSettings.load(this).textScale;store=new ProfileStore(this);catalogSort=getSharedPreferences("aster",0).getString("catalogSort","default");if(!Arrays.asList(ServerCatalog.SORTS).contains(catalogSort))catalogSort="default";favoritesOnly=getSharedPreferences("aster",0).getBoolean("catalogFavorites",false);
        if(saved!=null){launchActionsDone=saved.getBoolean("launchActionsDone");page=Math.max(0,Math.min(2,saved.getInt("page",0)));int[] positions=saved.getIntArray("scroll");if(positions!=null&&positions.length==3)System.arraycopy(positions,0,scrollPositions,0,3);else if(positions!=null&&positions.length==2){scrollPositions[0]=positions[0];scrollPositions[2]=positions[1];if(page==1)page=2;}accountSelection=saved.getString("accountSelection","");}
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        load();render();handleIntent(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleIntent(intent);}
    private void handleIntent(Intent intent){if(intent==null)return;String requestedSubscription=intent.getStringExtra("subscriptionId");if(requestedSubscription!=null){intent.removeExtra("subscriptionId");for(Subscription sub:subscriptions)if(sub.id.equals(requestedSubscription)){accountSelection=sub.id;getSharedPreferences("aster",0).edit().putString("accountSelection",sub.id).apply();page=1;render();break;}}if(intent.getBooleanExtra("showHome",false)){intent.removeExtra("showHome");
        String focus=intent.getStringExtra("homeSubscriptionId");intent.removeExtra("homeSubscriptionId");
        if(focus!=null&&!focus.isEmpty()){
            pendingHomeSubscription=focus;
            favoritesOnly=false;
            getSharedPreferences("aster",0).edit().putBoolean("catalogFavorites",false).apply();
            load();
        }
        page=0;scrollPositions[0]=0;restoringScroll=true;render();}if(intent.getBooleanExtra("manual",false)){intent.removeExtra("manual");page=0;render();manual();return;}String value=intent.getDataString();if(value!=null){intent.setData(null);openImport(value,false);}}
    private void openImport(String value,boolean scan){startActivity(new Intent(this,ImportActivity.class).putExtra("input",value).putExtra("scan",scan));}

    @Override protected void onResume(){super.onResume();IdleShutdown.resume(this);if(createdTextScale!=AppSettings.load(this).textScale){recreate();return;}uiVisible=true;UiSignals.add(runtimeChanged);if(!storeHealthy||store.revision()!=loadedRevision||SubscriptionRefresh.revision()!=loadedRefreshRevision)load();render();SubscriptionReminders.requestCheck(this);ProviderNotifications.requestPermission(this);if(launchActionsDone&&viewSettings.updateOnLaunch&&viewSettings.batterySaver)handler.post(this::refreshDue);if(!launchActionsDone){launchActionsDone=true;handler.post(this::launchActions);}if(viewSettings.updateAuto)AppUpdates.checkAsync(this);if(page==1)handler.post(()->accountDue(false));}
    @Override protected void onPause(){uiVisible=false;UiSignals.remove(runtimeChanged);handler.removeCallbacks(ticker);cancelPings();super.onPause();}
    @Override protected void onStop(){saveScroll();clearLeaving();if(powerAnimator!=null)powerAnimator.cancel();powerView=null;if(stage!=null)stage.removeAllViews();if(root!=null)root.removeAllViews();root=null;body=null;catalogHost=null;contentScroll=null;timer=null;memory=null;pingViews.clear();groupPingButtons.clear();virtualLists.clear();super.onStop();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);io.shutdown();pingWorkers.shutdownNow();if(pendingBackup!=null)Arrays.fill(pendingBackup,(byte)0);if(restorePassword!=null)Arrays.fill(restorePassword,'\0');super.onDestroy();}
    @Override protected void onSaveInstanceState(Bundle out){if(contentScroll!=null&&!restoringScroll&&renderedPage>=0)scrollPositions[renderedPage]=contentScroll.getScrollY();out.putBoolean("launchActionsDone",launchActionsDone);out.putString("accountSelection",accountSelection);out.putInt("page",page);out.putIntArray("scroll",scrollPositions.clone());super.onSaveInstanceState(out);}
    private void load(){try{ProfileStore.State s=store.loadState();reconcileMeasurements(s.profiles);profiles=s.profiles;subscriptions=s.subscriptions;updating.clear();for(Subscription sub:subscriptions)if(SubscriptionRefresh.running(sub.id))updating.add(sub.id);loadedRevision=s.revision;loadedRefreshRevision=SubscriptionRefresh.revision();storeHealthy=true;storeRecoverable=false;}
        catch(ProfileStore.Unreadable unavailable){
            storeHealthy=false;
            storeRecoverable=true;
            profiles=Collections.emptyList();
            subscriptions=Collections.emptyList();
            updating.clear();
            loadedRevision=store.revision();
        }catch(Exception e){boolean first=storeHealthy;storeHealthy=false;storeRecoverable=false;loadedRevision=store.revision();if(first&&!isFinishing())error("Не удалось открыть хранилище","Сохранённые данные не изменены. Перезапустите приложение.");}}
    private void profileRecoveryBanner() {
        if (!storeRecoverable) return;
        Appearance appearance = new Appearance(this, viewSettings);
        LinearLayout notice = card();
        notice.addView(text("Хранилище подписок недоступно", 16, TEXT));
        gap(notice, 6);
        notice.addView(text("Чтобы снова добавлять подписки и ключи, создайте новое хранилище.", 13, TEXT));
        gap(notice, 10);
        View action = Ui.action(this, storeRecovering ? "Создаём хранилище…" : "Создать новое хранилище",
                appearance, this::confirmProfileRecovery);
        action.setEnabled(!storeRecovering);
        notice.addView(action);
        body.addView(notice);
        gap(body, 14);
    }

    private void confirmProfileRecovery() {
        if (!storeRecoverable || storeRecovering) return;
        if (TunnelService.running || TunnelService.busy || startRequested) {
            toast("Сначала отключите VPN");
            return;
        }
        new AppDialog(this)
                .setTitle("Создать новое хранилище?")
                .setMessage("Подписки и ключи нужно добавить заново или восстановить из резервной копии. HWID и настройки сохранятся.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", (dialog, which) -> {
                    storeRecovering = true;
                    render();
                    io.execute(() -> {
                        try {
                            boolean recovered = store.recoverUnreadable();
                            runOnUiThread(() -> {
                                if (isDestroyed()) return;
                                storeRecovering = false;
                                if (recovered) accountSelection = "";
                                load();
                                render();
                                if (recovered) toast("Новое хранилище готово");
                            });
                        } catch (Exception failure) {
                            runOnUiThread(() -> {
                                if (isDestroyed()) return;
                                storeRecovering = false;
                                render();
                                error("Хранилище", "Не удалось создать новое хранилище. Повторите позже.");
                            });
                        }
                    });
                }).show();
    }

    private Profile selected(){for(Profile p:profiles)if(p.id.equals(store.selected()))return p;return null;}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private GradientDrawable outlined(int fill,int radius,int stroke){GradientDrawable g=shape(fill,radius);g.setStroke(dp(1),stroke);return g;}
    private android.graphics.drawable.Drawable touchSurface(int fill,int radius,int stroke){return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((LIME&0x00ffffff)|0x26000000),outlined(fill,radius,stroke),shape(Color.WHITE,radius));}
    private TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setFontFeatureSettings("kern");return v;}
    private void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    private TextView button(String title,boolean primary,Runnable action){
        TextView v=text(title,15,primary?BG:TEXT);v.setGravity(Gravity.CENTER);v.setTypeface(null,Typeface.BOLD);v.setPadding(dp(14),dp(15),dp(14),dp(15));v.setBackground(shape(primary?LIME:CARD,17));
        v.setOnClickListener(w->action.run());v.setMinHeight(dp(50));return v;
    }
    private LinearLayout card(){LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(18),dp(18),dp(18));box.setBackground(shape(CARD,26));box.setClipToOutline(true);return box;}
    private TextView icon(String symbol,String description,Runnable action){TextView v=text(symbol,24,TEXT);v.setGravity(Gravity.CENTER);v.setContentDescription(description);v.setTooltipText(description);v.setOnClickListener(w->action.run());return v;}
    private TextView actionIcon(String symbol,String description,Runnable action){TextView v=icon(symbol,description,action);v.setTextSize(20);v.setTextColor(MUTED);v.setBackground(touchSurface(new Appearance(this,viewSettings).field,11,BORDER));return v;}
    private TextView linkButton(String title,Runnable action){TextView v=text(title,12,LIME);v.setGravity(Gravity.CENTER);v.setPadding(dp(6),dp(9),dp(6),dp(9));v.setMinHeight(dp(40));v.setOnClickListener(w->action.run());return v;}
    /**
     * Shows a freshly built screen without a hard cut. The previous screen moves into the
     * stage overlay (drawn, but no longer touchable or in the hierarchy) and fades away above
     * the new one: a crossfade for state changes, a quick fade-through for tab switches.
     */
    private void present(LinearLayout next,int fromPage){
        if(stage==null){stage=new FrameLayout(this);setContentView(stage);}
        View old=stage.getChildCount()>0?stage.getChildAt(0):null;
        boolean animate=old!=null&&old.getWidth()>0&&old.isAttachedToWindow()&&Motion.enabled();
        if(old!=null){if(animate){if(leaving.size()>=2){View oldest=leaving.remove(0);oldest.animate().cancel();stage.getOverlay().remove(oldest);}stage.getOverlay().add(old);leaving.add(old);}else stage.removeView(old);}
        stage.addView(next,new FrameLayout.LayoutParams(-1,-1));
        if(!animate)return;
        boolean switched=fromPage>=0&&fromPage!=page;final View gone=old;
        gone.animate().alpha(0f).setDuration(switched?Motion.SHORT-50:200).setInterpolator(switched?Motion.EXIT:Motion.STANDARD).withEndAction(()->{leaving.remove(gone);if(stage!=null)stage.getOverlay().remove(gone);}).start();
        enterFrom=switched?fromPage:-1;
    }
    private void clearLeaving(){if(stage!=null)for(View view:leaving){view.animate().cancel();stage.getOverlay().remove(view);}leaving.clear();}
    /** Connected level of the power button, 0 = off, 1 = on. Survives screen rebuilds so colour changes are animated. */
    private void syncPower(){
        float target=TunnelService.running?1f:0f;if(powerLevel<0||!Motion.enabled()){powerLevel=target;return;}
        if(powerAnimator!=null&&powerAnimator.isRunning()&&powerTarget==target)return;
        if(powerLevel==target)return;powerTarget=target;
        if(powerAnimator!=null)powerAnimator.cancel();final boolean connecting=target>powerLevel;
        powerAnimator=android.animation.ValueAnimator.ofFloat(powerLevel,target);powerAnimator.setDuration(connecting?650:420);powerAnimator.setInterpolator(Motion.STANDARD);
        powerAnimator.addUpdateListener(a->{float f=a.getAnimatedFraction();powerLevel=(float)a.getAnimatedValue();powerGlow=connecting?f:0f;if(powerView!=null)powerView.invalidate();});
        powerAnimator.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator a){powerGlow=0f;if(powerView!=null)powerView.invalidate();}});
        powerAnimator.start();
    }
    private void render(){
        if(!uiVisible)return;saveScroll();final int previousPage=renderedPage;renderedPage=page;powerView=null;catalogHost=null;timer=null;memory=null;pingViews.clear();groupPingButtons.clear();virtualLists.clear();applyAppearance();
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        int gutter=dp(page==0&&getResources().getConfiguration().screenWidthDp<=360?16:22);
        root.setPadding(gutter,dp(14),gutter,0);
        root.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(gutter,dp(12)+insets.getSystemWindowInsetTop(),gutter,insets.getSystemWindowInsetBottom());return insets;});
        present(root,previousPage);root.requestApplyInsets();
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        if(page==0){ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_clickhide);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setClipToOutline(true);logo.setBackground(shape(CARD,10));header.addView(logo,new LinearLayout.LayoutParams(dp(34),dp(34)));}
        TextView brand=text(page==0?"ClickHide":page==1?"Подписка":"Настройки",24,TEXT);brand.setSingleLine(true);brand.setAutoSizeTextTypeUniformWithConfiguration(18,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);brand.setTypeface(null,Typeface.BOLD);brand.setPadding(page==0?dp(10):0,0,0,0);header.addView(brand,new LinearLayout.LayoutParams(0,dp(52),1));
        if(page==0){Appearance a=new Appearance(this,viewSettings);header.addView(Ui.qrButton(this,a,()->openImport("",true)),new LinearLayout.LayoutParams(-2,dp(44)));LinearLayout.LayoutParams plus=new LinearLayout.LayoutParams(dp(44),dp(44));plus.setMargins(dp(8),0,0,0);header.addView(Ui.tool(this,"add","Добавить подписку или сервер",a,this::addMenu),plus);}root.addView(header);gap(root,12);

        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        contentScroll=scroll;body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{for(ServerRows rows:virtualLists)rows.update();});
        if(page==0){profileRecoveryBanner();updateBanner();connection();}else if(page==1)subscriptionPage();else settingsPage();
        gap(body,24);
        if(page==0&&viewSettings.connectionPosition.equals("bottom"))connectionDock();
        LinearLayout nav=new LinearLayout(this);nav.setPadding(dp(4),dp(4),dp(4),dp(4));nav.setBackground(shape(CARD,26));Appearance navColors=new Appearance(this,viewSettings);String[] labels={"Главная","Подписка","Настройки"},icons={"home","subscription","settings"};
        for(int i=0;i<3;i++){final int next=i;boolean active=page==i;LinearLayout tab=new LinearLayout(this);tab.setOrientation(1);tab.setGravity(Gravity.CENTER);tab.setContentDescription(labels[i]);tab.setSelected(active);tab.setBackground(touchSurface(active?navColors.selected:CARD,22,0));ImageView icon=new ImageView(this);icon.setImageDrawable(new Ui.Glyph(icons[i],active?LIME:MUTED));tab.addView(icon,new LinearLayout.LayoutParams(dp(20),dp(20)));TextView label=text(labels[i],11,active?LIME:MUTED);label.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);label.setSingleLine(true);label.setGravity(Gravity.CENTER);label.setPadding(0,dp(3),0,0);tab.addView(label);tab.setOnClickListener(v->{Ui.feedback(v);if(page!=next){if(next!=0)cancelPings();page=next;render();if(next==1)handler.post(()->accountDue(false));}});Motion.pressable(tab,.94f);LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(0,dp(50),1);nav.addView(tab,bounds);}LinearLayout.LayoutParams navBounds=new LinearLayout.LayoutParams(-1,-2);navBounds.setMargins(0,dp(4),0,dp(6));root.addView(nav,navBounds);

        if(enterFrom>=0&&contentScroll!=null){final View content=contentScroll;content.setAlpha(0f);content.setTranslationX(dp(page>enterFrom?14:-14));content.animate().alpha(1f).translationX(0f).setStartDelay(70).setDuration(Motion.LONG-50).setInterpolator(Motion.ENTER).start();enterFrom=-1;}
        root.setFocusableInTouchMode(true);root.requestFocus();restoringScroll=true;final int restoreY=scrollPositions[page];scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){public boolean onPreDraw(){scroll.getViewTreeObserver().removeOnPreDrawListener(this);if(contentScroll==scroll){
            int destination=restoreY;
            if(page==0&&catalogHost!=null&&!pendingHomeSubscription.isEmpty()){
                View subscription=catalogHost.findViewWithTag("home-subscription:"+pendingHomeSubscription);
                if(subscription!=null)destination=catalogHost.getTop()+subscription.getTop();
                pendingHomeSubscription="";
            }
            scroll.scrollTo(0,destination);restoringScroll=false;for(ServerRows rows:virtualLists)rows.update();}return true;}});handler.removeCallbacks(ticker);handler.post(ticker);
    }
    private Subscription accountSubscription(){for(Subscription sub:subscriptions)if(sub.id.equals(accountSelection))return sub;Profile current=selected();if(current!=null)for(Subscription sub:subscriptions)if(sub.id.equals(current.subscriptionId))return sub;return subscriptions.isEmpty()?null:subscriptions.get(0);}
    private void accountDue(boolean force){Subscription sub=accountSubscription();if(sub!=null&&uiVisible&&page==1)SubscriptionAccountSync.start(this,sub,force);}
    private void subscriptionPage(){Subscription selected=accountSubscription();new SubscriptionPage(this,body,new SubscriptionPage.Host(){public void choose(String id){accountSelection=id;getSharedPreferences("aster",0).edit().putString("accountSelection",id).apply();scrollPositions[1]=0;render();accountDue(false);}public void refresh(Subscription sub){SubscriptionAccountSync.start(MainActivity.this,sub,true);}public void open(String url){openProviderUrl(url);}public void add(){openImport("",false);}public void changed(){load();render();}public boolean visible(){return uiVisible&&page==1;}}).render(subscriptions,selected==null?"":selected.id);}
    private void updateBanner(){AppUpdates.Release update=AppUpdates.cached(this);if(!AppUpdates.available(this,update))return;boolean ready=AppUpdates.hasReady(this,update);LinearLayout banner=card();banner.setBackground(outlined(CARD,20,LIME));banner.setContentDescription("Доступно обновление ClickHide");TextView title=text("Новая версия "+update.versionName,16,TEXT);title.setTypeface(null,Typeface.BOLD);banner.addView(title);gap(banner,6);TextView details=text(ready?"Обновление скачано. Можно установить.":update.notes.isEmpty()?"Доступно обновление ClickHide.":update.notes,12,MUTED);details.setMaxLines(2);details.setEllipsize(android.text.TextUtils.TruncateAt.END);banner.addView(details);gap(banner,12);banner.addView(Ui.action(this,ready?"Установить обновление":"Скачать и установить",new Appearance(this,viewSettings),()->startActivity(new Intent(this,SettingsActivity.class).putExtra("page","updates").putExtra("downloadVersion",update.versionCode))));body.addView(banner);gap(body,14);}
    private void saveScroll(){if(contentScroll!=null&&!restoringScroll&&renderedPage>=0)scrollPositions[renderedPage]=contentScroll.getScrollY();}
    private void serverRows(LinearLayout box,List<Profile> nodes){if(nodes.size()<=30){for(Profile p:nodes)serverRow(box,p);return;}ServerRows rows=new ServerRows(nodes);virtualLists.add(rows);box.addView(rows,new LinearLayout.LayoutParams(-1,nodes.size()*rows.rowHeight));}
    /** Fixed-height spacers preserve the ScrollView position; only nearby rows own Views. */
    private final class ServerRows extends LinearLayout {
        final List<Profile> nodes;final int rowHeight=dp(Math.max(72,(float)Math.ceil(52*getResources().getConfiguration().fontScale+25)));int first=-1,end=-1;
        ServerRows(List<Profile> profiles){super(MainActivity.this);nodes=profiles;setOrientation(VERTICAL);setContentDescription("Список серверов");}
        void update(){if(contentScroll==null||getWidth()==0)return;int[] listAt=new int[2],scrollAt=new int[2];getLocationOnScreen(listAt);contentScroll.getLocationOnScreen(scrollAt);int top=scrollAt[1]-listAt[1],height=contentScroll.getHeight();int from=Math.max(0,Math.min(nodes.size(),(top-height)/rowHeight)),to=Math.max(from,Math.min(nodes.size(),(top+2*height+rowHeight-1)/rowHeight));if(from==first&&to==end)return;
            for(int i=Math.max(0,first);i<end;i++)pingViews.remove(nodes.get(i).id);first=from;end=to;removeAllViews();View before=new View(MainActivity.this);addView(before,new LinearLayout.LayoutParams(1,from*rowHeight));for(int i=from;i<to;i++){LinearLayout holder=new LinearLayout(MainActivity.this);holder.setOrientation(VERTICAL);serverRow(holder,nodes.get(i));addView(holder,new LinearLayout.LayoutParams(-1,rowHeight));}View after=new View(MainActivity.this);addView(after,new LinearLayout.LayoutParams(1,(nodes.size()-to)*rowHeight));
        }
    }
    private void applyAppearance(){AppSettings s=AppSettings.load(this);String probeKey=s.pingMethod+"|"+s.pingUrl+"|"+s.pingTimeout+"|"+s.proxyPingTimeout+"|"+s.pingRounds;if(!probeKey.equals(lastProbeKey)){lastProbeKey=probeKey;pingGeneration++;latencies.clear();pendingPingIds.clear();}viewSettings=s;if(automaticPingRevision!=ProviderPings.revision()){automaticPingRevision=ProviderPings.revision();latencies.putAll(ProviderPings.snapshot(s));}Appearance a=new Appearance(this,s);lightAppearance=a.light;setTheme(a.light?R.style.AppTheme_Light:R.style.AppTheme);BG=a.bg;CARD=a.card;TEXT=a.text;MUTED=a.muted;LIME=a.accent;BORDER=a.border;getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(a.light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}

    private void eyebrow(String s){TextView e=text(s,10,MUTED);e.setLetterSpacing(.18f);e.setTypeface(null,Typeface.BOLD);body.addView(e);gap(body,16);}
    static String duration(long seconds){long n=Math.max(0,seconds);return String.format(Locale.ROOT,"%02d:%02d:%02d",n/3600,(n/60)%60,n%60);}
    private void updateTimer(){if(timer!=null){String value=duration(TunnelService.elapsedSeconds());if(!value.contentEquals(timer.getText()))timer.setText(value);}if(memory!=null&&SystemClock.elapsedRealtime()-lastMemoryAt>=5000){lastMemoryAt=SystemClock.elapsedRealtime();io.execute(()->{AppMemory.Sample sample=AppMemory.read(getApplicationContext());runOnUiThread(()->{if(uiVisible&&memory!=null){memory.setText(sample.label());memory.setContentDescription("ОЗУ ClickHide · "+sample.detail());}});});}}
    private void connection(){
        Appearance a=new Appearance(this,viewSettings);
        if (viewSettings.connectionPosition.equals("card")) {
            LinearLayout hero = card();
            hero.setPadding(dp(18),dp(14),dp(12),dp(14));
            hero.setBackground(gradientSurface(Appearance.mix(CARD,LIME,.12f),CARD,28));
            hero.setElevation(dp(3));
            hero.setOrientation(LinearLayout.HORIZONTAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView status = text(connectionStatus(),20,TEXT);
            status.setTypeface(null,Typeface.BOLD);
            status.setMaxLines(2);
            info.addView(status);
            if (TunnelService.running) {
                info.addView(connectionTimer(LIME));
            }
            hero.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            PowerView power = new PowerView();
            powerView = power;
            Motion.pressable(power,.93f);
            power.setContentDescription(connectionAction(TunnelService.running));
            power.setEnabled(!TunnelService.busy);
            power.setOnClickListener(v->{Ui.feedback(v);toggle();});
            hero.addView(power,new LinearLayout.LayoutParams(dp(92),dp(92)));
            body.addView(hero);
            gap(body,18);
        }
        if(viewSettings.memoryMonitor){memory=text("ОЗУ ClickHide…",11,MUTED);memory.setPadding(dp(4),0,0,dp(10));memory.setContentDescription("ОЗУ ClickHide");body.addView(memory);lastMemoryAt=0;updateTimer();}
        if(!TunnelService.error.isEmpty()){TextView error=text(TunnelService.error,12,0xffef9999);error.setPadding(dp(14),dp(12),dp(14),dp(12));error.setBackground(shape(a.announcement,14));error.setOnClickListener(v->error("Подключение",TunnelService.error));body.addView(error);gap(body,12);}
        catalogControls();catalogHost=new LinearLayout(this);catalogHost.setOrientation(1);body.addView(catalogHost);renderCatalog();
    }

    private void reconcileMeasurements(List<Profile> fresh)throws Exception{
        Map<String,String> next=new HashMap<>();Set<String> changed=new HashSet<>();
        for(Profile p:fresh){String key=SubscriptionSync.identity(p);next.put(p.id,key);if(profileSignatures.containsKey(p.id)&&!key.equals(profileSignatures.get(p.id)))changed.add(p.id);}
        if(!changed.isEmpty()){cancelPings();ProviderPings.invalidate(changed);for(String id:changed)latencies.remove(id);}
        latencies.keySet().retainAll(next.keySet());profileSignatures.clear();profileSignatures.putAll(next);
    }
    private void catalogControls() {
        if (profiles.isEmpty() && subscriptions.isEmpty()) return;
        if (profiles.isEmpty()) {
            TextView title = text("Серверы",20,TEXT);
            title.setTypeface(null,Typeface.BOLD);
            body.addView(title);
        } else {
            LinearLayout controls = new LinearLayout(this);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout filters = new LinearLayout(this);
            filters.setGravity(Gravity.CENTER_VERTICAL);
            filters.setPadding(dp(3),dp(2),dp(3),dp(2));
            filters.setBackground(shape(CARD,24));
            allFilter = filterChip("Все",()->setCatalogFilter(false));
            favoriteFilter = filterChip("Избранное",()->setCatalogFilter(true));
            filters.addView(allFilter,new LinearLayout.LayoutParams(0,dp(44),1));
            filters.addView(favoriteFilter,new LinearLayout.LayoutParams(0,dp(44),1));
            controls.addView(filters,new LinearLayout.LayoutParams(0,-2,1));
            sortButton = Ui.tool(this,"sort","Сортировка серверов",new Appearance(this,viewSettings),this::chooseCatalogSort);
            LinearLayout.LayoutParams sortBounds = new LinearLayout.LayoutParams(dp(48),dp(48));
            sortBounds.setMargins(dp(8),0,0,0);
            controls.addView(sortButton,sortBounds);
            body.addView(controls);
        }
        gap(body,12);
    }
    private TextView filterChip(String title,Runnable action){TextView chip=text(title,12,TEXT);chip.setGravity(Gravity.CENTER);chip.setSingleLine(true);chip.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);chip.setTypeface(null,Typeface.BOLD);chip.setFocusable(true);chip.setOnClickListener(v->{Ui.feedback(v);action.run();});return chip;}
    private void setCatalogFilter(boolean favorites){favoritesOnly=favorites;getSharedPreferences("aster",0).edit().putBoolean("catalogFavorites",favorites).apply();renderCatalog();}
    private void chooseCatalogSort(){String[] labels={"Порядок провайдера","По названию","По задержке"};int selected=Arrays.asList(ServerCatalog.SORTS).indexOf(catalogSort);new AppDialog(this).setTitle("Сортировка серверов").setSingleChoiceItems(labels,selected,(dialog,index)->{catalogSort=ServerCatalog.SORTS[index];getSharedPreferences("aster",0).edit().putString("catalogSort",catalogSort).apply();dialog.dismiss();renderCatalog();}).setNegativeButton("Отмена",null).show();}
    private void renderCatalog(){
        if(!uiVisible||catalogHost==null||page!=0)return;catalogHost.removeAllViews();pingViews.clear();virtualLists.clear();Appearance a=new Appearance(this,viewSettings);
        if (!profiles.isEmpty()) {
        boolean filterChanged=allFilter.isSelected()==favoritesOnly&&allFilter.getBackground()!=null;allFilter.setSelected(!favoritesOnly);favoriteFilter.setSelected(favoritesOnly);allFilter.setBackground(touchSurface(!favoritesOnly?a.selected:CARD,22,0));favoriteFilter.setBackground(touchSurface(favoritesOnly?a.selected:CARD,22,0));if(filterChanged){Motion.tint(allFilter,favoritesOnly?a.selected:CARD,!favoritesOnly?a.selected:CARD);Motion.tint(favoriteFilter,!favoritesOnly?a.selected:CARD,favoritesOnly?a.selected:CARD);Motion.enter(catalogHost,0);}allFilter.setTextColor(!favoritesOnly?LIME:MUTED);favoriteFilter.setTextColor(favoritesOnly?LIME:MUTED);allFilter.setContentDescription("Все серверы");favoriteFilter.setContentDescription("Избранные серверы");sortButton.setSelected(!catalogSort.equals("default"));sortButton.setBackground(touchSurface(sortButton.isSelected()?a.selected:CARD,22,0));
        }
        List<Profile> visible=ServerCatalog.select(profiles,subscriptions,"",favoritesOnly,catalogSort,latencies);
        Map<String,List<Profile>> groups=new LinkedHashMap<>();for(Profile profile:visible)groups.computeIfAbsent(profile.subscriptionId,key->new ArrayList<>()).add(profile);
        boolean filtered=favoritesOnly;for(Subscription sub:subscriptions){List<Profile> nodes=groups.getOrDefault(sub.id,Collections.emptyList());if(!filtered||!nodes.isEmpty())subscriptionCard(sub,nodes);}
        List<Profile> custom=groups.getOrDefault("",Collections.emptyList());if(!custom.isEmpty()){LinearLayout box=card(),header=new LinearLayout(this);box.setPadding(dp(4),dp(10),dp(4),dp(4));header.setGravity(Gravity.CENTER_VERTICAL);TextView title=text("Свои серверы",15,TEXT);title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(10),0,0,0);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));View ping=Ui.tool(this,"ping","Проверить пинг своих серверов",a,()->pingProfiles(custom));header.addView(ping,new LinearLayout.LayoutParams(dp(44),dp(44)));box.addView(header);serverRows(box,custom);catalogHost.addView(box);}
        if(visible.isEmpty()&&(subscriptions.isEmpty()||favoritesOnly&&!profiles.isEmpty())){LinearLayout empty=card();String title=profiles.isEmpty()&&subscriptions.isEmpty()?"Добавьте подписку":favoritesOnly?"Пока нет избранных":"Серверы не найдены";empty.addView(text(title,18,TEXT));gap(empty,8);empty.addView(text(profiles.isEmpty()&&subscriptions.isEmpty()?"Вставьте ссылку или отсканируйте QR-код.":favoritesOnly?"Нажмите звезду рядом с сервером — он появится здесь.":"Обновите подписку или покажите все серверы.",13,MUTED));gap(empty,14);empty.addView(Ui.action(this,profiles.isEmpty()&&subscriptions.isEmpty()?"Добавить подписку":"Показать все серверы",a,()->{if(profiles.isEmpty()&&subscriptions.isEmpty())addMenu();else{setCatalogFilter(false);}}));catalogHost.addView(empty);}
        catalogHost.post(()->{for(ServerRows rows:virtualLists)rows.update();});
    }
    private void toggleFavorite(Profile p){try{store.setFavorite(p.id,!p.favorite);load();renderCatalog();toast(p.favorite?"Убрано из избранного":"Добавлено в избранное");}catch(Exception e){error("Избранное",e.getMessage());}}

    private String connectionStatus() {
        if (TunnelService.busy) return TunnelService.state;
        return TunnelService.running ? "Подключено" : "Отключено";
    }
    private TextView connectionTimer(int color) {
        timer = text(duration(TunnelService.elapsedSeconds()),19,color);
        timer.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        timer.setContentDescription("Длительность подключения");
        return timer;
    }
    private GradientDrawable gradientSurface(int start,int end,int radius) {
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});
        background.setCornerRadius(dp(radius));
        return background;
    }
    private void connectionDock() {
        Appearance colors = new Appearance(this,viewSettings);
        boolean connected = TunnelService.running, busy = TunnelService.busy;
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(12),dp(10),dp(16),dp(10));
        int ink = connected || busy ? TEXT : colors.light ? Color.WHITE : 0xff092820;
        int start = connected || busy ? colors.selected : LIME;
        int end = connected || busy ? CARD : Appearance.mix(LIME, colors.light ? Color.BLACK : Color.WHITE,.12f);
        dock.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x24000000),gradientSurface(start,end,27),shape(Color.WHITE,27)));
        dock.setElevation(dp(3));
        dock.setContentDescription(busy?TunnelService.state:connectionAction(connected));
        dock.setEnabled(!busy);
        dock.setFocusable(true);
        dock.setOnClickListener(v->{Ui.feedback(v);toggle();});
        Motion.pressable(dock,.98f);
        ImageView symbol = new ImageView(this);
        symbol.setPadding(dp(10),dp(10),dp(10),dp(10));
        symbol.setBackground(shape(Appearance.mix(start,ink,.14f),22));
        symbol.setImageDrawable(new Ui.Glyph("power",ink));
        dock.addView(symbol,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(12),0,0,0);
        TextView title = text(busy?TunnelService.state:connectionAction(connected),16,ink);
        title.setTypeface(null,Typeface.BOLD);
        title.setMaxLines(2);
        labels.addView(title);
        if (connected && !busy) labels.addView(connectionTimer(LIME));
        else if (!busy) labels.addView(text(connectionStatus(),12,ink));
        dock.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        dock.setMinimumHeight(dp(74));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1,-2);
        bounds.setMargins(0,dp(6),0,dp(6));
        root.addView(dock,bounds);
    }

    private void subscriptionCard(Subscription s,List<Profile> nodes){
        Appearance a=new Appearance(this,viewSettings);LinearLayout box=card();box.setTag("home-subscription:"+s.id);box.setPadding(0,0,0,dp(6));long used=SubscriptionHeader.used(s);String traffic=s.uploaded>=0||s.downloaded>=0?"Трафик: "+bytes(used)+" / "+(s.total>0?bytes(s.total):"∞"):"Трафик: нет данных";
        box.addView(new SubscriptionHeader(this,a,s,updating.contains(s.id),traffic,viewSettings.pingMethod.equals("head")?"via Proxy HEAD":viewSettings.pingMethod.equals("http")?"via Proxy GET":"TCP",()->refreshSubscription(s,true),()->pingSubscription(s),()->subscriptionMenu(s)));
        if(!s.lastError.isEmpty()){TextView problem=text(s.lastError,12,0xffefa989);problem.setPadding(dp(14),dp(4),dp(14),dp(10));problem.setMaxLines(3);problem.setOnClickListener(v->error("Обновление подписки",s.lastError));box.addView(problem);}
        String note=s.customNote.isEmpty()?s.announce:s.customNote;if(!note.isEmpty()){TextView announcement=text(note,12,TEXT);announcement.setTextIsSelectable(true);announcement.setPadding(dp(11),dp(9),dp(11),dp(9));announcement.setBackground(shape(a.announcement,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(14),0,dp(14),dp(6));box.addView(announcement,p);}
        serverRows(box,nodes);catalogHost.addView(box);gap(catalogHost,14);
    }
    private void serverRow(LinearLayout parent,Profile p){
        boolean active=p.id.equals(TunnelService.running?TunnelService.activeProfileId:store.selected());Appearance a=new Appearance(this,viewSettings);LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(11),dp(14),dp(11));row.setMinimumHeight(dp(62));row.setBackground(touchSurface(active?a.selected:CARD,18,0));View marker=new View(this);marker.setBackground(shape(active?LIME:Color.TRANSPARENT,4));row.addView(marker,new LinearLayout.LayoutParams(dp(3),dp(34)));LinearLayout column=new LinearLayout(this);column.setOrientation(1);column.setPadding(dp(12),0,dp(6),0);TextView name=text(p.name,15,active?LIME:TEXT);name.setMaxLines(2);name.setHorizontallyScrolling(false);name.setTag("server-name");name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setTypeface(null,Typeface.BOLD);column.addView(name);gap(column,4);LinearLayout details=new LinearLayout(this);details.setGravity(Gravity.CENTER_VERTICAL);TextView protocol=text(p.description(),11,MUTED);protocol.setSingleLine(true);protocol.setEllipsize(android.text.TextUtils.TruncateAt.END);details.addView(protocol,new LinearLayout.LayoutParams(0,-2,1));TextView latency=text(latency(p.id),12,MUTED);paintLatency(latency,p.id);latency.setGravity(Gravity.RIGHT);latency.setContentDescription((LatencyProbe.usesHttp(p,viewSettings)?viewSettings.pingMethod.equals("head")?"via Proxy HEAD":"via Proxy GET":"TCP")+"-пинг: "+p.name);pingViews.put(p.id,latency);latency.setTextSize(11);latency.setPadding(dp(6),0,0,0);details.addView(latency,new LinearLayout.LayoutParams(-2,-2));column.addView(details);row.addView(column,new LinearLayout.LayoutParams(0,-2,1));View favorite=Ui.tool(this,p.favorite?"star-filled":"star",(p.favorite?"Убрать из избранного: ":"В избранное: ")+p.name,a,()->toggleFavorite(p));favorite.setSelected(p.favorite);LinearLayout.LayoutParams favoriteBounds=new LinearLayout.LayoutParams(dp(44),dp(44));favoriteBounds.setMargins(dp(4),0,0,0);row.addView(favorite,favoriteBounds);row.setOnClickListener(v->selectServer(p));Motion.pressable(row,.985f);if(p.subscriptionId.isEmpty())row.setOnLongClickListener(v->{profileActions(p);return true;});row.setContentDescription("Выбрать сервер: "+p.name);parent.addView(new SwipePingRow(this,row,a,()->pingProfiles(Collections.singletonList(p)),()->deleteServer(p),p.name));View divider=new View(this);divider.setBackgroundColor(BORDER);LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(.5f));line.setMargins(dp(16),0,dp(14),0);parent.addView(divider,line);
    }

    private void deleteServer(Profile p){if(!editable())return;if(!updating.isEmpty()){toast("Дождитесь обновления подписок");return;}new AppDialog(this).setTitle("Удалить с этого устройства?").setMessage(p.name+(p.subscriptionId.isEmpty()?"\n\nБудет удалён только этот сервер.":"\n\nБудет удалён только сохранённый ключ. Сервер подписки может вернуться после обновления.")).setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->{if(!editable())return;if(!updating.isEmpty()){toast("Дождитесь обновления подписок");return;}try{cancelPings();store.removeLocalProfile(p.id);load();render();toast("Сервер удалён с устройства");}catch(Exception failure){error("Сервер",failure.getMessage());}}).show();}

    private void selectServer(Profile p){
        if(!storeHealthy)return;if(TunnelService.busy||startRequested){toast("Дождитесь переключения сервера");return;}if(!updating.isEmpty()){toast("Дождитесь обновления подписок");return;}
        if(p.id.equals(store.selected())&&(!TunnelService.running||p.id.equals(TunnelService.activeProfileId)))return;store.select(p.id);
        if(TunnelService.running){startRequested=true;handler.postDelayed(()->startRequested=false,1500);startForegroundService(new Intent(this,TunnelService.class).setAction("switch"));}
        render();
    }
    private void openProviderUrl(String value){String safe=SubscriptionClient.safeWebUrl(value);if(safe.isEmpty())return;try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(safe)));}catch(ActivityNotFoundException unavailable){toast("Не найдено приложение для открытия ссылки");}}
    private String date(long value){return new java.text.SimpleDateFormat("dd.MM HH:mm",Locale.getDefault()).format(new Date(value));}
    private String plural(int count,String one,String few,String many){int n=count%100;if(n>=11&&n<=14)return many;n%=10;return n==1?one:n>=2&&n<=4?few:many;}
    private String bytes(long n){if(n>=1073741824L)return String.format(Locale.getDefault(),"%.1f ГБ",n/1073741824.0);if(n>=1048576)return String.format(Locale.getDefault(),"%.0f МБ",n/1048576.0);return String.format(Locale.getDefault(),"%.0f КБ",n/1024.0);}
    private void settingsPage(){
        new SettingsScreen(this,body,new SettingsScreen.Host(){
            public void changed(){TunnelService.configureLogging(AppSettings.load(MainActivity.this));load();render();}
            public void backup(){backupDialog(false);}public void restore(){if(editable())backupDialog(true);}
            public void logs(){showTunnelLogs();}public void about(){showAbout();}
        }).render();
    }
    private String latency(String id){return PingResult.label(latencies.get(id),viewSettings.pingDisplay);}
    private void paintLatency(TextView view,String id){Long value=latencies.get(id);view.setText(latency(id));view.setTextColor(value==null||value==-2||viewSettings.pingDisplay.equals("time")?MUTED:value<0?0xffef9090:0xff58d28d);view.setTooltipText(PingResult.description(value));}
    private void pingAll(){lastPingAt=SystemClock.elapsedRealtime();pingProfiles(new ArrayList<>(profiles));}
    private void pingSubscription(Subscription subscription){List<Profile> nodes=new ArrayList<>();for(Profile p:profiles)if(p.subscriptionId.equals(subscription.id))nodes.add(p);if(nodes.isEmpty()){toast("В подписке ещё нет серверов");return;}pingProfiles(nodes);}
    private void pingProfiles(List<Profile> snapshot){
        AppSettings preferences=AppSettings.load(this);TunnelService.log("Пинг: "+(preferences.pingMethod.equals("head")?"Proxy HEAD":preferences.pingMethod.equals("http")?"Proxy GET":"TCP, UDP-профили через GET")+" · "+snapshot.size()+" серверов · TCP "+preferences.pingTimeout+" мс · Proxy "+preferences.proxyPingTimeout+" мс");final int generation=pingGeneration;List<Profile> http=new ArrayList<>(),tcp=new ArrayList<>();final SocksHttp.Cancellation cancellation=pingCancellation;
        pingTasks.removeIf(Future::isDone);for(Profile p:snapshot){if(!pendingPingIds.add(p.id))continue;latencies.put(p.id,-2L);TextView view=pingViews.get(p.id);if(view!=null)view.setText("…");if(LatencyProbe.usesHttp(p,preferences))http.add(p);else tcp.add(p);}
        pingTasks.addAll(TcpProbes.submit(pingWorkers,tcp,preferences,cancellation,(id,value)->pingResult(id,value,generation)));
        if(!http.isEmpty())pingTasks.add(pingWorkers.submit(()->HttpProbeClient.measureMany(getApplicationContext(),http,preferences,(id,value)->pingResult(id,value,generation))));updatePingButtons();
    }
    void prepareForReset(){uiVisible=false;UiSignals.remove(runtimeChanged);handler.removeCallbacksAndMessages(null);cancelPings();pingWorkers.shutdownNow();io.shutdownNow();}
    private void cancelPings(){pingGeneration++;pingCancellation.cancel();pingCancellation=new SocksHttp.Cancellation();for(Future<?> task:pingTasks)task.cancel(true);pingTasks.clear();pingWorkers.purge();for(String id:pendingPingIds)latencies.remove(id);pendingPingIds.clear();}
    private void pingResult(String id,long measured,int generation){runOnUiThread(()->{if(isDestroyed()||generation!=pingGeneration)return;pendingPingIds.remove(id);latencies.put(id,measured);TextView current=pingViews.get(id);if(current!=null){paintLatency(current,id);Motion.changed(current);}updatePingButtons();if(pendingPingIds.isEmpty()&&catalogSort.equals("latency"))renderCatalog();});}

    private void updatePingButtons(){for(Map.Entry<String,TextView> entry:groupPingButtons.entrySet()){TextView button=entry.getValue();boolean waiting=false;for(Profile p:profiles)if(p.subscriptionId.equals(entry.getKey())&&pendingPingIds.contains(p.id)){waiting=true;break;}button.setText(waiting?"…":"◴");button.setTextColor(waiting?LIME:MUTED);button.setEnabled(!waiting);}}
    private void showTunnelLogs(){
        TextView content=text(TunnelService.logs().isEmpty()?"Событий туннеля пока нет.":TunnelService.logs(),12,TEXT);content.setTypeface(Typeface.MONOSPACE);content.setTextIsSelectable(true);content.setPadding(dp(18),dp(12),dp(18),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(content);
        new AppDialog(this).setTitle("Логи туннеля").setMessage("Запуски, остановки и ошибки. Секреты профилей скрываются.").setView(scroll).setPositiveButton("Закрыть",null).setNeutralButton("Скопировать",(d,w)->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ClickHide logs",TunnelService.logs()));toast("Журнал скопирован");}).setNegativeButton("Очистить",(d,w)->TunnelService.clearLogs()).show();
    }
    private void showAbout(){
        String details="ClickHide "+AppInfo.VERSION+"\nAndroid 8.0+ · ARM64\n\nsing-box 1.14.4 · Xray 26.10.21 · Mieru 3.39.0\n\nUser-Agent: "+SubscriptionClient.USER_AGENT+"\nHWID установки: "+ClientIdentity.get().hwid+"\nAndroid "+ClientIdentity.get().osVersion+" · "+ClientIdentity.get().model+"\n\nGPL-3.0-or-later. Серверы и подписки в приложение не включены. Сетевые ядра sing-box и Mieru: GPL-3.0, Xray: MPL-2.0. libbox.aar — сборка singbox-android/libbox.\n\nПоддерживаются VLESS, Trojan, NaiveProxy, AnyTLS, Mieru, HY2, TUIC; gRPC, XHTTP, Reality. Зашифрованные happ:// и incy:// ссылки не поддерживаются.";
        TextView text=text(details,13,TEXT);text.setTextIsSelectable(true);text.setPadding(dp(20),dp(12),dp(20),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(text);
        new AppDialog(this).setTitle("О ClickHide").setView(scroll).setPositiveButton("Закрыть",null).setNegativeButton("Лицензии",(d,w)->showLicenses()).show();
    }
    private void showLicenses(){try{String[] names=getAssets().list("licenses");new AppDialog(this).setTitle("Лицензии").setItems(names,(d,index)->{try(InputStream in=getAssets().open("licenses/"+names[index])){TextView license=text(readLimited(in),12,TEXT);license.setTextIsSelectable(true);license.setPadding(dp(18),dp(12),dp(18),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(license);new AppDialog(this).setTitle(names[index]).setView(scroll).setPositiveButton("Закрыть",null).show();}catch(Exception invalid){error("Лицензия","Не удалось открыть текст");}}).show();}catch(Exception invalid){error("Лицензии","Не удалось открыть список");}}
    private void backupDialog(boolean restore){
        EditText password=new EditText(this);password.setSingleLine(true);password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setHint("Пароль — минимум 8 символов");password.setPadding(dp(20),dp(12),dp(20),dp(12));
        AlertDialog dialog=new AppDialog(this).setTitle(restore?"Восстановить копию":"Создать резервную копию").setMessage(restore?"Укажите пароль копии. Перед заменой данных будет показан состав копии.":"Копия содержит подписки, ключи серверов и настройки. Она будет зашифрована вашим паролем; HWID установки в неё не входит.").setView(password).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{char[] secret=password.getText().toString().toCharArray();if(secret.length<8){Arrays.fill(secret,'\0');password.setError("Нужно не меньше 8 символов");return;}password.setText("");dialog.dismiss();
            if(restore){if(restorePassword!=null)Arrays.fill(restorePassword,'\0');restorePassword=secret;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),103);}
            else{toast("Подготавливаем зашифрованную копию…");io.execute(()->{try{byte[] encrypted=BackupCodec.export(this,secret);runOnUiThread(()->{if(isDestroyed()){Arrays.fill(encrypted,(byte)0);return;}if(pendingBackup!=null)Arrays.fill(pendingBackup,(byte)0);pendingBackup=encrypted;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"ClickHide-backup.chbak"),102);});}catch(Exception failure){runOnUiThread(()->error("Резервная копия",failure.getMessage()));}finally{Arrays.fill(secret,'\0');}});}
        }));dialog.show();
    }
    private void backupResult(int request,int result,Intent data){
        if(result!=RESULT_OK||data==null||data.getData()==null){if(pendingBackup!=null){Arrays.fill(pendingBackup,(byte)0);pendingBackup=null;}if(restorePassword!=null){Arrays.fill(restorePassword,'\0');restorePassword=null;}return;}
        Uri target=data.getData();if(request==102){byte[] encrypted=pendingBackup;pendingBackup=null;if(encrypted==null){error("Копия","Повторите создание копии после перезапуска экрана");return;}io.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(target,"wt")){if(out==null)throw new IOException("Не удалось открыть файл");out.write(encrypted);runOnUiThread(()->toast("Зашифрованная копия сохранена"));}catch(Exception failure){runOnUiThread(()->error("Копия","Не удалось сохранить файл"));}finally{Arrays.fill(encrypted,(byte)0);}});}
        else{char[] password=restorePassword;restorePassword=null;if(password==null){error("Копия","Введите пароль ещё раз");return;}io.execute(()->{try(InputStream in=getContentResolver().openInputStream(target)){if(in==null)throw new IOException("Не удалось открыть файл");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8*1024*1024)throw new IOException("Копия больше 8 МБ");bytes.write(buffer,0,n);}byte[] encrypted=bytes.toByteArray();BackupCodec.Restored restored;try{restored=BackupCodec.inspect(encrypted,password);}finally{Arrays.fill(encrypted,(byte)0);}runOnUiThread(()->{if(isDestroyed())return;new AppDialog(this).setTitle("Восстановить данные?").setMessage("В копии: "+restored.state.subscriptions.size()+" подписок, "+restored.state.profiles.size()+" серверов и настройки. Текущие данные будут заменены. HWID этого устройства сохранится.").setNegativeButton("Отмена",null).setPositiveButton("Восстановить",(d,w)->{if(!editable())return;io.execute(()->{try{BackupCodec.restore(this,restored);runOnUiThread(()->{load();render();toast("Копия восстановлена");});}catch(Exception failure){runOnUiThread(()->error("Восстановление",failure.getMessage()));}});}).show();});}catch(Exception failure){runOnUiThread(()->error("Восстановление",failure.getMessage()));}finally{Arrays.fill(password,'\0');}});}
    }
    private static String connectionAction(boolean connected) {
        if (!connected) return "Включить VPN";
        return TunnelService.managedByAndroid() ? "Настройки VPN Android" : "Выключить VPN";
    }

    private void toggle(){
        if(TunnelService.busy||(!TunnelService.running&&startRequested)){toast("Дождитесь завершения операции");return;}
        if (TunnelService.running && TunnelService.managedByAndroid()) {
            startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));
            return;
        }
        if(TunnelService.running){startService(new Intent(this,TunnelService.class).setAction("stop"));return;}
        if(selected()==null){addMenu();return;}
        if(!AppSettings.load(this).tunnelMode.equals("proxy")){Intent prepare=android.net.VpnService.prepare(this);if(prepare!=null){startActivityForResult(prepare,100);return;}}startVpn();
    }
    private void startVpn(){
        startRequested=true;handler.postDelayed(()->startRequested=false,3000);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},200);
        startForegroundService(new Intent(this,TunnelService.class));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        if(request==102||request==103){super.onActivityResult(request,result,data);backupResult(request,result,data);return;}
        super.onActivityResult(request,result,data);if(result!=RESULT_OK)return;
        if(request==100)startVpn();
        if(request==101&&data!=null&&data.getData()!=null){Uri uri=data.getData();io.execute(()->{try(InputStream in=getContentResolver().openInputStream(uri)){String text=readLimited(in);runOnUiThread(()->importText(text,""));}catch(Exception e){runOnUiThread(()->error("Не удалось прочитать файл",e.getMessage()));}});}
    }
    private boolean editable(){if(!storeHealthy){toast("Сначала восстановите доступ к хранилищу");return false;}if(TunnelService.running||TunnelService.busy||startRequested){toast("Сначала отключите VPN");return false;}return true;}
    private void addMenu(){openImport("",false);}
    private void customMenu(){if(!editable())return;new AppDialog(this).setTitle("Свой сервер").setItems(new String[]{"Вставить ссылку или список","Открыть JSON / TXT","Настроить вручную"},(d,i)->{if(i==0)importDialog();else if(i==1){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),101);}else manual();}).show();}
    private EditText field(LinearLayout form,String hint,boolean secret){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setTextSize(14);e.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));form.addView(e,new LinearLayout.LayoutParams(-1,dp(53)));return e;}
    private void subscriptionDialog(String initialUrl){
        if(!editable())return;LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(10),dp(20),dp(12));
        EditText url=field(form,"https://… — адрес подписки",false);url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(initialUrl);
        form.addView(button("Вставить адрес из буфера",false,()->{ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(clipboard.hasPrimaryClip()&&clipboard.getPrimaryClip().getItemCount()>0){CharSequence text=clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);if(text!=null)url.setText(text.toString().trim());}}));gap(form,12);
        form.addView(text("Автообновление подписки",12,MUTED));Spinner interval=new ChoiceSpinner(this,"Автообновление подписки");String[] intervals={"По настройкам подписки","Выключено","Каждый час","Раз в 6 часов","Раз в 12 часов","Раз в сутки"};int[] hours={-1,0,1,6,12,24};interval.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,intervals));interval.setSelection(0);form.addView(interval);form.addView(text("В фоне по расписанию Android и при открытии приложения. По умолчанию — 1 час, если провайдер не передал интервал.",11,MUTED));
        form.addView(text("User-Agent: "+SubscriptionClient.USER_AGENT+". HWID отправляется автоматически.",11,MUTED));

        TextView problem=text("",12,Color.rgb(255,177,145));form.addView(problem);ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog dialog=new AppDialog(this).setTitle("Добавить подписку").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{try{
            Subscription s=new Subscription();s.url=url.getText().toString().trim();s.userAgent="";s.followProvider=interval.getSelectedItemPosition()==0;s.refreshHours=s.followProvider?(s.providerRefreshHours>=0?s.providerRefreshHours:AppSettings.load(this).defaultRefreshHours):hours[interval.getSelectedItemPosition()];
            s=store.putSubscription(s);dialog.dismiss();page=0;load();render();refreshSubscription(s,true);
        }catch(Exception e){problem.setText(e.getMessage()==null?"Проверьте адрес подписки":e.getMessage());}}));dialog.show();
    }
    private void subscriptionMenu(Subscription s){new AppDialog(this).dangerItem(1).setTitle("Подписка").setItems(new String[]{"Обновить серверы","Удалить подписку"},(d,i)->{if(!editable())return;if(i==0)refreshSubscription(s,true);else new AppDialog(this).setTitle("Удалить подписку?").setMessage("Подписка и её серверы будут удалены с этого устройства.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(x,y)->{try{store.deleteSubscription(s.id);load();render();}catch(Exception e){error("Подписка",e.getMessage());}}).show();}).show();}

    private void launchActions(){AppSettings settings=AppSettings.load(this);if(settings.updateOnLaunch&&settings.backgroundUpdates)for(Subscription sub:new ArrayList<>(subscriptions))if(sub.refreshHours>0)refreshSubscription(sub,false);if(settings.pingOnLaunch)ProviderPings.all(this);}
    private void refreshDue(){if(!storeHealthy||isFinishing()||isDestroyed()||!AppSettings.load(this).backgroundUpdates)return;long now=System.currentTimeMillis();for(Subscription s:new ArrayList<>(subscriptions))if(s.due(now))refreshSubscription(s,false);}
    private void refreshSubscription(Subscription s,boolean visible){if(!storeHealthy||isDestroyed()||isFinishing())return;updating.add(s.id);render();SubscriptionRefresh.start(this,s).thenAccept(result->runOnUiThread(()->{if(isDestroyed()||isFinishing())return;load();render();if(visible)toast(result.success?"Подписка обновлена":result.error);}));}

    private String subscriptionError(Exception e){if(e instanceof Profile.SubscriptionNotice||e instanceof Profile.SubscriptionDataException||e instanceof SubscriptionClient.DownloadProblem)return e.getMessage();if(e instanceof IOException)return "Не удалось загрузить подписку. Проверьте подключение к сети.";return "Подписка не содержит корректных поддерживаемых серверов.";}
    private void importDialog(){importDialog(null);}
    private void importDialog(Subscription target){
        if(!editable())return;EditText edit=new EditText(this);edit.setHint("vless://…\nanytls://…\nили JSON / Base64");edit.setTextSize(13);edit.setMinLines(4);edit.setMaxLines(10);edit.setPadding(dp(20),dp(10),dp(20),dp(10));edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog dialog=new AppDialog(this).setTitle(target==null?"Импорт своего сервера":"Серверы для "+target.name).setMessage(target==null?"Вставьте одну или несколько серверных ссылок либо JSON.":"Этот список станет кэшем выбранной подписки. Следующее успешное обновление по URL заменит его.").setView(edit).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String value=edit.getText().toString().trim();if(value.isEmpty()){edit.setError("Вставьте ссылку или конфигурацию");return;}if(target==null&&value.startsWith("https://")){dialog.dismiss();subscriptionDialog(value);return;}try{
            if(target==null)store.addCustom(Profile.parse(value));else{Profile.ParsedSubscription parsed=Profile.parseSubscription(value);SubscriptionClient.Result result=new SubscriptionClient.Result(parsed.profiles);result.skipped=parsed.skipped;result.title=target.name;result.uploaded=target.uploaded;result.downloaded=target.downloaded;result.total=target.total;result.expires=target.expires;result.announce=target.announce;result.webUrl=target.webUrl;result.supportUrl=target.supportUrl;store.completeSubscription(target.id,target.requestKey(),result,System.currentTimeMillis());}
            dialog.dismiss();page=0;load();render();toast("Серверы добавлены");
        }catch(Exception e){edit.setError(e.getMessage()==null?"Проверьте формат":e.getMessage());}}));dialog.show();
    }
    private void importText(String raw,String source){if(!editable())return;try{String value=raw.trim();if(value.startsWith("https://")){subscriptionDialog(value);return;}store.addCustom(Profile.parse(value));page=0;load();render();toast("Серверы добавлены");}catch(Exception e){error("Не удалось импортировать",e.getMessage());}}
    private static String readLimited(InputStream in)throws IOException{if(in==null)throw new IOException("Пустой файл");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)throw new IOException("Размер больше 2 МБ");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);}
    private void profileActions(Profile p){
        if(!p.subscriptionId.isEmpty())return;new AppDialog(this).setTitle(p.name).setItems(new String[]{"Переименовать","Удалить"},(d,index)->{if(!editable())return;if(index==1){new AppDialog(this).setTitle("Удалить сервер?").setMessage(p.name).setNegativeButton("Отмена",null).setPositiveButton("Удалить",(x,y)->{try{store.removeProfile(p.id);load();render();}catch(Exception failed){error("Сервер",failed.getMessage());}}).show();return;}EditText edit=new EditText(this);edit.setSingleLine(true);edit.setText(p.name);new AppDialog(this).setTitle("Название сервера").setView(edit).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",(x,y)->{try{store.renameProfile(p.id,edit.getText().toString());load();render();}catch(Exception failed){error("Сервер",failed.getMessage());}}).show();}).show();
    }
    private void manual(){if(!editable())return;new ServerEditor(this,p->{if(!editable())throw new Exception("Сначала отключите VPN");if(store.addCustom(Arrays.asList(p))==0)throw new Exception("Этот сервер уже добавлен");page=0;load();render();toast("Свой сервер добавлен");}).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void error(String title,String message){if(!isFinishing())new AppDialog(this).setTitle(title).setMessage(message==null?"Неизвестная ошибка":message).setPositiveButton("Понятно",null).show();}
    private final class PowerView extends View {
        final Paint paint=new Paint(3);
        PowerView(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setClickable(true);setFocusable(true);}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();syncPower();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.38f;
            float level=Math.max(0f,Math.min(1f,powerLevel<0?(TunnelService.running?1f:0f):powerLevel));
            if(powerGlow>0f&&powerGlow<1f){float wave=Motion.ENTER.getInterpolation(powerGlow);paint.setStyle(Paint.Style.FILL);paint.setColor(LIME);paint.setAlpha(Math.round(70*(1f-wave)));c.drawCircle(x,y,r+dp(10)*wave,paint);paint.setAlpha(255);}
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(Appearance.mix(BORDER,LIME,.35f*level));c.drawCircle(x,y,r+dp(8),paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(Appearance.mix(Appearance.mix(CARD,LIME,.13f),LIME,level));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(dp(5));paint.setColor(Appearance.mix(LIME,BG,level));
            c.drawArc(x-dp(23),y-dp(23),x+dp(23),y+dp(23),-45,270,false,paint);c.drawLine(x,y-dp(30),x,y-dp(3),paint);
            if(TunnelService.busy){
                // Indeterminate ring: rotates steadily while its length breathes, like system progress indicators.
                long now=SystemClock.uptimeMillis();float turn=(now%1400)/1400f*360f,phase=(now%1800)/1800f,sweep=50f+130f*Motion.STANDARD.getInterpolation(phase<.5f?phase*2f:2f-phase*2f);
                paint.setStrokeWidth(dp(2.5f));paint.setColor(LIME);float ring=r+dp(8);c.drawArc(x-ring,y-ring,x+ring,y+ring,turn-90,sweep,false,paint);
                if(Motion.enabled())postInvalidateOnAnimation();
            }
        }
    }
}
