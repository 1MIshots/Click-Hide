package app.aster.vpn;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Settings shown here change stored preferences and the native VPN configuration. */
final class SettingsScreen {
    interface Host{void changed();void backup();void restore();void logs();void about();}
    private final Activity activity;private final LinearLayout parent;private final Host host;private final AppSettings preferences;
    private final int text,muted,card,border,accent;private final Appearance palette;
    SettingsScreen(Activity activity,LinearLayout parent,Host host){this.activity=activity;this.parent=parent;this.host=host;preferences=AppSettings.load(activity);palette=new Appearance(activity,preferences);text=palette.text;muted=palette.muted;card=palette.card;border=palette.border;accent=palette.accent;}

    private int dp(float n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private TextView label(String value,int size,int color){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setTextColor(color);return v;}
    private GradientDrawable background(int color,int radius,boolean outline){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius*palette.radiusScale));if(outline)d.setStroke(dp(1),border);return d;}
    private void gap(int h){parent.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(h)));}
    private LinearLayout section(String name){gap(14);TextView heading=label(name,10,muted);heading.setLetterSpacing(.12f);heading.setPadding(dp(15),0,0,dp(8));heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));parent.addView(heading);LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(12),0,dp(12),0);box.setBackground(background(card,20,true));parent.addView(box);return box;}
    private void line(LinearLayout box){if(box.getChildCount()>0){View divider=new View(activity);divider.setBackgroundColor(border);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));p.setMargins(dp(49),0,0,0);box.addView(divider,p);}}
    private LinearLayout row(LinearLayout box,String icon,int color,String title,String summary,Runnable action){line(box);LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(3),dp(11),dp(3),dp(11));row.setMinimumHeight(dp(64));row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((accent&0x00ffffff)|0x20000000),background(Color.TRANSPARENT,12,false),background(Color.WHITE,12,false)));ImageView badge=new ImageView(activity);badge.setImageDrawable(new Ui.Glyph(icon,color));badge.setScaleType(ImageView.ScaleType.FIT_CENTER);badge.setPadding(dp(7),dp(7),dp(7),dp(7));GradientDrawable chip=background((color&0x00ffffff)|0x24000000,10,false);badge.setBackground(chip);badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(badge,new LinearLayout.LayoutParams(dp(34),dp(34)));TextView name=label(title,15,text);name.setPadding(dp(12),0,dp(8),0);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));if(summary!=null){TextView value=label(summary,11,muted);value.setGravity(Gravity.RIGHT);value.setMaxLines(1);value.setEllipsize(android.text.TextUtils.TruncateAt.END);value.setMaxWidth(dp(82));row.addView(value,new LinearLayout.LayoutParams(-2,-2));ImageView arrow=new ImageView(activity);arrow.setImageDrawable(new Ui.Glyph("chevron-right",(muted&0x00ffffff)|0xb0000000));arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);LinearLayout.LayoutParams chevron=new LinearLayout.LayoutParams(dp(16),dp(16));chevron.setMargins(dp(4),0,0,0);row.addView(arrow,chevron);}if(action!=null){row.setOnClickListener(v->{Ui.feedback(v);action.run();});row.setContentDescription(title);Motion.pressable(row,.985f);}box.addView(row);return row;}
    private interface BoolSetter{void set(boolean value);}
    private void open(String key){if(activity instanceof SettingsActivity)((SettingsActivity)activity).open(key);else activity.startActivity(new Intent(activity,SettingsActivity.class).putExtra("page",key));}
    void renderDetail(String key){switch(key){case "appearance":appearanceDialog();return;case "connection":connectionDialog();return;case "dns":dnsDialog();return;case "power":powerDialog();return;case "tunnel":tunnelDialog();return;case "providers":providersDialog();return;case "app-proxy":appProxyPage();return;case "ping":pingDialog();return;case "advanced":advancedDialog();return;case "logs":logsDialog();return;case "local-proxy":proxyPage();return;case "fragment":fragmentPage();return;case "mux":muxPage();return;case "noise":noisePage();return;case "updates":if(!Distribution.PLAY)updatesPage();return;}
        LinearLayout form=form();SettingsActivity detail=(SettingsActivity)activity;
        if(key.equals("about"))detail.aboutPage(form);else if(key.equals("log-view"))detail.logPage(form);
        else if(key.equals("backup")){new BackupPage((SettingsActivity)activity,form).render();}
        else if(key.equals("bugs")) bugReportPage(detail, form);
        else if(key.equals("schemes")){String example="clickhide://import?url=https%3A%2F%2Fexample.com%2Fsub%2Fid";detail.paragraph(form,"Импорт подписки:\nclickhide://import?url=<URL-кодированный адрес>\n\nИмпорт сервера:\nclickhide://import?config=<URL-кодированная ссылка>\n\n"+example);detail.action(form,"Скопировать пример",()->((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ClickHide URL",example)));}
        else detail.paragraph(form,"Этот раздел больше не используется.");detail.attach(form,null);
    }
    private void bugReportPage(SettingsActivity detail, LinearLayout form) {
        detail.paragraph(form, "Опишите проблему. ClickHide откроет черновик письма, который вы сможете проверить и отправить.");
        EditText description = new EditText(activity);
        description.setId(controlId("Описание бага"));
        description.setHint("Что не работает?");
        description.setMinLines(5);
        description.setGravity(Gravity.TOP);
        description.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        description.setTextColor(text);
        description.setBackground(background(card, 14, true));
        description.setPadding(dp(12), dp(10), dp(12), dp(10));
        form.addView(description, new LinearLayout.LayoutParams(-1, -2));

        CheckBox diagnostics = new CheckBox(activity);
        diagnostics.setText("Добавить диагностику отключения");
        diagnostics.setTextColor(text);
        form.addView(diagnostics);
        detail.paragraph(form, "В черновик войдут системная причина завершения ClickHide и краткий список событий VPN.");
        detail.action(form, "Написать письмо", () -> {
            try {
                activity.startActivity(BugReport.compose(activity, description.getText().toString(), diagnostics.isChecked()));
            } catch (ActivityNotFoundException unavailable) {
                new AppDialog(activity).setTitle("Почтовое приложение не найдено")
                        .setMessage("Напишите на " + AppInfo.BUG_EMAIL)
                        .setPositiveButton("Копировать адрес", (d,w) -> ((ClipboardManager) activity
                                .getSystemService(Context.CLIPBOARD_SERVICE))
                                .setPrimaryClip(ClipData.newPlainText("ClickHide support", AppInfo.BUG_EMAIL)))
                        .setNegativeButton("Закрыть", null).show();
            }
        });
    }

    private void toggle(LinearLayout box,String icon,int color,String title,String subtitle,boolean checked,BoolSetter setter){LinearLayout row=row(box,icon,color,title,null,null);Switch control=new Switch(activity);tint(control);control.setChecked(checked);control.setContentDescription(title);row.addView(control);row.setOnClickListener(v->control.toggle());control.setOnCheckedChangeListener((v,value)->{setter.set(value);save(preferences);});if(subtitle!=null){TextView help=label(subtitle,11,muted);help.setPadding(dp(49),0,dp(4),dp(10));box.addView(help);}}
    void render(){
        LinearLayout appearance=section("ОФОРМЛЕНИЕ");row(appearance,"palette",accent,"Оформление",preferences.theme.equals("light")?"Светлая":preferences.theme.equals("amoled")?"AMOLED":preferences.theme.equals("forest")?"Зелёная":preferences.theme.equals("system")?"Системная":"Тёмная",()->open("appearance"));
        LinearLayout connection=section("СОЕДИНЕНИЕ");row(connection,"bolt",0xffe0bd52,"Соединение",DnsPresets.name(preferences)+" · IPv6",()->open("connection"));row(connection,"shield",0xffa489ed,"Туннель",preferences.tunnelMode.equals("both")?"TUN + Proxy":preferences.tunnelMode.equals("proxy")?"Proxy only":"TUN only",()->open("tunnel"));row(connection,"moon",0xff689cf7,"Питание и фон","Блокировка · wakelock",()->open("power"));row(connection,"ping",accent,"Настройки пинга",preferences.pingMethod.equals("head")?"Proxy HEAD":preferences.pingMethod.equals("http")?"Proxy GET":"TCP",()->open("ping"));
        LinearLayout apps=section("ПРОКСИ ПО ПРИЛОЖЕНИЯМ");row(apps,"grid",0xffe0bd52,"Прокси по приложениям",preferences.tunnelMode.equals("proxy")?"Требуется TUN":preferences.appMode.equals("off")?"Выкл":preferences.appMode.equals("exclude")?"Обход":"Через туннель",()->open("app-proxy"));
        LinearLayout providers=section("ПРОВАЙДЕРЫ");row(providers,"sliders",0xffb0bac8,"Настройки провайдеров",preferences.providerSettings?"Авто":"Вручную",()->open("providers"));
        LinearLayout app=section("ПРИЛОЖЕНИЕ");row(app,"tile",accent,"Плитка в шторке","Быстрый VPN",()->VpnTileService.requestAdd(activity));row(app,"info",0xffa489ed,"О приложении","Click",()->open("about"));if(Distribution.PLAY){
            row(app,"info",accent,"VPN и данные подключения","",()->StoreConsent.show(activity,null));
            row(app,"info",accent,"Политика данных","",()->StoreConsent.showPolicy(activity));
        }else row(app,"download",0xff689cf7,"Обновления приложения","",()->open("updates"));row(app,"mail",accent,"Сообщить о баге","Email",()->open("bugs"));row(app,"link",0xff58d28d,"Схемы URL-адресов","clickhide://",()->open("schemes"));row(app,"upload",0xff689cf7,"Резервное копирование","AES-GCM",()->open("backup"));
        LinearLayout performance=section("РАСШИРЕННЫЕ ПАРАМЕТРЫ");row(performance,"code",0xffe0bd52,"Расширенные настройки","Сеть · Xray · память",()->open("advanced"));
        LinearLayout debug=section("ОТЛАДКА");row(debug,"list",0xffb0bac8,"Логи туннеля",(preferences.logLevel.equals("none")?"Выкл":preferences.logLevel.equals("errors")?"Ошибки":"События")+" · "+preferences.logHours+" ч",()->open("logs"));gap(18);
        for(int i=0;i<2;i++){final boolean all=i==1;TextView reset=label(all?"Сбросить приложение":"Сбросить настройки",16,0xffef9090);reset.setGravity(Gravity.CENTER);reset.setPadding(dp(15),dp(16),dp(15),dp(16));reset.setBackground(background(all?0x30d64c4c:0x14d64c4c,18,true));reset.setOnClickListener(v->SettingsReset.confirm(activity,all,host::changed));parent.addView(reset);gap(9);}
    }
    private void problem(Exception failed){new AppDialog(activity).setTitle("Настройки").setMessage(failed.getMessage()==null?"Не удалось сохранить настройки":failed.getMessage()).setPositiveButton("Закрыть",null).show();}
    private boolean save(AppSettings settings){try{settings.save(activity);host.changed();return true;}catch(Exception failed){problem(failed);return false;}}
    private LinearLayout form(){LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(2),dp(8),dp(2),dp(8));return form;}
    private void tint(Switch toggle){Ui.switchStyle(toggle,accent,muted,border);}
    private TextView note(TextView view){view.setPadding(dp(4),dp(4),dp(4),dp(10));return view;}
    private int controlId(String title){return 0x05000000|(title.hashCode()&0x00ffffff);}

    private EditText field(LinearLayout form,String title,String value,boolean numeric){groupLine(form);LinearLayout box=new LinearLayout(activity);box.setOrientation(1);box.setPadding(dp(10),dp(10),dp(10),dp(10));if(!grouped(form))box.setBackground(background(card,15,true));box.addView(label(title,12,muted));EditText edit=new EditText(activity);edit.setId(controlId(title));edit.setSingleLine(true);edit.setText(value);edit.setTextColor(text);edit.setTextSize(14);edit.setInputType(numeric?(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED):InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);LinearLayout.LayoutParams input=new LinearLayout.LayoutParams(-1,dp(44));input.setMargins(0,dp(6),0,0);box.addView(edit,input);LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,0,0,grouped(form)?0:dp(9));form.addView(box,bounds);return edit;}

    private Switch switchField(LinearLayout form,String title,boolean value){Switch toggle=new Switch(activity);tint(toggle);toggle.setId(controlId(title));toggle.setText(title);toggle.setTextColor(text);toggle.setTextSize(14);toggle.setChecked(value);toggle.setPadding(dp(12),dp(15),dp(12),dp(15));toggle.setBackground(background(card,15,true));LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,0,0,dp(9));form.addView(toggle,bounds);return toggle;}

    private Spinner spinner(LinearLayout form,String title,String[] labels,String[] values,String selected){groupLine(form);boolean compact=grouped(form)&&activity.getResources().getConfiguration().screenWidthDp>=360&&activity.getResources().getConfiguration().fontScale<=1.1f;LinearLayout box=new LinearLayout(activity);box.setOrientation(compact?0:1);box.setGravity(Gravity.CENTER_VERTICAL);box.setPadding(dp(10),dp(8),dp(2),dp(8));if(!grouped(form))box.setBackground(background(card,15,true));TextView name=label(title,grouped(form)?14:12,grouped(form)?text:muted);box.addView(name,new LinearLayout.LayoutParams(compact?0:-1,-2,compact?1:0));Spinner spinner=new ChoiceSpinner(activity,title);spinner.setId(controlId(title));ArrayAdapter<String> adapter=new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,labels){public View getView(int position,View convert,android.view.ViewGroup parent){TextView view=(TextView)super.getView(position,convert,parent);view.setTextColor(text);view.setTextSize(13);view.setPadding(0,0,0,0);view.setSingleLine(true);view.setEllipsize(android.text.TextUtils.TruncateAt.END);view.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);return view;}};spinner.setAdapter(adapter);for(int i=0;i<values.length;i++)if(values[i].equals(selected))spinner.setSelection(i);box.addView(spinner,new LinearLayout.LayoutParams(compact?dp(160):-1,dp(48)));LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,0,0,grouped(form)?0:dp(9));form.addView(box,bounds);return spinner;}

    private interface SaveAction{void run()throws Exception;}
    private AlertDialog dialog(String title,LinearLayout form,SaveAction action){if(activity instanceof SettingsActivity){((SettingsActivity)activity).attach(form,()->{action.run();preferences.save(activity);host.changed();});return null;}ScrollView scroll=new ScrollView(activity);scroll.addView(form);AlertDialog dialog=new AppDialog(activity).setTitle(title).setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{try{action.run();if(save(preferences))dialog.dismiss();}catch(Exception invalid){problem(invalid);}}));dialog.show();return dialog;}

    private LinearLayout group(LinearLayout form,String title){TextView heading=label(title,12,muted);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(4),dp(16),dp(4),dp(8));form.addView(heading);LinearLayout box=new LinearLayout(activity);box.setOrientation(1);box.setTag(Boolean.TRUE);box.setPadding(dp(10),dp(2),dp(10),dp(2));box.setBackground(background(card,18,true));form.addView(box,new LinearLayout.LayoutParams(-1,-2));return box;}
    private boolean grouped(LinearLayout box){return Boolean.TRUE.equals(box.getTag());}
    private void groupLine(LinearLayout box){if(grouped(box)&&box.getChildCount()>0){View line=new View(activity);line.setBackgroundColor(border);box.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}}
    private void formNote(LinearLayout form,String text){TextView note=label(text,11,muted);note.setPadding(dp(8),dp(6),dp(8),dp(10));form.addView(note);}
    private Switch switchRow(LinearLayout form,String title,String help,boolean checked){groupLine(form);LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(8),dp(10),dp(2),dp(10));LinearLayout labels=new LinearLayout(activity);labels.setOrientation(1);TextView name=label(title,14,text);labels.addView(name);if(help!=null){TextView description=label(help,11,muted);description.setPadding(0,dp(5),dp(6),0);labels.addView(description);}row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));Switch control=new Switch(activity);control.setId(controlId(title));control.setContentDescription(title);control.setMinHeight(dp(48));control.setMinWidth(dp(48));tint(control);control.setChecked(checked);row.addView(control,new LinearLayout.LayoutParams(-2,-2));row.setContentDescription(title);row.setOnClickListener(v->control.toggle());form.addView(row,new LinearLayout.LayoutParams(-1,-2));return control;}
    private void enableGroup(View root,boolean enabled){root.setAlpha(enabled?1:.45f);enableChildren(root,enabled);}
    private void enableChildren(View root,boolean enabled){root.setEnabled(enabled);if(root instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)root).getChildCount();i++)enableChildren(((android.view.ViewGroup)root).getChildAt(i),enabled);}

    private int integer(EditText edit)throws Exception{try{return Integer.parseInt(edit.getText().toString().trim());}catch(Exception invalid){throw new Exception("Введите целое число");}}
    private void nextConnection(LinearLayout form){TextView note=label("Сетевые изменения применяются при следующем подключении.",12,muted);note.setPadding(dp(4),0,dp(4),dp(12));form.addView(note);}
    private void appearanceDialog(){LinearLayout form=form();TextView note=label("Настройте тему, текст и кнопку VPN. Предпросмотр меняется сразу, сохранение — по кнопке «Сохранить».",13,muted);note.setPadding(0,0,0,dp(16));form.addView(note);AppearanceEditor editor=new AppearanceEditor(activity,preferences);form.addView(editor);dialog("Оформление",form,()->{editor.applyTo(preferences);});}


    private void connectionDialog(){
        LinearLayout form=form();nextConnection(form);
        LinearLayout names=group(form,"DNS и адреса IP");detailLink(names,"DNS: "+DnsPresets.name(preferences),"dns");
        String[] strategies={"ipv4_only","prefer_ipv4","prefer_ipv6"};Spinner strategy=spinner(names,"Разрешение имён",new String[]{"Только IPv4","Предпочитать IPv4","Предпочитать IPv6"},strategies,preferences.dnsStrategy);
        Switch ipv6=switchRow(names,"IPv6 через VPN","При выключении IPv6-трафик через VPN не передаётся.",preferences.ipv6);
        LinearLayout routing=group(form,"Маршрутизация");Switch ru=switchRow(routing,"Российские сайты напрямую","Российские сайты и дополнительные домены открываются без VPN. Остальное идёт через VPN.",preferences.ruDirect);
        Switch lan=switchRow(routing,"Локальная сеть напрямую","Принтеры, роутер и другие устройства вашей сети доступны без VPN.",preferences.bypassLan);
        EditText extra=field(routing,"Дополнительные сайты напрямую",String.join("\n",preferences.ruDirectDomains),false);extra.setSingleLine(false);extra.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);extra.getLayoutParams().height=dp(76);
        LinearLayout reset=group(form,"Рекомендуемые параметры");formNote(reset,"Сбросить сетевые параметры к рекомендуемым. Оформление, подписки и серверы сохранятся.");
        ((SettingsActivity)activity).action(reset,"Применить рекомендуемые настройки",()->{try{preferences.recommended();preferences.save(activity);activity.recreate();}catch(Exception failed){problem(failed);}});
        dialog("Соединение",form,()->{preferences.dnsStrategy=strategies[strategy.getSelectedItemPosition()];preferences.ipv6=ipv6.isChecked();preferences.bypassLan=lan.isChecked();preferences.ruDirect=ru.isChecked();preferences.ruDirectDomains.clear();for(String domain:extra.getText().toString().split("[\\s,;]+"))if(!domain.trim().isEmpty())preferences.ruDirectDomains.add(NetworkRules.domain(domain.trim()));});
    }

    private void dnsDialog(){LinearLayout form=form();nextConnection(form);form.addView(note(label("DNS-запросы приложений отправляются по HTTPS через выбранный VPN-сервер. Выберите провайдера или укажите свой DoH-сервер.",13,muted)));DnsEditor editor=new DnsEditor(activity,preferences);form.addView(editor);
        Switch secure=switchField(form,"Шифровать прямой DNS (DoH)",preferences.secureDirectDns);
        form.addView(note(label("Адрес вашего VPN-сервера и российские сайты разрешаются зашифрованно, а не обычным UDP. Если интернет перестал работать или VPN не подключается, выключите: некоторые сети блокируют DoH",12,muted)));
        EditText bootstrap=field(form,"Bootstrap DNS: IP",preferences.bootstrapDns,false);bootstrap.setEnabled(!secure.isChecked());secure.setOnCheckedChangeListener((button,checked)->bootstrap.setEnabled(!checked));
        form.addView(note(label("При включённом шифровании поле «Bootstrap DNS: IP» игнорируется: для поиска адреса VPN-сервера используется выбранный выше DoH-провайдер напрямую, до туннеля. При выключенном шифровании используется UDP. Изменение DNS не влияет на числовой IP сервера и не гарантирует меньший пинг.",12,muted)));
        LinearLayout diagnostics = group(form, "Диагностика DNS");
        row(diagnostics, "list", accent, "Показать маршрут DNS", null, () -> {
            String route = TunnelService.dnsRouteStatus();
            new AppDialog(activity).setTitle("Маршрут DNS")
                    .setMessage(route.isEmpty()
                            ? "Подключите ClickHide, чтобы увидеть применённую конфигурацию DNS."
                            : route + "\n\nЭто конфигурация ClickHide. Xray и Mieru могут разрешать адрес сервера отдельно. Фактические резолверы браузера покажет внешний тест.")
                    .setPositiveButton("Закрыть", null).show();
        });
        row(diagnostics, "external", accent, "Тест DNS в браузере", null, this::confirmDnsTest);
        dialog("DNS",form,()->{editor.applyTo(preferences);preferences.secureDirectDns=secure.isChecked();preferences.bootstrapDns=bootstrap.getText().toString().trim();});}


    private void confirmDnsTest() {
        new AppDialog(activity).setTitle("Открыть dnsleaktest.com?")
                .setMessage("Сайт увидит публичный IP и определит резолверы браузера. Для проверки через VPN включите TUN и проверьте, что браузер входит в туннель. Раздельная маршрутизация и собственный защищённый DNS браузера могут изменить результат.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть сайт", (dialog, which) -> {
                    try {
                        activity.startActivity(DnsRouteStatus.browserTest());
                    } catch (ActivityNotFoundException unavailable) {
                        ((SettingsActivity) activity).problem("Браузер для открытия теста не найден.");
                    }
                }).show();
    }

    private void tunnelDialog(){
        LinearLayout form=form();nextConnection(form);LinearLayout modes=group(form,"Режим работы");
        String[] values=Distribution.PLAY?new String[]{"both","tun"}:new String[]{"both","tun","proxy"};
        String[] labels=Distribution.PLAY?new String[]{"TUN + PROXY","TUN ONLY"}:new String[]{"TUN + PROXY","TUN ONLY","PROXY ONLY"};
        Spinner mode=spinner(modes,"Режим туннеля",labels,values,preferences.tunnelMode);
        formNote(modes,"TUN — VPN для приложений устройства. PROXY — локальные SOCKS5/HTTP для программ, в которых прокси настроен вручную. TUN + PROXY включает оба варианта.");
        LinearLayout protection=group(form,"Постоянная VPN");
        formNote(protection,"В настройках Android выберите ClickHide, включите постоянную VPN и блокировку соединений без VPN. Используйте TUN ONLY или TUN + PROXY. При системной блокировке приложения, исключённые из VPN, теряют доступ к сети. Правила сайтов внутри VPN действуют по настройкам ClickHide.");
        row(protection,"external",accent,"Открыть настройки VPN Android",null,
                ()->activity.startActivity(new android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)));
        LinearLayout tun=group(form,"Параметры TUN");EditText mtu=field(tun,"MTU: 1280–9000",String.valueOf(preferences.mtu),true);String[] stacks={"gvisor","system","mixed"};Spinner stack=spinner(tun,"Сетевой стек TUN",stacks,stacks,preferences.stack);Switch strict=switchRow(tun,"Строгая маршрутизация",Distribution.PLAY?"":"Не применяется в режиме PROXY ONLY.",preferences.strictRoute);
        LinearLayout proxy=group(form,"Локальный прокси");detailLink(proxy,"Локальный SOCKS5 и HTTP-прокси","local-proxy");formNote(proxy,Distribution.PLAY?"Порты, доступ из LAN/hotspot и авторизация. Работает в TUN + PROXY.":"Порты, доступ из LAN/hotspot и авторизация. Работает в TUN + PROXY и PROXY ONLY.");
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){enableGroup(tun,!values[position].equals("proxy"));}public void onNothingSelected(android.widget.AdapterView<?> parent){}});enableGroup(tun,!preferences.tunnelMode.equals("proxy"));
        dialog("Туннель",form,()->{preferences.tunnelMode=values[mode.getSelectedItemPosition()];preferences.mtu=integer(mtu);preferences.stack=stacks[stack.getSelectedItemPosition()];preferences.strictRoute=strict.isChecked();});
    }
    private void powerDialog(){
        LinearLayout form=form();LinearLayout economy=group(form,"Экономия батареи");Switch saver=switchRow(economy,"Экономить батарею","Реже обновлять интерфейс и скорость; не запускать автопинг при выключенном экране или в энергосбережении. Фоновые подписки — не чаще 3 ч; при открытии обновляются по сроку. Сам VPN продолжает работать.",preferences.batterySaver);nextConnection(form);LinearLayout sleep=group(form,"Блокировка и питание");
        Switch lock=switchRow(sleep,"Отключать при блокировке","Через 5 минут непрерывной блокировки завершить VPN, проверки и процессы ClickHide. Разблокировка до срока отменяет отключение. В режиме постоянной VPN Android этот таймер отключён.",preferences.disconnectOnLock);
        Switch awake=switchRow(sleep,"Держать устройство активным","Удерживать wakelock во время работы VPN. Может помочь на Xiaomi/HyperOS; на других устройствах может мешать засыпанию и разряжать батарею. Экран не включается.",preferences.keepAwake);
        LinearLayout notify=group(form,"Уведомление");Switch speed=switchRow(notify,"Скорость в уведомлении","Показывать загрузку и отдачу, пока экран включён.",preferences.speedNotification);
        formNote(form,"После автоматического завершения фоновые задания возобновятся при следующем открытии ClickHide или включении VPN. Android может задерживать таймер в режиме энергосбережения.");
        dialog("Питание и фон",form,()->{preferences.disconnectOnLock=lock.isChecked();preferences.batterySaver=saver.isChecked();preferences.keepAwake=awake.isChecked();preferences.speedNotification=speed.isChecked();});
    }

    private void providersDialog(){
        LinearLayout form=form(),updates=group(form,"Обновить");
        Switch auto=switchRow(updates,"Автообновление","Обновлять подписки автоматически по безлимитной сети.",preferences.backgroundUpdates);
        List<String> hourValues=new ArrayList<>(Arrays.asList("1","3","6","12","24","48","168"));if(!hourValues.contains(String.valueOf(preferences.defaultRefreshHours)))hourValues.add(String.valueOf(preferences.defaultRefreshHours));String[] hours=hourValues.toArray(new String[0]);String[] hourLabels=new String[hours.length];for(int i=0;i<hours.length;i++)hourLabels[i]=hours[i].equals("1")?"1 час":hours[i]+" ч.";Spinner interval=spinner(updates,"Интервал обновления",hourLabels,hours,String.valueOf(preferences.defaultRefreshHours));
        Switch provider=switchRow(updates,"Интервал из подписки","Использовать интервал провайдера, если он передан.",preferences.providerSettings);
        Switch notify=switchRow(updates,"Уведомлять об обновлениях","Показывать уведомление после успешного обновления.",preferences.notifyProviderUpdates);
        LinearLayout startup=group(form,"Обновлять при запуске");
        Switch launch=switchRow(startup,"Обновлять при запуске","Проверять срок обновления при открытии приложения.",preferences.updateOnLaunch);
        Switch pingStart=switchRow(startup,"Пинг при запуске","Тестировать задержку серверов при открытии.",preferences.pingOnLaunch);
        Switch pingUpdate=switchRow(startup,"Пинг при обновлении","Тестировать задержку после обновления провайдеров.",preferences.pingOnUpdate);
        LinearLayout reminders=group(form,"Срок подписки");
        Switch expiry=switchRow(reminders,"Напомнить за 3 дня","Одно уведомление для каждого срока подписки.",preferences.subscriptionReminders);
        formNote(form,"Фоновые обновления и напоминания могут откладываться Android. Пинг использует способ, URL и тайм-ауты из настроек пинга.");
        notify.setOnCheckedChangeListener((v,on)->{if(on)ProviderNotifications.requestPermission(activity,true);});
        expiry.setOnCheckedChangeListener((v,on)->{if(on)ProviderNotifications.requestPermission(activity,true);});
        dialog("Настройки провайдеров",form,()->{preferences.backgroundUpdates=auto.isChecked();preferences.defaultRefreshHours=Integer.parseInt(hours[interval.getSelectedItemPosition()]);preferences.providerSettings=provider.isChecked();preferences.notifyProviderUpdates=notify.isChecked();preferences.updateOnLaunch=launch.isChecked();preferences.pingOnLaunch=pingStart.isChecked();preferences.pingOnUpdate=pingUpdate.isChecked();preferences.subscriptionReminders=expiry.isChecked();});
    }
    private void appProxyPage(){LinearLayout form=form();AppRoutingEditor editor=new AppRoutingEditor(activity,preferences);form.addView(editor);dialog("Прокси по приложениям",form,editor::apply);}



    private void pingDialog(){
        LinearLayout form=form();LinearLayout test=group(form,"Способ проверки");String[] methods={"tcp","http","head"};Spinner method=spinner(test,"Тип пинга",new String[]{"TCP","via Proxy GET","via Proxy HEAD"},methods,preferences.pingMethod);
        formNote(test,"TCP проверяет соединение с адресом сервера. GET и HEAD проходят через выбранный профиль с подключением и TLS. Для HY2/TUIC в режиме TCP используется Proxy GET.");
        LinearLayout time=group(form,"Тайм-ауты");EditText timeout=field(time,"Таймаут, мс",String.valueOf(preferences.pingTimeout),true);formNote(time,"Тайм-аут TCP: от 500 до 10 000 мс.");
        TextView selected=label("Тайм-аут прокси-пинга: "+preferences.proxyPingTimeout/1000+" сек",14,text);selected.setPadding(dp(8),dp(12),dp(8),0);time.addView(selected);SeekBar proxy=new SeekBar(activity);proxy.setId(controlId("Тайм-аут прокси-пинга"));proxy.setMax(10);proxy.setProgress(Math.max(0,Math.min(10,Math.round(preferences.proxyPingTimeout/1000f)-5)));proxy.setPadding(dp(12),dp(4),dp(12),dp(4));time.addView(proxy,new LinearLayout.LayoutParams(-1,dp(44)));proxy.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int value,boolean user){selected.setText("Тайм-аут прокси-пинга: "+(value+5)+" сек");}public void onStartTrackingTouch(SeekBar bar){}public void onStopTrackingTouch(SeekBar bar){}});proxy.setContentDescription("Тайм-аут прокси-пинга, от 5 до 15 секунд");formNote(time,"5 сек — 15 сек. Относится к GET/HEAD, включая подключение, TLS и ожидание ответа.");
        LinearLayout target=group(form,"URL-тест");EditText url=field(target,"URL теста",preferences.pingUrl,false);formNote(target,"По умолчанию https://www.gstatic.com/generate_204. Укажите надёжный HTTP/HTTPS-адрес для GET/HEAD; для TCP этот адрес не используется.");
        LinearLayout display=group(form,"Отображение результата");String[] kinds={"time","status","both"};Spinner result=spinner(display,"Результат пинга",new String[]{"Время","Статус","Время и статус"},kinds,preferences.pingDisplay);
        dialog("Настройки пинга",form,()->{preferences.pingMethod=methods[method.getSelectedItemPosition()];preferences.pingTimeout=integer(timeout);preferences.proxyPingTimeout=(proxy.getProgress()+5)*1000;preferences.pingUrl=url.getText().toString().trim();preferences.pingDisplay=kinds[result.getSelectedItemPosition()];});
    }


    private void advancedDialog(){
        LinearLayout form=form();nextConnection(form);LinearLayout network=group(form,"Обработка трафика");
        Switch sniff=switchRow(network,"Анализ трафика (sniff)","Определять протокол и домен по началу соединения.",preferences.sniff),block=switchRow(network,"Блокировать UDP приложений","Отклонять UDP-трафик внутри VPN. Может нарушить голосовую связь и QUIC.",preferences.blockUdp);
        EditText udp=field(network,"Таймаут UDP, секунды (0 — автоматически)",String.valueOf(preferences.udpTimeout),true);
        LinearLayout xray=group(form,"Xray: соединения");String[] fingerprints={"","chrome","firefox","safari","ios","android","random"};Spinner fingerprint=spinner(xray,"Fingerprint TLS / Reality",new String[]{"Из профиля","Chrome","Firefox","Safari","iOS","Android","Случайный"},fingerprints,preferences.fingerprint);
        Switch fast=switchRow(xray,"Включать TCP Fast Open в Xray","Применяется только к соединениям Xray.",preferences.tcpFastOpen),route=switchRow(xray,"Xray: маршрутизация по домену (routeOnly)","Использовать найденный домен для маршрутизации, сохраняя адрес назначения.",preferences.routeOnly);
        EditText idle=field(xray,"Таймаут простоя Xray, секунды",String.valueOf(preferences.xrayIdle),true),buffer=field(xray,"Буфер Xray, КБ (0 — автоматически)",String.valueOf(preferences.xrayBufferKB),true);
        LinearLayout transport=group(form,"Xray: транспорт");detailLink(transport,"Фрагментирование Xray","fragment");detailLink(transport,"Мультиплексирование (Mux)","mux");detailLink(transport,"Шумы UDP Xray","noise");
        LinearLayout memory=group(form,"Память");String[] caps={"0","40","60","80","100","150","200","300"};Spinner cap=spinner(memory,"Порог памяти ClickHide",new String[]{"Без ограничений","40 МБ","60 МБ","80 МБ","100 МБ","150 МБ","200 МБ","300 МБ"},caps,String.valueOf(preferences.memoryLimitMB));Switch monitor=switchRow(memory,"Мониторинг памяти","Показывать память приложения на главной.",preferences.memoryMonitor);formNote(memory,"При превышении PSS-порога ручное подключение остановится. В режиме «Постоянная VPN» Android порог остановки не применяется. Учитываются основные процессы и сетевые ядра; это не ограничение выделения памяти.");
        dialog("Расширенные настройки",form,()->{preferences.fingerprint=fingerprints[fingerprint.getSelectedItemPosition()];preferences.tcpFastOpen=fast.isChecked();preferences.sniff=sniff.isChecked();preferences.blockUdp=block.isChecked();preferences.routeOnly=route.isChecked();preferences.xrayIdle=integer(idle);preferences.xrayBufferKB=integer(buffer);preferences.udpTimeout=integer(udp);preferences.memoryLimitMB=Integer.parseInt(caps[cap.getSelectedItemPosition()]);preferences.memoryMonitor=monitor.isChecked();});
    }

    private void logsDialog(){LinearLayout form=form();String[] levels={"none","errors","events","diagnostic"};Spinner level=spinner(form,"Запись событий туннеля",new String[]{"Выключено","Ошибки и предупреждения","События и ошибки","Подробная диагностика"},levels,preferences.logLevel);EditText hours=field(form,"Хранить события, часы: 1–8760",String.valueOf(preferences.logHours),true);TextView view=label("Открыть журнал туннеля",15,accent);Ui.Glyph chevron=new Ui.Glyph("chevron-right",accent);chevron.setBounds(0,0,dp(14),dp(14));view.setCompoundDrawablesRelative(null,null,chevron,null);view.setCompoundDrawablePadding(dp(4));view.setGravity(Gravity.CENTER_VERTICAL);view.setPadding(dp(4),dp(16),dp(4),dp(16));form.addView(view,new LinearLayout.LayoutParams(-2,-2));AlertDialog dialog=dialog("Логи туннеля",form,()->{preferences.logLevel=levels[level.getSelectedItemPosition()];preferences.logHours=integer(hours);});view.setOnClickListener(v->{if(dialog!=null)dialog.dismiss();host.logs();});}
    private void schemesDialog(){String example="clickhide://import?url=https%3A%2F%2Fexample.com%2Fsub%2Fid";new AppDialog(activity).setTitle("Схемы URL-адресов").setMessage("clickhide://import?url=<адрес подписки>\nclickhide://import?config=<ссылка сервера>\n\nЗначение параметра кодируется как URL. После открытия приложение покажет импорт для проверки. Также доступны прямые vless://, trojan://, anytls://, naive+https://, naive+quic://, mieru://, mierus://, hy2://, hysteria2:// и tuic://.\n\nПример:\n"+example).setPositiveButton("Закрыть",null).setNeutralButton("Скопировать пример",(d,w)->((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ClickHide URL",example))).show();}


    private void detailLink(LinearLayout form,String title,String key){if(!grouped(form)){((SettingsActivity)activity).action(form,title,()->open(key));return;}groupLine(form);LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(14),dp(8),dp(14));row.setMinimumHeight(dp(56));row.addView(label(title,14,text),new LinearLayout.LayoutParams(0,-2,1));ImageView arrow=new ImageView(activity);arrow.setImageDrawable(new Ui.Glyph("chevron-right",accent));row.addView(arrow,new LinearLayout.LayoutParams(dp(16),dp(16)));row.setContentDescription(title);row.setOnClickListener(v->open(key));form.addView(row,new LinearLayout.LayoutParams(-1,-2));}

    private void fragmentPage(){LinearLayout form=form();nextConnection(form);Switch enabled=switchField(form,"Фрагментирование TLS ClientHello",preferences.fragmentEnabled);form.addView(note(label("Применяется к Xray-профилям VLESS/Trojan. Другие ядра не изменяются. Может увеличивать время подключения.",12,muted)));String[] packetModes={"tlshello","1-3","1-5"};Spinner packets=spinner(form,"Пакеты",new String[]{"TLS ClientHello","Первые 1–3 записи","Первые 1–5 записей"},packetModes,preferences.fragmentPackets);EditText splitMin=field(form,"Минимальное число фрагментов",String.valueOf(preferences.fragmentSplitMin),true),splitMax=field(form,"Максимальное число фрагментов",String.valueOf(preferences.fragmentSplitMax),true);EditText min=field(form,"Минимальная длина фрагмента, байт",String.valueOf(preferences.fragmentMin),true),max=field(form,"Максимальная длина фрагмента, байт",String.valueOf(preferences.fragmentMax),true),delayMin=field(form,"Минимальная задержка, мс",String.valueOf(preferences.fragmentDelayMin),true),delayMax=field(form,"Максимальная задержка, мс",String.valueOf(preferences.fragmentDelayMax),true);dialog("Фрагментирование",form,()->{preferences.fragmentEnabled=enabled.isChecked();preferences.fragmentPackets=packetModes[packets.getSelectedItemPosition()];preferences.fragmentSplitMin=integer(splitMin);preferences.fragmentSplitMax=integer(splitMax);preferences.fragmentMin=integer(min);preferences.fragmentMax=integer(max);preferences.fragmentDelayMin=integer(delayMin);preferences.fragmentDelayMax=integer(delayMax);});}
    private void noisePage(){LinearLayout form=form();nextConnection(form);form.addView(label("Шумы Xray работают только с UDP-транспортом mKCP + TLS. Для TCP / gRPC / XHTTP включение будет отклонено. HY2 и TUIC используют sing-box и не изменяются.",13,muted));Switch enabled=switchField(form,"Шумы UDP Xray",preferences.noiseEnabled);String[] types={"rand","str","hex","base64"};Spinner type=spinner(form,"Тип шума",new String[]{"Случайные байты","Текст","Hex","Base64"},types,preferences.noiseType);EditText packet=field(form,"Пакет / длина случайного пакета 1–8192",preferences.noisePacket,false),min=field(form,"Минимальная задержка, мс",String.valueOf(preferences.noiseDelayMin),true),max=field(form,"Максимальная задержка, мс",String.valueOf(preferences.noiseDelayMax),true);dialog("Шумы UDP Xray",form,()->{preferences.noiseEnabled=enabled.isChecked();preferences.noiseType=types[type.getSelectedItemPosition()];preferences.noisePacket=packet.getText().toString().trim();preferences.noiseDelayMin=integer(min);preferences.noiseDelayMax=integer(max);});}
    private void muxPage(){LinearLayout form=form();nextConnection(form);Switch enabled=switchField(form,"Включить Mux в Xray",preferences.muxEnabled);form.addView(note(label("Потоки нескольких соединений объединяются в транспорт. Это не общий лимит TCP/UDP приложения. Для XHTTP и профилей с XTLS Flow Mux нужно выключить.",12,muted)));EditText tcp=field(form,"TCP-потоки Mux: -1…128",String.valueOf(preferences.muxTcp),true),udp=field(form,"XUDP-потоки: -1…1024",String.valueOf(preferences.muxUdp),true);String[] modes={"reject","allow","skip"};Spinner quic=spinner(form,"QUIC в Mux",new String[]{"Отклонять","Разрешать","В обход Mux"},modes,preferences.muxQuic);dialog("Мультиплексирование",form,()->{preferences.muxQuic=modes[quic.getSelectedItemPosition()];preferences.muxEnabled=enabled.isChecked();preferences.muxTcp=integer(tcp);preferences.muxUdp=integer(udp);});}
    private void proxyPage(){LinearLayout form=form();nextConnection(form);form.addView(note(label("Действует в режимах TUN + Proxy и Proxy. Адрес этого устройства: 127.0.0.1. LAN-доступ требует авторизацию обоих прокси. Перед сбросом логина и пароля остановите VPN или прокси.",12,muted)));EditText socks=field(form,"Порт SOCKS5",String.valueOf(preferences.socksPort),true),http=field(form,"Порт HTTP-прокси",String.valueOf(preferences.httpPort),true);Switch lan=switchField(form,"Доступ из локальной сети / hotspot",preferences.proxyBindLan),socksAuth=switchField(form,"SOCKS5 авторизация",preferences.socksAuth),httpAuth=switchField(form,"HTTP-прокси авторизация",preferences.httpAuth);try{ProfileStore store=new ProfileStore(activity);ProfileStore.ProxyIdentity identity=store.proxyIdentity();SettingsActivity detail=(SettingsActivity)activity;detail.paragraph(form,"Логин: "+identity.user+"\nПароль хранится в зашифрованном хранилище.");detail.action(form,"Копировать логин",()->((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(Ui.sensitiveClip("ClickHide proxy user",identity.user)));detail.action(form,"Копировать пароль",()->((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(Ui.sensitiveClip("ClickHide proxy password",identity.password)));detail.action(form,"Сбросить логин/пароль",()->{try{store.resetProxyIdentity();activity.recreate();}catch(Exception failed){problem(failed);}});}catch(Exception failed){problem(failed);}dialog("Локальный прокси",form,()->{preferences.socksPort=integer(socks);preferences.httpPort=integer(http);preferences.proxyBindLan=lan.isChecked();preferences.socksAuth=socksAuth.isChecked();preferences.httpAuth=httpAuth.isChecked();});}
    private void updatesPage(){LinearLayout form=form();((SettingsActivity)activity).updatePage(form,()->{});((SettingsActivity)activity).attach(form,null);}


}
