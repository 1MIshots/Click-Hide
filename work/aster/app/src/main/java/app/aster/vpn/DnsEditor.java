package app.aster.vpn;
import android.content.Context;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class DnsEditor extends LinearLayout {
    private String selected;private final List<TextView> choices=new ArrayList<>();private final EditText ip,host;private final LinearLayout custom;private final Appearance colors;
    DnsEditor(Context context,AppSettings settings){super(context);setId(0x08002000);setOrientation(VERTICAL);colors=new Appearance(context,settings);selected=DnsPresets.selected(settings);
        String[] details={"1.1.1.1 · DNS-over-HTTPS","8.8.8.8 · DNS-over-HTTPS","9.9.9.9 · фильтрация вредоносных доменов","IP и TLS-имя вашего DoH-сервера"};
        for(int i=0;i<DnsPresets.KEYS.length;i++){final int index=i;TextView button=Ui.text(context,DnsPresets.NAMES[i]+"\n"+details[i],14,colors.text);button.setContentDescription("DNS: "+DnsPresets.NAMES[i]);button.setPadding(dp(16),dp(15),dp(16),dp(15));button.setFocusable(true);button.setOnClickListener(v->{Ui.feedback(v);selected=DnsPresets.KEYS[index];update();});LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);bounds.setMargins(0,0,0,dp(10));addView(button,bounds);choices.add(button);}
        custom=new LinearLayout(context);custom.setOrientation(VERTICAL);ip=field("DNS-over-HTTPS: IP сервера",settings.dnsIp);host=field("TLS-имя DNS-сервера",settings.dnsName);addView(custom);update();
    }
    private int dp(float n){return Ui.dp(getContext(),n);}private EditText field(String title,String value){TextView label=Ui.text(getContext(),title,12,colors.muted);custom.addView(label);EditText edit=new EditText(getContext());edit.setTextColor(colors.text);edit.setTextSize(15);edit.setSingleLine(true);edit.setText(value);edit.setId(0x05000000|(title.hashCode()&0xffffff));custom.addView(edit,new LinearLayout.LayoutParams(-1,dp(52)));return edit;}
    private void update(){for(int i=0;i<choices.size();i++){boolean on=DnsPresets.KEYS[i].equals(selected);TextView button=choices.get(i);button.setSelected(on);button.setTextColor(on?colors.accent:colors.text);button.setBackground(Ui.shape(getContext(),on?colors.selected:colors.card,14,on?colors.accent:colors.border));}custom.setVisibility(selected.equals("custom")?VISIBLE:GONE);}
    void applyTo(AppSettings settings){if(selected.equals("custom")){settings.dnsIp=ip.getText().toString().trim();settings.dnsName=host.getText().toString().trim();}else DnsPresets.apply(selected,settings);}
    protected Parcelable onSaveInstanceState(){Bundle b=new Bundle();b.putParcelable("super",super.onSaveInstanceState());b.putString("selected",selected);return b;}
    protected void onRestoreInstanceState(Parcelable state){if(state instanceof Bundle){Bundle b=(Bundle)state;super.onRestoreInstanceState(b.getParcelable("super"));String key=b.getString("selected","custom");selected=Arrays.asList(DnsPresets.KEYS).contains(key)?key:"custom";update();}else super.onRestoreInstanceState(state);}
}
