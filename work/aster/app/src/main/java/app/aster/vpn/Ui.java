package app.aster.vpn;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Ui {
    static ClipData sensitiveClip(String label, String value) {
        ClipData clip = ClipData.newPlainText(label, value);
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        return clip;
    }
    static Context scaledContext(Context base){android.content.res.Configuration config=new android.content.res.Configuration(base.getResources().getConfiguration());config.fontScale*=AppSettings.load(base).textScale/100f;return base.createConfigurationContext(config);}
    static void feedback(View view){if(AppSettings.load(view.getContext()).haptics)view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);}

    static int dp(Context c,float value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable shape(Context c,int fill,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(c,radius));if(stroke!=0)d.setStroke(dp(c,1),stroke);return d;}
    static TextView text(Context c,String value,int size,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    static TextView action(Context c,String label,Appearance a,Runnable action){TextView t=text(c,label,15,a.bg);t.setGravity(Gravity.CENTER);t.setTypeface(null,Typeface.BOLD);t.setPadding(dp(c,12),dp(c,14),dp(c,12),dp(c,14));t.setMinHeight(dp(c,50));t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),shape(c,a.accent,24,0),null));t.setOnClickListener(v->{feedback(v);action.run();});return Motion.pressable(t);}
    static View tool(Context c,String glyph,String description,Appearance a,Runnable action){FrameLayout box=new FrameLayout(c);box.setContentDescription(description);box.setTooltipText(description);box.setFocusable(true);box.setClickable(true);box.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf((a.accent&0xffffff)|0x22000000),shape(c,a.field,22,0),null));ImageView icon=new ImageView(c);icon.setImageDrawable(new Glyph(glyph,a.text));FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(c,22),dp(c,22),Gravity.CENTER);box.addView(icon,p);box.setOnClickListener(v->{feedback(v);action.run();});box.setMinimumHeight(dp(c,44));box.setMinimumWidth(dp(c,44));return Motion.pressable(box,.92f);}
    static View qrButton(Context c,Appearance a,Runnable action){LinearLayout box=new LinearLayout(c);box.setGravity(Gravity.CENTER);box.setPadding(dp(c,10),0,dp(c,10),0);box.setContentDescription("Сканировать QR");box.setTooltipText("Сканировать QR-код подписки");box.setFocusable(true);box.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf((a.accent&0xffffff)|0x22000000),shape(c,a.field,12,a.border),null));ImageView icon=new ImageView(c);icon.setImageDrawable(new Glyph("scan",a.text));box.addView(icon,new LinearLayout.LayoutParams(dp(c,22),dp(c,22)));TextView label=text(c,"QR",12,a.text);label.setTypeface(null,Typeface.BOLD);label.setPadding(dp(c,6),0,0,0);box.addView(label);box.setOnClickListener(v->{feedback(v);action.run();});return Motion.pressable(box,.94f);}
    static final class Glyph extends Drawable {
        final String type;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int size;
        Glyph(String type,int color){this(type,color,-1);}
        Glyph(String type,int color,int size){this.type=type;this.size=size;p.setColor(color);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override public int getIntrinsicWidth(){return size;}
        @Override public int getIntrinsicHeight(){return size;}
        public void draw(Canvas canvas){canvas.save();canvas.translate(getBounds().left,getBounds().top);canvas.scale(getBounds().width()/24f,getBounds().height()/24f);p.setStyle(Paint.Style.STROKE);
            switch(type){case "trash":line(canvas,4,6,20,6);line(canvas,9,3,15,3);line(canvas,7,6,8,21);line(canvas,17,6,16,21);line(canvas,8,21,16,21);line(canvas,10,10,10.5f,17);line(canvas,14,10,13.5f,17);break;case "star":case "star-filled":{Path star=new Path();for(int i=0;i<10;i++){double angle=-Math.PI/2+i*Math.PI/5;float radius=i%2==0?9:4;float x=12+(float)Math.cos(angle)*radius,y=12+(float)Math.sin(angle)*radius;if(i==0)star.moveTo(x,y);else star.lineTo(x,y);}star.close();if(type.equals("star-filled"))p.setStyle(Paint.Style.FILL);canvas.drawPath(star,p);break;}case "power":canvas.drawArc(4,4,20,20,-45,270,false,p);line(canvas,12,3,12,12);break;case "add":line(canvas,12,5,12,19);line(canvas,5,12,19,12);break;case "back":line(canvas,15,5,8,12);line(canvas,8,12,15,19);break;
            case "scan":p.setStrokeWidth(1.5f);for(int[] xy:new int[][]{{3,3},{14,3},{3,14}}){canvas.drawRect(xy[0],xy[1],xy[0]+7,xy[1]+7,p);p.setStyle(Paint.Style.FILL);canvas.drawRect(xy[0]+2.5f,xy[1]+2.5f,xy[0]+4.5f,xy[1]+4.5f,p);p.setStyle(Paint.Style.STROKE);}p.setStyle(Paint.Style.FILL);for(int[] xy:new int[][]{{14,14},{18,14},{14,18},{18,18},{20,20}})canvas.drawRect(xy[0],xy[1],xy[0]+2,xy[1]+2,p);p.setStrokeWidth(1.8f);break;
            case "refresh":canvas.drawArc(5,5,19,19,35,285,false,p);line(canvas,19,5,19,10);line(canvas,14,10,19,10);break;
            case "ping":canvas.drawArc(4,5,20,21,180,180,false,p);line(canvas,12,14,17,8);canvas.drawCircle(12,14,1.3f,p);break;
            case "sort":line(canvas,4,6,20,6);line(canvas,4,12,16,12);line(canvas,4,18,12,18);break;
            case "external":line(canvas,14,4,20,4);line(canvas,20,4,20,10);line(canvas,20,4,10,14);line(canvas,10,5,5,5);line(canvas,5,5,5,20);line(canvas,5,20,19,20);line(canvas,19,20,19,14);break;
            case "chevron-down":line(canvas,5,9,12,16);line(canvas,12,16,19,9);break;
            case "more":p.setStyle(Paint.Style.FILL);for(int x:new int[]{5,12,19})canvas.drawCircle(x,12,1.5f,p);break;
            case "home":line(canvas,3,11,12,4);line(canvas,12,4,21,11);line(canvas,5,10,5,20);line(canvas,19,10,19,20);line(canvas,5,20,10,20);line(canvas,14,20,19,20);line(canvas,10,20,10,14);line(canvas,14,20,14,14);line(canvas,10,14,14,14);break;
            case "subscription":canvas.drawRoundRect(4,3,20,21,2,2,p);line(canvas,8,8,16,8);line(canvas,8,12,13,12);line(canvas,8,16,11,16);line(canvas,14,16,16,18);line(canvas,16,18,21,12);break;
            case "settings":canvas.drawCircle(12,12,6,p);canvas.drawCircle(12,12,2,p);for(int i=0;i<8;i++){double a=i*Math.PI/4;line(canvas,12+(float)Math.cos(a)*7,12+(float)Math.sin(a)*7,12+(float)Math.cos(a)*9,12+(float)Math.sin(a)*9);}break;
            case "paste":canvas.drawRoundRect(6,5,19,21,2,2,p);canvas.drawRoundRect(9,3,16,7,1,1,p);line(canvas,3,7,3,17);break;
            case "file":canvas.drawRoundRect(5,3,19,21,2,2,p);line(canvas,9,9,15,9);line(canvas,9,13,15,13);line(canvas,9,17,13,17);break;
            case "check":line(canvas,5,12,10,17);line(canvas,10,17,19,7);break;
            case "close":line(canvas,6,6,18,18);line(canvas,18,6,6,18);break;
            default:canvas.drawCircle(12,12,8,p);line(canvas,12,8,12,13);canvas.drawCircle(12,17,.3f,p);
            }canvas.restore();}
        private void line(Canvas c,float x,float y,float x2,float y2){c.drawLine(x,y,x2,y2,p);}public void setAlpha(int alpha){p.setAlpha(alpha);}public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
