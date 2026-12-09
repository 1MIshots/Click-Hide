package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.content.pm.*;
import android.graphics.Typeface;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Independent app assignments. The tabs choose the list being edited, never the global policy. */
final class AppRoutingEditor extends LinearLayout {
    private final Activity activity;private final AppSettings settings;private final Appearance colors;
    private final Set<String> direct=new LinkedHashSet<>(),vpn=new LinkedHashSet<>();
    private final ExecutorService worker=ResourceExecutors.fixed(1,"app-inventory");
    private final List<ApplicationInfo> entries=new ArrayList<>();private final Map<String,String> labels=new HashMap<>();
    private enum Filter {
        ALL("Все приложения"), ASSIGNED("С заданным маршрутом"), DIRECT("Напрямую"),
        VPN("Через VPN"), DEFAULT("По умолчанию");

        final String label;
        Filter(String label) { this.label = label; }

        boolean matches(boolean direct, boolean vpn) {
            switch (this) {
                case ASSIGNED: return direct || vpn;
                case DIRECT: return direct;
                case VPN: return vpn;
                case DEFAULT: return !direct && !vpn;
                default: return true;
            }
        }

        @Override public String toString() { return label; }
    }

    private final LinearLayout routingOptions;
    private final TextView optionsButton;
    private final Spinner filter;
    private final CheckBox assignedFirst;
    private final LinearLayout apps;private final TextView count,directTab,vpnTab;private final Switch enabled,hide,automatic;private final Spinner defaults;
    private String tab="direct";
    private String[] searchTerms = new String[0];
    private int limit=40;
    private boolean alive=true, inventoryReady;
    private final int directColor=0xffeab665,vpnColor=0xff77a9ff;
    AppRoutingEditor(Activity activity,AppSettings settings){
        super(activity);this.activity=activity;this.settings=settings;colors=new Appearance(activity,settings);direct.addAll(settings.directPackages);vpn.addAll(settings.vpnPackages);setOrientation(VERTICAL);setId(0x07001120);
        enabled=new Switch(activity);enabled.setText("Правила по приложениям");enabled.setTextColor(colors.text);enabled.setChecked(!settings.appMode.equals("off"));enabled.setMinHeight(dp(54));addView(enabled);
        automatic=new Switch(activity);automatic.setText("Знакомые приложения напрямую");automatic.setTextColor(colors.text);automatic.setChecked(settings.automaticDirectApps);automatic.setMinHeight(dp(54));addView(automatic);
        EditText search=new EditText(activity);search.setId(0x07001116);search.setSingleLine(true);search.setTextSize(15);search.setTextColor(colors.text);search.setHintTextColor(colors.muted);search.setHint("Поиск приложений…");addView(search,new LayoutParams(-1,dp(54)));
        filter = new ChoiceSpinner(activity,"Фильтр маршрутов приложений");
        filter.setId(0x07001121);
        filter.setContentDescription("Фильтр маршрутов приложений");
        filter.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, Filter.values()));
        addView(filter, new LayoutParams(-1, dp(48)));

        assignedFirst = new CheckBox(activity);
        assignedFirst.setId(0x07001122);
        assignedFirst.setText("Сначала приложения с правилами");
        assignedFirst.setTextColor(colors.text);
        assignedFirst.setChecked(true);
        assignedFirst.setMinHeight(dp(48));
        addView(assignedFirst);
        hide=new Switch(activity);hide.setText("Скрыть системные приложения");hide.setTextColor(colors.muted);hide.setChecked(settings.hideSystemApps);hide.setMinHeight(dp(52));addView(hide);
        count=Ui.text(activity,"",12,colors.muted);count.setPadding(0,dp(12),0,dp(12));addView(count);
        routingOptions = new LinearLayout(activity);
        routingOptions.setOrientation(VERTICAL);
        routingOptions.setVisibility(GONE);
        optionsButton = button("Настройки списков", () -> showOptions(routingOptions.getVisibility() != VISIBLE));
        addView(optionsButton);
        routingOptions.addView(note("Изменения применяются после переподключения VPN."));
        routingOptions.addView(Ui.text(activity,"Для остальных приложений",14,colors.text));
        defaults=new ChoiceSpinner(activity,"Для остальных приложений");defaults.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,new String[]{"Через VPN · с правилами сайтов","Напрямую"}));defaults.setSelection(settings.defaultAppRoute.equals("direct")?1:0);routingOptions.addView(defaults,new LayoutParams(-1,dp(54)));
        LinearLayout tabs=new LinearLayout(activity);directTab=button("Список напрямую",()->{tab="direct";render();});vpnTab=button("Список через VPN",()->{tab="vpn";render();});tabs.addView(directTab,new LayoutParams(0,-2,1));tabs.addView(vpnTab,new LayoutParams(0,-2,1));routingOptions.addView(tabs);
        routingOptions.addView(note("Вкладки выбирают список для импорта и очистки. «Через VPN» имеет приоритет над обходом российских сайтов."));
        LinearLayout transfer=new LinearLayout(activity);for(String action:new String[]{"Импорт","Экспорт","Очистить список"}){TextView b=button(action,()->{if(action.equals("Импорт"))importLists();else if(action.equals("Экспорт"))exportLists();else{active().clear();render();}});transfer.addView(b,new LayoutParams(0,-2,1));}routingOptions.addView(transfer);
        addView(routingOptions);
        apps=new LinearLayout(activity);apps.setOrientation(VERTICAL);addView(apps);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int after){}public void onTextChanged(CharSequence s,int st,int before,int c){String query=s.toString().trim().toLowerCase(Locale.ROOT);searchTerms=query.isEmpty()?new String[0]:query.split("\\s+");limit=40;render();}public void afterTextChanged(Editable e){}});
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                limit = 40;
                render();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        assignedFirst.setOnCheckedChangeListener((button, checked) -> render());
        automatic.setOnCheckedChangeListener((button, checked) -> render());
        hide.setOnCheckedChangeListener((b,on)->render());render();
        worker.execute(()->{List<ApplicationInfo> list=new ArrayList<>();for(ApplicationInfo info:activity.getPackageManager().getInstalledApplications(0)){if(!info.packageName.equals(activity.getPackageName()))list.add(info);}Map<String,String> names=new HashMap<>();for(ApplicationInfo info:list){if(Thread.currentThread().isInterrupted())return;names.put(info.packageName,info.loadLabel(activity.getPackageManager()).toString());}list.sort((a,b)->names.get(a.packageName).compareToIgnoreCase(names.get(b.packageName)));activity.runOnUiThread(()->{if(alive&&!activity.isDestroyed()){entries.addAll(list);labels.putAll(names);inventoryReady=true;render();}});});
    }
    private void showOptions(boolean expanded) {
        Motion.reveal(routingOptions, expanded);
        optionsButton.setText(expanded ? "Свернуть настройки списков" : "Настройки списков");
        optionsButton.setContentDescription(optionsButton.getText());
    }

    private int dp(float n){return Ui.dp(activity,n);}
    private TextView note(String value){TextView n=Ui.text(activity,value,12,colors.muted);n.setPadding(dp(6),dp(12),dp(6),dp(12));return n;}
    private TextView button(String label,Runnable action){TextView b=Ui.text(activity,label,13,colors.text);b.setGravity(Gravity.CENTER);b.setPadding(dp(8),dp(15),dp(8),dp(15));b.setMinHeight(dp(54));b.setBackground(Ui.shape(activity,colors.card,12,colors.border));b.setContentDescription(label);b.setOnClickListener(v->action.run());return b;}
    private Set<String> active(){return tab.equals("direct")?direct:vpn;}
    private void assign(String name,boolean checked){if(checked){active().add(name);(tab.equals("direct")?vpn:direct).remove(name);}else active().remove(name);render();}
    private void render(){
        if(apps==null)return;
        Set<String> auto=automatic.isChecked()?AppRouting.automaticDirect(entries,vpn):Collections.emptySet();
        Set<String> effectiveDirect=new HashSet<>(direct);effectiveDirect.addAll(auto);
        apps.removeAllViews();count.setText("Напрямую: "+effectiveDirect.size()+" · Через VPN: "+vpn.size());
        for(TextView b:new TextView[]{directTab,vpnTab}){boolean selected=(b==directTab)==tab.equals("direct");b.setSelected(selected);b.setTextColor(b==directTab?directColor:vpnColor);b.setBackground(Ui.shape(activity,selected?colors.selected:colors.card,12,selected?(b==directTab?directColor:vpnColor):colors.border));}
        Filter selection = (Filter) filter.getSelectedItem();
        if (selection == null) selection = Filter.ALL;
        List<ApplicationInfo> matches = new ArrayList<>();
        for (ApplicationInfo app : entries) {
            String name = app.packageName;
            boolean d = effectiveDirect.contains(name), v = vpn.contains(name);
            boolean system = (app.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            if (hide.isChecked() && system && !d && !v) continue;
            if (!selection.matches(d, v)) continue;
            if (!matchesSearch(name, labels.getOrDefault(name, name))) continue;
            matches.add(app);
        }
        if (assignedFirst.isChecked()) {
            matches.sort(Comparator.comparingInt(app -> effectiveDirect.contains(app.packageName)
                    || vpn.contains(app.packageName) ? 0 : 1));
        }
        count.append("\nНайдено приложений: " + matches.size());
        if (matches.isEmpty()) {
            apps.addView(note(inventoryReady ? "Нет приложений по выбранному фильтру." : "Загружаем список приложений…"));
            return;
        }
        for (int i = 0; i < Math.min(matches.size(), limit); i++) {
            String name = matches.get(i).packageName;
            String label = labels.getOrDefault(name, name);
            boolean d=effectiveDirect.contains(name),v=vpn.contains(name);int ink=d?directColor:v?vpnColor:colors.muted;
            LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(8),dp(12));row.setBackground(Ui.shape(activity,colors.card,14,d||v?ink:colors.border));
            LinearLayout text=new LinearLayout(activity);text.setOrientation(VERTICAL);TextView title=Ui.text(activity,label,15,colors.text);title.setTypeface(null,Typeface.BOLD);text.addView(title);text.addView(Ui.text(activity,name,10,colors.muted));TextView badge=Ui.text(activity,d?"Напрямую":v?"Через VPN":"По умолчанию",13,ink);if(d||v){Ui.Glyph mark=new Ui.Glyph(d?"external":"shield",ink);mark.setBounds(0,0,dp(14),dp(14));badge.setCompoundDrawablesRelative(mark,null,null,null);badge.setCompoundDrawablePadding(dp(5));badge.setGravity(Gravity.CENTER_VERTICAL);}badge.setContentDescription("Маршрут "+name+": "+(d?"Напрямую":v?"Через VPN":"По умолчанию"));text.addView(badge);row.addView(text,new LayoutParams(0,-2,1));TextView change=button("Изменить",()->new AppDialog(activity).setTitle("Маршрут: "+label).setSingleChoiceItems(new String[]{"По умолчанию","Напрямую","Через VPN"},direct.contains(name)?1:v?2:0,(dialog,which)->{direct.remove(name);vpn.remove(name);if(which==1)direct.add(name);if(which==2)vpn.add(name);dialog.dismiss();render();}).setNegativeButton("Отмена",null).show());row.addView(change);row.setOnClickListener(w->change.performClick());LayoutParams bounds=new LayoutParams(-1,-2);bounds.setMargins(0,dp(8),0,0);apps.addView(row,bounds);
        }if(matches.size()>limit)apps.addView(button("Показать ещё",()->{limit+=40;render();}));
    }
    private boolean matchesSearch(String packageName, String label) {
        if (searchTerms.length == 0) return true;
        String searchable = (label + " " + packageName).toLowerCase(Locale.ROOT);
        for (String term : searchTerms) if (!searchable.contains(term)) return false;
        return true;
    }

    private void exportLists(){try{JSONObject data=new JSONObject().put("format","clickhide-app-rules").put("version",1).put("default",defaults.getSelectedItemPosition()==1?"direct":"vpn").put("direct",new JSONArray(direct)).put("vpn",new JSONArray(vpn));((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Правила приложений ClickHide",data.toString(2)));Toast.makeText(activity,"Оба списка скопированы с указанием маршрутов",0).show();}catch(Exception ignored){}}
    private void importLists(){EditText input=new EditText(activity);input.setMinLines(4);input.setMaxLines(8);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(512*1024)});AlertDialog dialog=new AppDialog(activity).setTitle("Импорт правил").setMessage("JSON восстанавливает оба списка. Обычный список пакетов заменяет только редактируемый список.").setView(input).setNeutralButton("Вставить",null).setNegativeButton("Отмена",null).setPositiveButton("Импортировать",null).create();dialog.setOnShowListener(x->{dialog.getButton(-3).setOnClickListener(b->{ClipboardManager c=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);if(c.hasPrimaryClip())input.setText(c.getPrimaryClip().getItemAt(0).coerceToText(activity));});dialog.getButton(-1).setOnClickListener(b->{try{String value=input.getText().toString().trim();if(value.startsWith("{")){JSONObject json=new JSONObject(value);if(!json.optString("format").equals("clickhide-app-rules"))throw new Exception("Нужен формат правил ClickHide");Set<String> a=AppRouting.parse(String.join("\n",array(json.getJSONArray("direct")))),z=AppRouting.parse(String.join("\n",array(json.getJSONArray("vpn"))));Set<String> common=new HashSet<>(a);common.retainAll(z);if(!common.isEmpty())throw new Exception("Одно приложение указано в обоих списках");direct.clear();direct.addAll(a);vpn.clear();vpn.addAll(z);defaults.setSelection(json.optString("default").equals("direct")?1:0);}else{Set<String> parsed=AppRouting.parse(value);active().clear();active().addAll(parsed);(tab.equals("direct")?vpn:direct).removeAll(parsed);}direct.remove(activity.getPackageName());vpn.remove(activity.getPackageName());render();dialog.dismiss();}catch(Exception error){input.setError(error.getMessage());}});});dialog.show();}
    private List<String> array(JSONArray a)throws Exception{List<String> result=new ArrayList<>();for(int i=0;i<a.length();i++)result.add(a.getString(i));return result;}
    void apply()throws Exception{settings.automaticDirectApps=automatic.isChecked();settings.directPackages=new LinkedHashSet<>(direct);settings.vpnPackages=new LinkedHashSet<>(vpn);settings.defaultAppRoute=defaults.getSelectedItemPosition()==1?"direct":"vpn";settings.appMode=enabled.isChecked()?(settings.defaultAppRoute.equals("direct")?"include":"exclude"):"off";settings.appProxyMode=settings.appMode.equals("off")?"exclude":settings.appMode;settings.packages.clear();settings.hideSystemApps=hide.isChecked();AppRouting.prepare(settings);AppRouting.validateInstalled(activity,settings);if(settings.appMode.equals("include")&&settings.packages.isEmpty())throw new Exception("Для остальных выбран прямой маршрут. Добавьте хотя бы одно приложение в «Через VPN».");}
    @Override protected Parcelable onSaveInstanceState(){Bundle out=new Bundle();out.putParcelable("parent",super.onSaveInstanceState());out.putStringArrayList("direct",new ArrayList<>(direct));out.putStringArrayList("vpn",new ArrayList<>(vpn));out.putString("tab",tab);out.putBoolean("options",routingOptions.getVisibility()==VISIBLE);out.putBoolean("enabled",enabled.isChecked());out.putBoolean("automatic",automatic.isChecked());out.putInt("default",defaults.getSelectedItemPosition());return out;}
    @Override protected void onRestoreInstanceState(Parcelable saved){if(!(saved instanceof Bundle)){super.onRestoreInstanceState(saved);return;}Bundle b=(Bundle)saved;super.onRestoreInstanceState(b.getParcelable("parent"));direct.clear();direct.addAll(b.getStringArrayList("direct"));vpn.clear();vpn.addAll(b.getStringArrayList("vpn"));tab=b.getString("tab","direct");showOptions(b.getBoolean("options"));enabled.setChecked(b.getBoolean("enabled"));automatic.setChecked(b.getBoolean("automatic",settings.automaticDirectApps));defaults.setSelection(b.getInt("default"));render();}
    @Override protected void onDetachedFromWindow(){alive=false;worker.shutdownNow();super.onDetachedFromWindow();}
}
