package app.aster.vpn;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Compact account/action row and one shared traffic/update footer. */
final class SubscriptionHeader extends LinearLayout {
    static final int IDENTITY_ID=0x09110001,TRAFFIC_ID=0x09110002,TIME_ID=0x09110003;
    SubscriptionHeader(Context context,Appearance colors,Subscription sub,boolean updating,String traffic,Runnable refresh,Runnable ping,Runnable more){
        this(context,colors,sub,updating,traffic,"TCP",refresh,ping,more);
    }
    SubscriptionHeader(Context context,Appearance colors,Subscription sub,boolean updating,String traffic,String pingKind,Runnable refresh,Runnable ping,Runnable more){
        super(context);setOrientation(VERTICAL);setPadding(dp(14),dp(12),dp(14),dp(10));SubscriptionLabels.Info info=SubscriptionLabels.prepare(sub);setContentDescription("Сводка подписки "+info.title);
        LinearLayout top=new LinearLayout(context);top.setGravity(Gravity.CENTER_VERTICAL);LinearLayout identity=new LinearLayout(context);identity.setId(IDENTITY_ID);identity.setOrientation(VERTICAL);identity.setPadding(0,0,dp(8),0);
        String primary=!sub.providerName?info.title:info.account.isEmpty()?"Подписка":info.account;
        TextView name=label(primary,15,colors.text,2);name.setTypeface(null,Typeface.BOLD);name.setTooltipText(primary);identity.addView(name);
        String id=(!sub.providerName&&!info.account.isEmpty()&&!primary.equals(info.account)?info.account+" · ":"")+"ID "+info.id;TextView shortId=label(id,10,colors.muted,2);identity.addView(shortId);
        if(!info.contact.isEmpty()){String contact=info.contact.startsWith("Почта: ")?info.contact.substring(7):info.contact.startsWith("Telegram: @")?info.contact.substring(10):info.contact;TextView login=label(contact,11,colors.muted,2);login.setTooltipText(info.contact);login.setContentDescription(info.contact);identity.addView(login);}
        top.addView(identity,new LayoutParams(0,LayoutParams.WRAP_CONTENT,1));
        String title=info.title;View update=Ui.tool(context,"refresh","Обновить подписку "+title,colors,refresh);update.setEnabled(!updating);update.setAlpha(updating?.45f:1);update.setBackground(new android.graphics.drawable.InsetDrawable(update.getBackground(),dp(4)));top.addView(update,new LayoutParams(dp(48),dp(48)));
        for(View action:new View[]{Ui.tool(context,"ping","Проверить "+pingKind+"-пинг подписки "+title,colors,ping),Ui.tool(context,"more","Действия с подпиской "+title,colors,more)}){LayoutParams bounds=new LayoutParams(dp(48),dp(48));bounds.setMargins(dp(2),0,0,0);action.setBackground(new android.graphics.drawable.InsetDrawable(action.getBackground(),dp(4)));top.addView(action,bounds);}addView(top,new LayoutParams(-1,-2));
        boolean stacked=getResources().getConfiguration().fontScale>1.15f&&getResources().getConfiguration().screenWidthDp<=380;LinearLayout footer=new LinearLayout(context);footer.setOrientation(stacked?VERTICAL:HORIZONTAL);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(3),0,dp(3));TextView usage=label(traffic,12,colors.text,1);usage.setId(TRAFFIC_ID);usage.setTooltipText(traffic);footer.addView(usage,new LayoutParams(stacked?-1:0,-2,stacked?0:1));
        String updated=updating?"Обновляем…":sub.lastUpdated==0?"Не обновлялась":"Обн. "+new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(sub.lastUpdated));TextView time=label(updated,10,colors.muted,1);time.setId(TIME_ID);time.setPadding(stacked?0:dp(8),stacked?dp(2):0,0,0);time.setGravity(stacked?Gravity.START:Gravity.END);time.setContentDescription(updating?"Подписка обновляется":sub.lastUpdated==0?"Подписка ещё не обновлялась":"Последнее обновление: "+new SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(sub.lastUpdated)));time.setTooltipText(time.getContentDescription());footer.addView(time,new LayoutParams(-2,-2));LayoutParams bottom=new LayoutParams(-1,-2);bottom.setMargins(0,dp(8),0,0);addView(footer,bottom);
    }
    private int dp(int value){return Ui.dp(getContext(),value);}
    private TextView label(String value,int size,int color,int lines){TextView view=Ui.text(getContext(),value,size,color);view.setMaxLines(lines);view.setEllipsize(TextUtils.TruncateAt.END);return view;}
    static long used(Subscription sub){long up=Math.max(0,sub.uploaded),down=Math.max(0,sub.downloaded);return up>Long.MAX_VALUE-down?Long.MAX_VALUE:up+down;}
}
