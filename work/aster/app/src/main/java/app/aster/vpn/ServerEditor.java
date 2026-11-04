package app.aster.vpn;

import android.app.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Conditional protocol forms keep ordinary fields separate from transport-specific settings. */
public final class ServerEditor {
    public interface OnSave{void save(Profile profile)throws Exception;}
    private final Activity activity;private final OnSave save;private final Appearance colors;private final LinearLayout form;
    private final Map<String,LinearLayout> rows=new HashMap<>();private final Map<String,EditText> inputs=new HashMap<>();
    private final Map<String,TextView> labels=new HashMap<>();
    private final Map<String,Spinner> choices=new HashMap<>();
    private static final String[] CODES={"vless","trojan","naive","anytls","mieru","hysteria2","tuic"};
    private boolean changing=false;
    public ServerEditor(Activity activity,OnSave save){this.activity=activity;this.save=save;colors=new Appearance(activity,AppSettings.load(activity));form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);int p=dp(20);form.setPadding(p,dp(8),p,dp(10));}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout row(String key,String label){LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);TextView text=new TextView(activity);text.setText(label);text.setTextSize(12);text.setTextColor(colors.muted);text.setPadding(0,dp(9),0,0);box.addView(text);form.addView(box);rows.put(key,box);labels.put(key,text);return box;}
    private EditText field(String key,String label,String hint,boolean password){EditText e=new EditText(activity);e.setTextSize(14);e.setHint(hint);e.setSingleLine(true);e.setInputType(InputType.TYPE_CLASS_TEXT|(password?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));row(key,label).addView(e,new LinearLayout.LayoutParams(-1,dp(48)));inputs.put(key,e);return e;}
    private Spinner spinner(String key,String label,String...values){Spinner s=new ChoiceSpinner(activity,label);row(key,label).addView(s,new LinearLayout.LayoutParams(-1,dp(46)));choices.put(key,s);options(key,values);return s;}
    private void options(String key,String...values){choices.get(key).setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,values));}
    private void visible(String key,boolean visible){rows.get(key).setVisibility(visible?View.VISIBLE:View.GONE);}
    private String value(String key){return inputs.get(key).getText().toString();}
    private String selected(String key){Object o=choices.get(key).getSelectedItem();return o==null?"":o.toString();}
    private void watch(String key,Runnable changed){choices.get(key).setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(!changing)changed.run();}});}
    public void show(){
        spinner("protocol","Протокол","VLESS","Trojan","NaiveProxy","AnyTLS","Mieru","Hysteria 2","TUIC v5");
        field("name","Название","Например, Германия",false);field("server","Сервер","Имя сервера или IP",false);field("port","Порт","443",false);
        field("username","Имя пользователя","Пользователь сервера",false);field("password","UUID / пароль","UUID для VLESS, пароль для остальных",true);
        spinner("transport","Транспорт","gRPC","XHTTP","TCP","WebSocket");spinner("security","Защита соединения","Reality","TLS");
        field("sni","SNI","Имя из настроек провайдера",false);spinner("fingerprint","TLS fingerprint","chrome","ios","firefox","safari","randomized");
        field("publicKey","Reality public key (pbk)","Публичный ключ сервера",false);field("shortId","Reality short ID","Можно оставить пустым",false);spinner("flow","Flow","Без Vision","xtls-rprx-vision");
        field("serviceName","gRPC serviceName","Например, www_grpc",false);spinner("mode","Режим","gun","multi");
        field("path","Путь","/",false);field("httpHost","HTTP Host","Если указан у провайдера",false);
        EditText extra=field("extra","XHTTP extra — JSON","Необязательно",false);extra.setSingleLine(false);extra.setMinLines(2);extra.setMaxLines(4);extra.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        spinner("obfs","Обфускация","Выключена","salamander");field("obfsPassword","Пароль Salamander","Пароль обфускации",true);
        TextView message=new TextView(activity);message.setTextColor(colors.light?0xff9c3c27:0xffffb191);message.setTextSize(12);form.addView(message);
        watch("protocol",this::protocolChanged);watch("transport",this::transportChanged);watch("security",this::visibility);watch("obfs",this::visibility);protocolChanged();
        ScrollView scroll=new ScrollView(activity);scroll.addView(form);
        AlertDialog dialog=new AppDialog(activity).setTitle("Свой сервер").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Добавить",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{try{save.save(spec().build());dialog.dismiss();}catch(Exception e){message.setText(e.getMessage()==null?"Проверьте параметры сервера":e.getMessage());}}));dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
    private void protocolChanged(){
        changing=true;String p=CODES[choices.get("protocol").getSelectedItemPosition()];
        labels.get("password").setText(p.equals("vless")?"UUID":"Пароль");inputs.get("password").setHint(p.equals("vless")?"UUID сервера":"Пароль сервера");
        if(p.equals("vless")||p.equals("trojan")){options("transport","gRPC","XHTTP","TCP","WebSocket");choices.get("security").setSelection(p.equals("vless")?0:1);}
        else if(p.equals("naive"))options("transport","HTTPS","QUIC");else if(p.equals("mieru"))options("transport","TCP","UDP");else options("transport","TCP");
        changing=false;transportChanged();
    }
    private void transportChanged(){changing=true;String t=selected("transport");if(t.equals("XHTTP"))options("mode","auto","packet-up","stream-up","stream-one");else options("mode","gun","multi");changing=false;visibility();}
    private void visibility(){String p=CODES[choices.get("protocol").getSelectedItemPosition()],t=selected("transport");boolean x=p.equals("vless")||p.equals("trojan"),reality=x&&selected("security").equals("Reality");
        visible("username",p.equals("naive")||p.equals("mieru")||p.equals("tuic"));labels.get("username").setText(p.equals("tuic")?"UUID":"Имя пользователя");inputs.get("username").setHint(p.equals("tuic")?"UUID сервера":"Пользователь сервера");visible("transport",x||p.equals("naive")||p.equals("mieru"));visible("security",x);visible("sni",!p.equals("mieru"));visible("fingerprint",x);visible("publicKey",reality);visible("shortId",reality);
        visible("flow",p.equals("vless")&&t.equals("TCP"));visible("serviceName",x&&t.equals("gRPC"));visible("mode",x&&(t.equals("gRPC")||t.equals("XHTTP")));visible("path",x&&(t.equals("XHTTP")||t.equals("WebSocket")));visible("httpHost",x&&(t.equals("XHTTP")||t.equals("WebSocket")));visible("extra",x&&t.equals("XHTTP"));visible("obfs",p.equals("hysteria2"));visible("obfsPassword",p.equals("hysteria2")&&selected("obfs").equals("salamander"));
        inputs.get("port").setHint(p.equals("mieru")||p.equals("hysteria2")?"443 или 5000-5010,6000":"443");
    }
    private ManualProfile spec(){ManualProfile s=new ManualProfile();s.protocol=CODES[choices.get("protocol").getSelectedItemPosition()];s.name=value("name");s.server=value("server");s.port=value("port");s.username=value("username");s.password=value("password");s.sni=value("sni");String t=selected("transport");s.transport=t.equals("gRPC")?"grpc":t.equals("XHTTP")?"xhttp":t.equals("WebSocket")?"ws":t.equals("QUIC")?"quic":t.equals("UDP")?"UDP":"tcp";s.security=selected("security").equals("Reality")?"reality":"tls";s.fingerprint=selected("fingerprint");s.publicKey=value("publicKey");s.shortId=value("shortId");s.flow=selected("flow").equals("Без Vision")?"":selected("flow");s.serviceName=value("serviceName");s.mode=selected("mode");s.path=value("path");s.httpHost=value("httpHost");s.extra=value("extra");s.obfs=selected("obfs").equals("salamander")?"salamander":"";s.obfsPassword=value("obfsPassword");return s;}
}
