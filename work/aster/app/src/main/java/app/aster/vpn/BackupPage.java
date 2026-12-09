package app.aster.vpn;
import android.content.*;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;

final class BackupPage {
    private final SettingsActivity activity;private final LinearLayout form;private final Appearance colors;private final BackupFlow flow;
    private CheckBox state,settings;
    BackupPage(SettingsActivity activity,LinearLayout form){this.activity=activity;this.form=form;colors=new Appearance(activity,AppSettings.load(activity));flow=activity.backupFlow();}
    private int dp(float n){return Ui.dp(activity,n);}
    private LinearLayout card(String title,String description){
        LinearLayout box=new LinearLayout(activity);box.setOrientation(1);box.setPadding(dp(16),dp(18),dp(16),dp(18));box.setBackground(Ui.shape(activity,colors.card,20,colors.border));
        TextView heading=Ui.text(activity,title,18,colors.text);heading.setTypeface(null,Typeface.BOLD);box.addView(heading);
        TextView body=Ui.text(activity,description,14,colors.muted);body.setPadding(0,dp(12),0,dp(14));box.addView(body);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,0,0,dp(18));form.addView(box,bounds);return box;
    }
    private void action(LinearLayout box,String label,boolean primary,Runnable action){
        TextView view=primary?Ui.action(activity,label,colors,action):Ui.text(activity,label,15,colors.accent);
        if(!primary){view.setGravity(Gravity.CENTER);view.setPadding(dp(12),dp(15),dp(12),dp(15));view.setMinHeight(dp(52));view.setBackground(Ui.shape(activity,colors.card,14,colors.border));view.setOnClickListener(v->action.run());}
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,dp(8),0,0);box.addView(view,bounds);
    }
    private void export(int mode){flow.options(state.isChecked(),settings.isChecked());flow.export(mode);}
    void render(){
        LinearLayout create=card("Создать резервную копию","Сохранить провайдеров, серверы и настройки в один файл. Копия шифруется вашим паролем.");
        LinearLayout advanced=new LinearLayout(activity);advanced.setOrientation(1);advanced.setVisibility(View.GONE);
        TextView expand=Ui.text(activity,"Дополнительные параметры",14,colors.muted);Ui.Glyph chevron=new Ui.Glyph("chevron-down",colors.muted);chevron.setBounds(0,0,dp(16),dp(16));expand.setCompoundDrawablesRelative(null,null,chevron,null);expand.setCompoundDrawablePadding(dp(6));expand.setGravity(Gravity.CENTER_VERTICAL);expand.setPadding(0,dp(10),0,dp(16));expand.setOnClickListener(v->{boolean show=advanced.getVisibility()!=View.VISIBLE;Motion.reveal(advanced,show);chevron.flip(show);expand.invalidate();});create.addView(expand,new LinearLayout.LayoutParams(-2,-2));
        state=new CheckBox(activity);state.setText("Провайдеры и серверы");state.setTextColor(colors.text);state.setChecked(true);state.setId(0x07001131);advanced.addView(state);
        settings=new CheckBox(activity);settings.setText("Настройки и выбор приложений");settings.setTextColor(colors.text);settings.setChecked(true);settings.setId(0x07001132);advanced.addView(settings);create.addView(advanced);
        action(create,"Экспортировать",true,()->export(BackupFlow.FILE));
        LinearLayout transfer=new LinearLayout(activity);transfer.setOrientation(activity.getResources().getConfiguration().screenWidthDp<360||activity.getResources().getConfiguration().fontScale>1.1f?1:0);
        for(int mode:new int[]{BackupFlow.QR,BackupFlow.LINK}){TextView button=Ui.text(activity,mode==BackupFlow.QR?"Показать QR":"Копировать ссылку",14,colors.accent);button.setGravity(Gravity.CENTER);button.setMinHeight(dp(64));button.setPadding(dp(8),dp(12),dp(8),dp(12));button.setBackground(Ui.shape(activity,colors.card,14,colors.border));button.setOnClickListener(v->export(mode));boolean vertical=transfer.getOrientation()==1;LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(vertical?-1:0,-2,vertical?0:1);p.setMargins(mode==BackupFlow.LINK&&!vertical?dp(8):0,dp(10),0,0);transfer.addView(button,p);}create.addView(transfer);
        LinearLayout restore=card("Восстановить","Выберите файл резервной копии. Перед применением вы увидите, что именно будет восстановлено.");
        action(restore,"Выбрать файл",false,()->flow.show(true));
        action(restore,"Сканировать QR",false,()->activity.startActivityForResult(new Intent(activity,QrScannerActivity.class).putExtra("backup",true),104));
        action(restore,"Вставить ссылку",false,()->{ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);if(clipboard.hasPrimaryClip()&&clipboard.getPrimaryClip().getItemCount()>0){CharSequence value=clipboard.getPrimaryClip().getItemAt(0).coerceToText(activity);flow.restoreLink(value==null?"":value.toString());}else activity.problem("В буфере обмена нет ссылки");});
        TextView info=Ui.text(activity,"Файл не содержит пароли локального SOCKS5/HTTP-прокси и разрешения Android. На новом устройстве данные прокси создаются заново. HWID другого устройства не переносится.",12,colors.muted);info.setPadding(dp(16),dp(16),dp(16),dp(16));info.setBackground(Ui.shape(activity,colors.announcement,16,0));form.addView(info);
    }
}
