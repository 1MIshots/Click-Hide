package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class ImportActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(Ui.scaledContext(base));}

    private EditText input;private TextView primary,message;private Appearance colors;private String addedId="";private boolean duplicate,loading,automatic;private String shownText="";private CompletableFuture<Added> pendingSave;private int request;private final ExecutorService files=ResourceExecutors.fixed(1,"import-io");
    public void onCreate(Bundle saved){super.onCreate(saved);ClientIdentity.initialize(getApplicationContext());colors=new Appearance(this,AppSettings.load(this));setTheme(colors.light?R.style.AppTheme_Light:R.style.AppTheme);getWindow().setStatusBarColor(colors.bg);getWindow().setNavigationBarColor(colors.bg);getWindow().getDecorView().setSystemUiVisibility(colors.light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(colors.bg);root.setPadding(dp(20),dp(12),dp(20),dp(20));root.setOnApplyWindowInsetsListener((v,insets)->{root.setPadding(dp(20),dp(8)+insets.getSystemWindowInsetTop(),dp(20),dp(12)+insets.getSystemWindowInsetBottom());return insets;});setContentView(root);LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(Ui.tool(this,"back","Назад",colors,this::back),new LinearLayout.LayoutParams(dp(44),dp(44)));TextView title=Ui.text(this,"Добавить подключение",21,colors.text);title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(10),0,0,0);bar.addView(title);root.addView(bar);ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(0,dp(24),0,dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));TextView intro=Ui.text(this,"Вставьте ссылку подписки — все серверы появятся на главной",14,colors.muted);body.addView(intro);gap(body,20);LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(14),dp(12),dp(8),dp(12));box.setBackground(Ui.shape(this,colors.card,16,colors.border));LinearLayout label=new LinearLayout(this);label.setGravity(Gravity.CENTER_VERTICAL);label.addView(Ui.text(this,"Ссылка подписки или сервера",12,colors.muted),new LinearLayout.LayoutParams(0,-2,1));label.addView(Ui.tool(this,"paste","Вставить ссылку",colors,this::paste),new LinearLayout.LayoutParams(dp(40),dp(40)));box.addView(label);input=new EditText(this);input.setId(0x07000001);input.setTextSize(15);input.setTextColor(colors.text);input.setHintTextColor(colors.muted);input.setHint("https://…");input.setMinLines(2);input.setMaxLines(5);input.setGravity(Gravity.TOP);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(BackupLink.MAX_TEXT)});box.addView(input,new LinearLayout.LayoutParams(-1,-2));body.addView(box);message=Ui.text(this,"",13,colors.muted);message.setPadding(dp(4),dp(12),dp(4),dp(12));body.addView(message);row(body,"scan","Сканировать QR-код",()->startActivityForResult(new Intent(this,QrScannerActivity.class),501));row(body,"file","Импорт из файла",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),502));row(body,"add","Настроить сервер вручную",()->{startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("manual",true));finish();});primary=Ui.action(this,"Добавить подписку",colors,this::submit);root.addView(primary,new LinearLayout.LayoutParams(-1,dp(52)));input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(!loading&&!s.toString().equals(shownText)){shownText=s.toString();request++;addedId="";duplicate=false;message.setText("");input.setError(null);refreshButton();}}public void afterTextChanged(Editable e){}});
        automatic=saved==null?automaticIntent(getIntent()):saved.getBoolean("automatic",false);input.setText(saved==null?intentValue(getIntent()):saved.getString("input",""));if(getLastNonConfigurationInstance() instanceof CompletableFuture){pendingSave=(CompletableFuture<Added>)getLastNonConfigurationInstance();watchSave(pendingSave);}else if(saved!=null){addedId=saved.getString("added","");if(addedId.isEmpty()&&saved.getBoolean("loading"))try{String key=ImportLink.key(ImportLink.parse(input.getText().toString()).value);for(Subscription sub:new ProfileStore(this).loadState().subscriptions)if(ImportLink.key(sub.url).equals(key)){addedId=sub.id;break;}}catch(Exception ignored){}if(!addedId.isEmpty())restoreAdded();}refreshButton();startAutomaticImport();if(saved==null&&getIntent().getBooleanExtra("scan",false))startActivityForResult(new Intent(this,QrScannerActivity.class),501);
    }
    private int dp(float n){return Ui.dp(this,n);}private void gap(LinearLayout p,int n){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(n)));}
    private void row(LinearLayout body,String icon,String label,Runnable action){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(2),dp(6),dp(2),dp(6));Runnable guarded=()->{if(!loading)action.run();};row.addView(Ui.tool(this,icon,label,colors,guarded),new LinearLayout.LayoutParams(dp(44),dp(44)));TextView text=Ui.text(this,label,15,colors.text);text.setPadding(dp(12),0,0,0);row.addView(text);row.setOnClickListener(v->guarded.run());row.setContentDescription(label);body.addView(row,new LinearLayout.LayoutParams(-1,dp(58)));}
    private static String displayValue(String value){try{return ImportLink.parse(value).value;}catch(Exception ignored){return value==null?"":value;}}
    private static String intentValue(Intent intent){if(intent==null)return "";if(intent.getData()!=null)return displayValue(intent.getDataString());if(Intent.ACTION_SEND.equals(intent.getAction())){CharSequence value=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);return displayValue(value==null?"":value.toString());}return displayValue(intent.getStringExtra("input"));}
    private static boolean automaticIntent(Intent intent){try{return intent!=null&&Intent.ACTION_VIEW.equals(intent.getAction())&&intent.getData()!=null&&"clickhide".equalsIgnoreCase(intent.getData().getScheme())&&ImportLink.parse(intent.getDataString()).subscription;}catch(Exception invalid){return false;}}
    protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);request++;pendingSave=null;loading=false;addedId="";duplicate=false;input.setEnabled(true);input.setText(intentValue(intent));automatic=automaticIntent(intent);refreshButton();startAutomaticImport();}
    private void startAutomaticImport() {
        if (!automatic || loading || isFinishing() || !addedId.isEmpty()) return;
        message.setText("Добавляем подписку…");
        submit();
    }
    private void refreshButton() {
        if (automatic) {
            primary.setVisibility(View.GONE);
            return;
        }
        primary.setVisibility(View.VISIBLE);
        String addLabel = "Добавить подписку";
        try {
            if (!ImportLink.parse(input.getText().toString()).subscription) addLabel = "Добавить сервер";
        } catch (Exception ignored) {}
        if (BackupLink.isBackup(input.getText().toString())) addLabel = "Восстановить копию";
        primary.setText(loading ? "Загружаем серверы…" : duplicate ? "Открыть главную"
                : !addedId.isEmpty() ? "Повторить загрузку" : addLabel);
        primary.setEnabled(!loading && (duplicate || !input.getText().toString().trim().isEmpty()));
        primary.setAlpha(primary.isEnabled() ? 1 : .45f);
    }
    private void paste(){if(loading)return;ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(clipboard.hasPrimaryClip()&&clipboard.getPrimaryClip().getItemCount()>0){CharSequence value=clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);if(value!=null)input.setText(displayValue(value.toString()));}}
    private static final class Added {String id="",error="";int count;boolean duplicate;}
    public Object onRetainNonConfigurationInstance(){return pendingSave;}
    private void submit(){if(loading||!StoreConsent.require(this,this::submit))return;if(duplicate){home();return;}if(!addedId.isEmpty()){resumeDownload();return;}String raw=input.getText().toString();if(BackupLink.isBackup(raw)){startActivity(new Intent(this,SettingsActivity.class).putExtra("page","backup").putExtra("backupLink",raw));return;}final boolean auto=automatic;Context app=getApplicationContext();pendingSave=CompletableFuture.supplyAsync(()->{Added result=new Added();try{ImportLink link=ImportLink.parse(raw);ProfileStore store=new ProfileStore(app);if(link.subscription){Subscription sub=new Subscription();sub.url=link.value;sub=store.addSubscription(sub);result.id=sub.id;SubscriptionRefresh.start(app,sub);}else{result.count=store.addCustom(Profile.parse(link.value));result.duplicate=result.count==0;}}catch(ProfileStore.Duplicate exists){result.duplicate=true;result.error="Эта подписка уже есть в приложении";if(auto){result.id=exists.existingId;try{Subscription sub=new ProfileStore(app).subscription(result.id);if(sub!=null&&(sub.lastUpdated==0||!sub.lastError.isEmpty()))SubscriptionRefresh.start(app,sub);}catch(Exception failed){result.error="Не удалось обновить сохранённую подписку";}}}catch(Exception failure){result.error=failure.getMessage()==null?"Не удалось добавить ссылку":failure.getMessage();}return result;},files);watchSave(pendingSave);}
    private void watchSave(CompletableFuture<Added> task){loading=true;input.setEnabled(false);refreshButton();int token=++request;task.thenAccept(result->runOnUiThread(()->{if(isDestroyed()||token!=request)return;pendingSave=null;loading=false;input.setEnabled(true);if(!result.id.isEmpty()){addedId=result.id;if(automatic)home();else restoreAdded();}else if(result.duplicate){duplicate=true;message.setText(result.error.isEmpty()?"Этот сервер уже добавлен":result.error);refreshButton();}else if(!result.error.isEmpty()){automatic=false;input.setError(result.error);message.setText(result.error);refreshButton();}else home();}));}
    private void restoreAdded(){try{Subscription sub=new ProfileStore(this).subscription(addedId);if(automatic&&sub!=null&&StoreConsent.allowed(this)){if(sub.lastUpdated==0&&!SubscriptionRefresh.running(sub.id))SubscriptionRefresh.start(this,sub);home();return;}if(sub!=null&&!SubscriptionRefresh.running(sub.id)&&!sub.lastError.isEmpty()){loading=false;input.setEnabled(true);message.setText(sub.lastError+"\nСсылка сохранена — можно повторить загрузку.");refreshButton();return;}}catch(Exception ignored){}resumeDownload();}
    private void resumeDownload(){if(!StoreConsent.require(this,this::resumeDownload))return;try{Subscription sub=new ProfileStore(this).subscription(addedId);if(sub==null){addedId="";loading=false;refreshButton();return;}if(sub.lastUpdated>0&&!SubscriptionRefresh.running(sub.id)){home();return;}loading=true;input.setEnabled(false);message.setText("Ссылка сохранена. Получаем список серверов…");refreshButton();int token=++request;SubscriptionRefresh.start(this,sub).thenAccept(result->runOnUiThread(()->{if(isDestroyed()||token!=request)return;loading=false;input.setEnabled(true);if(result.success)home();else{message.setText(result.error+"\nСсылка сохранена — можно повторить загрузку.");refreshButton();}}));}catch(Exception failure){loading=false;message.setText("Не удалось открыть подписку");refreshButton();}}
    private void home(){startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("showHome",true).putExtra("homeSubscriptionId",automatic?addedId:""));finish();}
    private Runnable unregisterBack;

    @Override protected void onResume() {
        super.onResume();
        // Only task-root imports have a custom destination. Other screens use the system stack.
        if (Build.VERSION.SDK_INT >= 33 && isTaskRoot()) {
            unregisterBack = BackApi33.register(this, this::back);
        }
    }

    @Override protected void onPause() {
        if (unregisterBack != null) {
            unregisterBack.run();
            unregisterBack = null;
        }
        super.onPause();
    }

    private void back() {
        if (isTaskRoot()) home();
        else finish();
    }

    @Override @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (Build.VERSION.SDK_INT < 33 && isTaskRoot()) back();
        else super.onBackPressed();
    }

    private static final class BackApi33 {
        static Runnable register(Activity activity, Runnable action) {
            android.window.OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
            android.window.OnBackInvokedCallback callback = action::run;
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }
    }
    protected void onSaveInstanceState(Bundle out){out.putString("input",input.getText().toString());out.putString("added",addedId);out.putBoolean("loading",loading);out.putBoolean("automatic",automatic);super.onSaveInstanceState(out);}protected void onDestroy(){files.shutdown();super.onDestroy();}
    protected void onActivityResult(int requestCode,int result,Intent data){super.onActivityResult(requestCode,result,data);if(loading||result!=RESULT_OK||data==null)return;if(requestCode==501){input.setText(displayValue(data.getStringExtra("value")));return;}if(requestCode==502){Uri uri=data.getData();if(uri==null||!"content".equals(uri.getScheme()))return;int token=++request;message.setText("Читаем файл…");files.execute(()->{try{String mime=getContentResolver().getType(uri);if(mime!=null&&mime.startsWith("image/")){String value=QrDecoder.image(this,uri);runOnUiThread(()->{if(!isDestroyed()&&token==request)input.setText(displayValue(value));});return;}String value;try(InputStream in=getContentResolver().openInputStream(uri)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>2*1024*1024)throw new IOException("Файл больше 2 МБ");bytes.write(b,0,n);}value=bytes.toString("UTF-8").trim();}try{ImportLink link=ImportLink.parse(value);runOnUiThread(()->{if(!isDestroyed()&&token==request)input.setText(link.value);});}catch(Exception notLink){List<Profile> profiles=Profile.parse(value);runOnUiThread(()->{if(isDestroyed()||token!=request)return;new AppDialog(this).setTitle("Импортировать серверы?").setMessage("Найдено серверов: "+profiles.size()).setNegativeButton("Отмена",null).setPositiveButton("Добавить",(d,w)->{if(isDestroyed()||token!=request)return;try{int added=new ProfileStore(this).addCustom(profiles);if(added==0){message.setText("Эти серверы уже добавлены");duplicate=true;refreshButton();}else home();}catch(Exception failure){message.setText(failure.getMessage());}}).show();});}}catch(Exception failed){runOnUiThread(()->{if(!isDestroyed()&&token==request)message.setText(CoreLog.safe(null,failed.getMessage()==null?"Не удалось прочитать файл":failed.getMessage()));});}});}}
}
