package app.aster.vpn;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;

/** Theme-aware account sheet. Its view and listeners end with the owning activity. */
final class SubscriptionSheet {
    final Activity activity;
    final Appearance colors;
    final Dialog dialog;
    final LinearLayout content;
    private final LinearLayout header,footer;
    private final View owner;
    private final View.OnAttachStateChangeListener lifetime;

    SubscriptionSheet(Activity activity,Appearance colors,String title,String subtitle){
        this.activity=activity;this.colors=colors;owner=activity.getWindow().getDecorView();
        dialog=new Dialog(activity);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout frame=new LinearLayout(activity);frame.setOrientation(1);frame.setPadding(dp(12),dp(8),dp(12),dp(14));
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(1);panel.setPadding(dp(20),dp(18),dp(20),dp(20));panel.setBackground(Ui.shape(activity,colors.card,24,colors.border));frame.addView(panel,new LinearLayout.LayoutParams(-1,-2));
        header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels=new LinearLayout(activity);labels.setOrientation(1);TextView heading=label(title,21,colors.text);heading.setTypeface(null,Typeface.BOLD);labels.addView(heading);
        if(subtitle!=null&&!subtitle.isEmpty()){TextView help=label(subtitle,12,colors.muted);help.setPadding(0,dp(6),0,0);labels.addView(help);}
        header.addView(labels,new LinearLayout.LayoutParams(0,-2,1));View close=Ui.tool(activity,"close","Закрыть окно",colors,this::dismiss);LinearLayout.LayoutParams closeBounds=new LinearLayout.LayoutParams(dp(44),dp(44));closeBounds.setMargins(dp(12),0,0,0);header.addView(close,closeBounds);panel.addView(header);
        View divider=new View(activity);divider.setBackgroundColor(colors.border);LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));line.setMargins(0,dp(16),0,dp(16));panel.addView(divider,line);
        footer=new LinearLayout(activity);footer.setOrientation(1);LimitedScroll scroll=new LimitedScroll(activity);scroll.setFillViewport(false);scroll.setClipToPadding(false);content=new LinearLayout(activity);content.setOrientation(1);scroll.addView(content);panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));panel.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(frame);dialog.setCanceledOnTouchOutside(true);
        lifetime=new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){dismiss();}};
        dialog.setOnDismissListener(d->owner.removeOnAttachStateChangeListener(lifetime));
    }
    int dp(int n){return Ui.dp(activity,n);}
    TextView label(String value,int size,int color){return Ui.text(activity,value,size,color);}
    void gap(int height){content.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(height)));}
    TextView paragraph(String value){TextView text=label(value,13,colors.muted);text.setLineSpacing(dp(3),1);content.addView(text);gap(12);return text;}
    TextView button(String title,Runnable action){TextView button=Ui.action(activity,title,colors,action);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(12),0,0);content.addView(button,p);return button;}
    TextView primary(String title,Runnable action){TextView button=Ui.action(activity,title,colors,action);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(12),0,0);footer.addView(button,p);return button;}
    void preparing(){for(LinearLayout box:new LinearLayout[]{content,footer})for(int i=0;i<box.getChildCount();i++)box.getChildAt(i).setEnabled(false);for(int i=0;i<footer.getChildCount();i++)if(footer.getChildAt(i) instanceof TextView){((TextView)footer.getChildAt(i)).setText("Подготавливаем…");footer.getChildAt(i).setAlpha(.65f);}}
    LinearLayout surface(){LinearLayout box=new LinearLayout(activity);box.setOrientation(1);box.setPadding(dp(16),dp(14),dp(16),dp(14));box.setBackground(Ui.shape(activity,colors.field,18,colors.border));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,0,0,dp(12));content.addView(box,p);return box;}
    void pair(LinearLayout parent,String name,String value,boolean highlight){LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);TextView label=label(name,13,colors.muted);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));TextView detail=label(value,highlight?19:14,highlight?colors.accent:colors.text);detail.setGravity(Gravity.END);detail.setTypeface(null,Typeface.BOLD);row.addView(detail,new LinearLayout.LayoutParams(-2,-2));row.setPadding(0,dp(5),0,dp(5));parent.addView(row);}
    void show(){if(activity.isFinishing()||activity.isDestroyed())return;owner.addOnAttachStateChangeListener(lifetime);dialog.show();Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));window.setLayout(-1,-2);window.setGravity(Gravity.BOTTOM);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams p=window.getAttributes();p.dimAmount=.62f;window.setAttributes(p);window.setNavigationBarColor(colors.bg);}}
    void dismiss(){owner.removeOnAttachStateChangeListener(lifetime);if(dialog.isShowing())dialog.dismiss();}
    boolean showing(){return dialog.isShowing();}
    private final class LimitedScroll extends ScrollView{
        LimitedScroll(Context context){super(context);}
        @Override protected void onMeasure(int width,int height){footer.measure(width,View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));int max=Math.max(dp(80),(int)(getResources().getDisplayMetrics().heightPixels*.88f)-header.getMeasuredHeight()-footer.getMeasuredHeight()-dp(94));if(View.MeasureSpec.getMode(height)!=View.MeasureSpec.UNSPECIFIED)max=Math.min(max,View.MeasureSpec.getSize(height));super.onMeasure(width,View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));}
    }
}
