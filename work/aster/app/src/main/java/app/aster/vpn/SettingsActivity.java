package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** Dedicated detail pages keep drafts separate from VPN status redraws. */
public final class SettingsActivity extends Activity implements SettingsScreen.Host {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(Ui.scaledContext(base));}

    interface Commit{void run()throws Exception;}
    private Commit commit;private BackupFlow backup;private String page;private LinearLayout body;private TextView status;private final ExecutorService worker=Executors.newSingleThreadExecutor();private AppUpdates.Release release;private boolean waitingInstall,childOpened,installBusy;private TextView installAction;
    @Override public void onCreate(Bundle state){super.onCreate(state);if(Motion.reduced||!Motion.enabled())overridePendingTransition(0,0);waitingInstall=state!=null&&state.getBoolean("waitingInstall");page=getIntent().getStringExtra("page");if(page==null)page="tunnel";AppSettings preferences=AppSettings.load(this);Appearance palette=new Appearance(this,preferences);boolean light=palette.light;setTheme(light?R.style.AppTheme_Light:R.style.AppTheme);int bg=palette.bg,ink=palette.text;getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(bg);root.setPadding(dp(18),dp(8),dp(18),0);root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(dp(18),dp(8)+insets.getSystemWindowInsetTop(),dp(18),insets.getSystemWindowInsetBottom());return insets;});setContentView(root);LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);ImageView back=new ImageView(this);back.setImageDrawable(new Ui.Glyph("back",ink));back.setScaleType(ImageView.ScaleType.FIT_CENTER);back.setPadding(dp(2),dp(15),dp(10),dp(15));back.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((palette.accent&0x00ffffff)|0x22000000),null,null));back.setContentDescription("Назад в настройки");back.setOnClickListener(v->finish());bar.addView(back,new LinearLayout.LayoutParams(dp(36),dp(54)));TextView title=text(title(page),20,ink);title.setTypeface(null,Typeface.BOLD);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(bar);ScrollView scroll=new ScrollView(this);scroll.setId(0x04000001);scroll.setFocusableInTouchMode(true);scroll.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);body=new LinearLayout(this);body.setOrientation(1);body.setPadding(0,dp(12),0,dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));backup=new BackupFlow(this,()->{Toast.makeText(this,"Копия восстановлена",Toast.LENGTH_SHORT).show();finish();});new SettingsScreen(this,body,this).renderDetail(page);Ui.polish(root,palette,true);
        TextView done=Ui.action(this,commit==null?"Закрыть":"Сохранить",palette,this::saveAndClose);
        LinearLayout.LayoutParams footer=new LinearLayout.LayoutParams(-1,-2);
        footer.setMargins(0,dp(8),0,dp(10));
        root.addView(done,footer);
        String backupLink=getIntent().getStringExtra("backupLink");getIntent().removeExtra("backupLink");if(backupLink!=null)backup.restoreLink(backupLink);
    }
    @Override public void finish(){super.finish();if(Motion.reduced)overridePendingTransition(0,0);}
    static String title(String page){switch(page){case "appearance":return "Оформление";case "connection":return "Соединение";case "dns":return "DNS";case "power":return "Питание и фон";case "tunnel":return "Туннель";case "providers":return "Настройки провайдеров";case "app-proxy":return "Прокси по приложениям";case "ping":return "Настройки пинга";case "advanced":return "Расширенные настройки";case "local-proxy":return "Локальный прокси";case "fragment":return "Фрагментирование";case "noise":return "Шумы UDP Xray";case "mux":return "Мультиплексирование";case "about":return "О Click";case "backup":return "Резервное копирование";case "schemes":return "Схемы URL-адресов";case "bugs":return "Сообщить о баге";case "logs":case "log-view":return "Логи туннеля";case "updates":return "Обновления приложения";default:return "Настройки";}}
    private void saveAndClose(){
        try{
            saveSettings();
            finish();
        }catch(Exception failure){problem(failure.getMessage());}
    }

    private void saveSettings()throws Exception{
        if(commit==null)return;
        commit.run();
        Toast.makeText(this,"Настройки сохранены",Toast.LENGTH_SHORT).show();
    }

    BackupFlow backupFlow(){return backup;}
    void attach(LinearLayout form,Commit action){commit=action;body.addView(form);}
    void open(String key){try{saveSettings();childOpened=true;startActivity(new Intent(this,SettingsActivity.class).putExtra("page",key));}catch(Exception failure){problem(failure.getMessage());}}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color){TextView text=new TextView(this);text.setText(s);text.setTextSize(size);text.setTextColor(color);return text;}
    void paragraph(LinearLayout form,String value){TextView text=new TextView(this);text.setText(value);text.setTextSize(13);text.setPadding(dp(4),dp(8),dp(4),dp(14));text.setTextIsSelectable(true);form.addView(text);}
    void action(LinearLayout form,String label,Runnable action){TextView text=new TextView(this);text.setText(label);text.setTextSize(15);text.setTextColor(new Appearance(this,AppSettings.load(this)).accent);text.setGravity(Gravity.CENTER);text.setPadding(dp(12),dp(14),dp(12),dp(14));GradientDrawable background=new GradientDrawable();Appearance palette=new Appearance(this,AppSettings.load(this));background.setColor(palette.announcement);background.setCornerRadius(dp(14*palette.radiusScale));background.setStroke(dp(1),palette.border);text.setBackground(background);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(6));form.addView(text,p);text.setOnClickListener(v->action.run());}
    void problem(String text){if(!isFinishing()&&!isDestroyed())new AppDialog(this).setTitle("ClickHide").setMessage(text==null?"Операция не выполнена":text).setPositiveButton("Закрыть",null).show();}
    public void changed(){TunnelService.configureLogging(AppSettings.load(this));}
    public void backup(){backup.show(false);}public void restore(){if(TunnelService.running||TunnelService.busy){problem("Сначала отключите подключение");return;}backup.show(true);}public void logs(){open("log-view");}
    public void about(){open("about");}

    void aboutPage(LinearLayout form){paragraph(form,"Click "+AppInfo.VERSION+"\n"+AppInfo.ANDROID_REQUIREMENTS+"\n\n"+AppInfo.CORE_VERSIONS+"\n\nUser-Agent: "+SubscriptionClient.USER_AGENT+"\nHWID установки: "+ClientIdentity.get().hwid+"\nAndroid "+ClientIdentity.get().osVersion+" · "+ClientIdentity.get().model+"\n\nGPL-3.0-or-later. Серверы и подписки в приложение не включены.");action(form,"Лицензии",()->{try{String[] names=getAssets().list("licenses");new AppDialog(this).setTitle("Лицензии").setItems(names,(d,index)->{try(InputStream in=getAssets().open("licenses/"+names[index])){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)bytes.write(b,0,n);problem(bytes.toString("UTF-8"));}catch(Exception failed){problem("Не удалось открыть лицензию");}}).show();}catch(Exception failed){problem("Не удалось открыть список");}});}
    void logPage(LinearLayout form){paragraph(form,TunnelService.logs().isEmpty()?"Событий туннеля пока нет.":TunnelService.logs());action(form,"Скопировать журнал",()->((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ClickHide logs",TunnelService.logs())));action(form,"Очистить журнал",()->{TunnelService.clearLogs();recreate();});}
    void updatePage(LinearLayout form,Commit save){
        status=new TextView(this);status.setTextSize(13);status.setPadding(dp(4),dp(12),dp(4),dp(12));form.addView(status);release=AppUpdates.cached(this);showRelease();
        paragraph(form,"При открытии ClickHide проверяет новые версии и показывает баннер на главной. В фоне приходит уведомление, если они разрешены. APK скачивается после нажатия; установку нужно подтвердить на экране Android.");
        action(form,"Проверить обновление",()->{if(installBusy)return;try{save.run();status.setText("Проверяем новую версию…");worker.execute(()->{try{AppUpdates.Release found=AppUpdates.check(this,true);ui(()->{release=found;showRelease();});}catch(Exception e){ui(()->status.setText(e.getMessage()));}});}catch(Exception invalid){problem(invalid.getMessage());}});
        action(form,"Установить обновление",this::beginUpdate);installAction=(TextView)form.getChildAt(form.getChildCount()-1);
        int requested=getIntent().getIntExtra("downloadVersion",0);getIntent().removeExtra("downloadVersion");if(requested>0&&release!=null&&requested==release.versionCode)status.post(this::beginUpdate);
    }
    private void beginUpdate(){
        if(installBusy)return;if(!AppUpdates.available(this,release)){problem(release==null?"Сначала проверьте наличие обновления":"Установлена актуальная версия или обновление не подходит этому Android");return;}
        AppUpdates.Release selected=release;installBusy=true;if(installAction!=null){installAction.setEnabled(false);installAction.setAlpha(.5f);}status.setText(AppUpdates.hasReady(this,selected)?"Проверяем загруженный APK…":"Загружаем APK…");
        worker.execute(()->{try{final long[] last={0};AppUpdates.download(getApplicationContext(),selected,AppUpdates.NETWORK,bytes->{long now=System.currentTimeMillis();if(now-last[0]>500){last[0]=now;ui(()->status.setText(selected.size>0?"Загружено "+Math.min(100,bytes*100/selected.size)+"%":String.format(java.util.Locale.getDefault(),"Загружено %.1f МБ",bytes/1048576.0)));}});ui(()->{release=selected;showRelease();install();});}catch(Exception e){ui(()->{showRelease();problem(e.getMessage());});}finally{ui(()->{installBusy=false;if(installAction!=null){installAction.setEnabled(true);installAction.setAlpha(1f);}});}});
    }
    private void ui(Runnable action){runOnUiThread(()->{if(!SettingsReset.inProgress&&!isDestroyed()&&!isFinishing())action.run();});}
    private void showRelease(){try{status.setText(release==null?"Установлен Click "+getPackageManager().getPackageInfo(getPackageName(),0).versionName:(AppUpdates.available(this,release)?"Доступна версия ":"Версия канала: ")+release.versionName+(AppUpdates.hasReady(this,release)?" · APK скачан":"")+"\n\n"+release.notes);}catch(Exception ignored){}}
    private void install(){try{if(release==null)throw new Exception("Нет данных обновления");if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){waitingInstall=true;status.setText("APK скачан. Разрешите установку из ClickHide, затем вернитесь в приложение.");startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,android.net.Uri.parse("package:"+getPackageName())));return;}waitingInstall=false;startActivity(AppUpdates.installer(this,release));}catch(Exception failure){problem(failure.getMessage());}}
    @Override protected void onSaveInstanceState(Bundle state){state.putBoolean("waitingInstall",waitingInstall);super.onSaveInstanceState(state);}
    @Override protected void onResume(){super.onResume();IdleShutdown.resume(this);if(childOpened){childOpened=false;recreate();return;}if(waitingInstall&&getPackageManager().canRequestPackageInstalls()){waitingInstall=false;beginUpdate();}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==102||request==103||request==104)backup.result(request,result,data);}
    @Override protected void onDestroy(){if(backup!=null)backup.close();worker.shutdownNow();super.onDestroy();}
}
