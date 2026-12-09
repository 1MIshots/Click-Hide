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
    /** Corner style chosen in Appearance: 0.6 strict, 1 regular, 1.4 round. Pills stay pills because radii are clamped to half the height. */
    static volatile float RADIUS=1f;
    static float corner(Context c,float radius){return dp(c,radius*RADIUS);}
    static GradientDrawable shape(Context c,int fill,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(corner(c,radius));if(stroke!=0)d.setStroke(dp(c,1),stroke);return d;}
    static TextView text(Context c,String value,int size,int color){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    static TextView action(Context c,String label,Appearance a,Runnable action){TextView t=text(c,label,15,a.bg);t.setGravity(Gravity.CENTER);t.setTypeface(null,Typeface.BOLD);t.setPadding(dp(c,12),dp(c,14),dp(c,12),dp(c,14));t.setMinHeight(dp(c,50));t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),shape(c,a.accent,24,0),null));t.setOnClickListener(v->{feedback(v);action.run();});return Motion.pressable(t);}
    static View tool(Context c,String glyph,String description,Appearance a,Runnable action){FrameLayout box=new FrameLayout(c);box.setContentDescription(description);box.setTooltipText(description);box.setFocusable(true);box.setClickable(true);GradientDrawable round=new GradientDrawable();round.setShape(GradientDrawable.OVAL);round.setColor(a.field);box.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf((a.accent&0xffffff)|0x22000000),round,null));ImageView icon=new ImageView(c);icon.setImageDrawable(new Glyph(glyph,a.text));FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(c,22),dp(c,22),Gravity.CENTER);box.addView(icon,p);box.setOnClickListener(v->{feedback(v);action.run();});box.setMinimumHeight(dp(c,44));box.setMinimumWidth(dp(c,44));return Motion.pressable(box,.92f);}
    static View qrButton(Context c,Appearance a,Runnable action){LinearLayout box=new LinearLayout(c);box.setGravity(Gravity.CENTER);box.setPadding(dp(c,14),0,dp(c,16),0);box.setContentDescription("Сканировать QR");box.setTooltipText("Сканировать QR-код подписки");box.setFocusable(true);box.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf((a.accent&0xffffff)|0x22000000),shape(c,a.field,22,0),null));ImageView icon=new ImageView(c);icon.setImageDrawable(new Glyph("scan",a.text));box.addView(icon,new LinearLayout.LayoutParams(dp(c,22),dp(c,22)));TextView label=text(c,"QR",12,a.text);label.setTypeface(null,Typeface.BOLD);label.setPadding(dp(c,6),0,0,0);box.addView(label);box.setOnClickListener(v->{feedback(v);action.run();});return Motion.pressable(box,.94f);}
    /** Pill switch: accent track when on, quiet track when off, round white knob with even margins on every side. */
    static void switchStyle(Switch toggle,int accent,int muted,int border){
        Context c=toggle.getContext();StateListDrawable track=new StateListDrawable();track.setEnterFadeDuration(160);track.setExitFadeDuration(160);
        GradientDrawable on=new GradientDrawable();on.setColor(accent);on.setCornerRadius(dp(c,14));on.setSize(dp(c,52),dp(c,28));
        GradientDrawable off=new GradientDrawable();off.setColor(Appearance.mix(border,muted,.45f));off.setCornerRadius(dp(c,14));off.setSize(dp(c,52),dp(c,28));
        track.addState(new int[]{android.R.attr.state_checked},on);track.addState(new int[]{},off);
        toggle.setThumbTintList(null);toggle.setTrackTintList(null);toggle.setTrackDrawable(track);toggle.setThumbDrawable(new Knob(dp(c,26),dp(c,28),dp(c,10)));toggle.setSwitchMinWidth(dp(c,52));toggle.setSwitchPadding(dp(c,12));toggle.setShowText(false);
    }
    /** Round knob centred in its slot, so the gap to the track edge is the same above, below and at the ends. */
    static final class Knob extends Drawable{private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),edge=new Paint(Paint.ANTI_ALIAS_FLAG);private final int w,h;private final float r;
        Knob(int w,int h,float r){this.w=w;this.h=h;this.r=r;fill.setColor(Color.WHITE);edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(Math.max(1,r/10));edge.setColor(0x1a000000);}
        @Override public int getIntrinsicWidth(){return w;}@Override public int getIntrinsicHeight(){return h;}
        public void draw(Canvas canvas){Rect b=getBounds();canvas.drawCircle(b.exactCenterX(),b.exactCenterY(),r,fill);canvas.drawCircle(b.exactCenterX(),b.exactCenterY(),r,edge);}
        public void setAlpha(int alpha){fill.setAlpha(alpha);}public void setColorFilter(ColorFilter filter){fill.setColorFilter(filter);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}}

    /** Filled rounded input: soft field colour, accent outline only while focused. */
    static void inputStyle(EditText edit,Appearance a){
        Context c=edit.getContext();int radius=12;StateListDrawable box=new StateListDrawable();box.setEnterFadeDuration(120);box.setExitFadeDuration(120);
        GradientDrawable focused=shape(c,a.field,radius,0);focused.setStroke(Math.max(2,dp(c,1.5f)),a.accent);GradientDrawable rest=shape(c,a.field,radius,0);rest.setStroke(dp(c,1),a.border);
        box.addState(new int[]{android.R.attr.state_focused},focused);box.addState(new int[]{},rest);
        int top=edit.getPaddingTop(),bottom=edit.getPaddingBottom();edit.setBackground(box);edit.setPadding(dp(c,12),Math.max(top,dp(c,8)),dp(c,12),Math.max(bottom,dp(c,8)));edit.setHintTextColor((a.muted&0x00ffffff)|0xa0000000);STYLED.add(edit);
    }

    /**
     * Gives every standard control the app's own look: switches, check boxes, sliders, inputs and scroll edges.
     * Forms on full screens get filled inputs; dialogs keep a slim accent underline so their edges stay clean.
     */
    static void polish(View root,Appearance a,boolean filledInputs){
        if(root instanceof Switch){Switch s=(Switch)root;if(!(s.getThumbDrawable() instanceof Knob))switchStyle(s,a.accent,a.muted,a.border);}
        else if(root instanceof CompoundButton)((CompoundButton)root).setButtonTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{a.accent,a.muted}));
        else if(root instanceof SeekBar){SeekBar bar=(SeekBar)root;bar.setProgressTintList(android.content.res.ColorStateList.valueOf(a.accent));bar.setThumbTintList(android.content.res.ColorStateList.valueOf(a.accent));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(a.border));}
        else if(root instanceof EditText){EditText edit=(EditText)root;if(!STYLED.contains(edit)&&!(edit.getBackground() instanceof GradientDrawable)){if(filledInputs)inputStyle(edit,a);else{edit.setBackgroundTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{}},new int[]{a.accent,a.border}));edit.setHintTextColor((a.muted&0x00ffffff)|0xa0000000);STYLED.add(edit);}}
            if(android.os.Build.VERSION.SDK_INT>=29){edit.setTextCursorDrawable(cursor(edit.getContext(),a.accent));}}
        if(root instanceof ScrollView||root instanceof HorizontalScrollView||root instanceof ListView){root.setVerticalScrollBarEnabled(false);root.setHorizontalScrollBarEnabled(false);root.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);}
        if(root instanceof ViewGroup&&!(root instanceof Spinner)){ViewGroup g=(ViewGroup)root;for(int i=0;i<g.getChildCount();i++)polish(g.getChildAt(i),a,filledInputs);}
    }
    private static Drawable cursor(Context c,int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setSize(dp(c,2),dp(c,20));d.setCornerRadius(dp(c,1));return d;}
    private static final java.util.Set<View> STYLED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * One outline icon family for the whole app: 24-unit grid, 1.9 stroke, round caps and joins.
     * Every icon is drawn from paths, so nothing depends on font glyphs or emoji that render
     * differently between phones.
     */
    static final class Glyph extends Drawable {
        final String type;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int size;private final Path path=new Path();
        static final float STROKE=1.9f;private boolean flipped;
        /** Points a chevron the other way, for expanded sections. */
        void flip(boolean value){flipped=value;invalidateSelf();}
        Glyph(String type,int color){this(type,color,-1);}
        Glyph(String type,int color,int size){this.type=type;this.size=size;p.setColor(color);p.setStrokeWidth(STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override public int getIntrinsicWidth(){return size;}
        @Override public int getIntrinsicHeight(){return size;}
        public void draw(Canvas canvas){canvas.save();canvas.translate(getBounds().left,getBounds().top);canvas.scale(getBounds().width()/24f,getBounds().height()/24f);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(STROKE);path.reset();
            switch(type){
            case "trash":line(canvas,4,7,20,7);path.moveTo(9,7);path.lineTo(9.5f,4.5f);path.lineTo(14.5f,4.5f);path.lineTo(15,7);path.moveTo(6.5f,7);path.lineTo(7.4f,19.2f);path.quadTo(7.5f,20.5f,8.8f,20.5f);path.lineTo(15.2f,20.5f);path.quadTo(16.5f,20.5f,16.6f,19.2f);path.lineTo(17.5f,7);canvas.drawPath(path,p);line(canvas,10.2f,11,10.4f,16.5f);line(canvas,13.8f,11,13.6f,16.5f);break;
            case "star":case "star-filled":{for(int i=0;i<10;i++){double angle=-Math.PI/2+i*Math.PI/5;float radius=i%2==0?9:4.2f;float x=12+(float)Math.cos(angle)*radius,y=12.6f+(float)Math.sin(angle)*radius;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();if(type.equals("star-filled"))p.setStyle(Paint.Style.FILL_AND_STROKE);canvas.drawPath(path,p);break;}
            case "power":canvas.drawArc(4.5f,5,19.5f,20,-50,280,false,p);line(canvas,12,3.5f,12,11.5f);break;
            case "add":line(canvas,12,5,12,19);line(canvas,5,12,19,12);break;
            case "back":poly(canvas,false,15,5,8,12,15,19);break;
            case "chevron-right":poly(canvas,false,9,5,16,12,9,19);break;
            case "chevron-down":if(flipped)poly(canvas,false,6,15,12,9,18,15);else poly(canvas,false,6,9,12,15,18,9);break;
            case "scan":for(float[] xy:new float[][]{{3.5f,3.5f},{13.5f,3.5f},{3.5f,13.5f}}){canvas.drawRoundRect(xy[0],xy[1],xy[0]+7,xy[1]+7,1.8f,1.8f,p);p.setStyle(Paint.Style.FILL);canvas.drawRoundRect(xy[0]+2.4f,xy[1]+2.4f,xy[0]+4.6f,xy[1]+4.6f,.6f,.6f,p);p.setStyle(Paint.Style.STROKE);}p.setStyle(Paint.Style.FILL);for(float[] xy:new float[][]{{13.5f,13.5f},{17.5f,13.5f},{13.5f,17.5f},{17.5f,17.5f}})canvas.drawRoundRect(xy[0],xy[1],xy[0]+3,xy[1]+3,.7f,.7f,p);break;
            case "refresh":canvas.drawArc(4.5f,4.5f,19.5f,19.5f,30,300,false,p);poly(canvas,false,19.9f,5.1f,18.9f,8.9f,15.1f,7.9f);break;
            case "ping":canvas.drawArc(3.5f,5,20.5f,22,200,140,false,p);line(canvas,12,15,16.2f,10.2f);p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,15,1.6f,p);break;
            case "sort":line(canvas,4,7,20,7);line(canvas,7,12,17,12);line(canvas,10,17,14,17);break;
            case "external":path.moveTo(11,5);path.lineTo(7,5);path.quadTo(4.5f,5,4.5f,7.5f);path.lineTo(4.5f,17);path.quadTo(4.5f,19.5f,7,19.5f);path.lineTo(16.5f,19.5f);path.quadTo(19,19.5f,19,17);path.lineTo(19,13);canvas.drawPath(path,p);poly(canvas,false,14,4.5f,19.5f,4.5f,19.5f,10);line(canvas,19.5f,4.5f,11.5f,12.5f);break;
            case "more":p.setStyle(Paint.Style.FILL);for(int x:new int[]{5,12,19})canvas.drawCircle(x,12,1.7f,p);break;
            case "home":path.moveTo(3.5f,10.5f);path.lineTo(12,3.8f);path.lineTo(20.5f,10.5f);path.moveTo(5.5f,9.2f);path.lineTo(5.5f,18.5f);path.quadTo(5.5f,20.5f,7.5f,20.5f);path.lineTo(16.5f,20.5f);path.quadTo(18.5f,20.5f,18.5f,18.5f);path.lineTo(18.5f,9.2f);path.moveTo(9.8f,20.5f);path.lineTo(9.8f,15);path.quadTo(9.8f,14,10.8f,14);path.lineTo(13.2f,14);path.quadTo(14.2f,14,14.2f,15);path.lineTo(14.2f,20.5f);canvas.drawPath(path,p);break;
            case "subscription":canvas.drawRoundRect(4.5f,3.5f,19.5f,20.5f,2.5f,2.5f,p);line(canvas,8.5f,8.5f,15.5f,8.5f);line(canvas,8.5f,12.5f,15.5f,12.5f);line(canvas,8.5f,16.5f,12.5f,16.5f);break;
            case "settings":{for(int i=0;i<8;i++){double a=Math.toRadians(i*45);float[] r={7.4f,9.6f,9.6f,7.4f};double[] d={-17,-8.5,8.5,17};for(int k=0;k<4;k++){double t=a+Math.toRadians(d[k]);float x=12+(float)Math.cos(t)*r[k],y=12+(float)Math.sin(t)*r[k];if(i==0&&k==0)path.moveTo(x,y);else path.lineTo(x,y);}}path.close();canvas.drawPath(path,p);canvas.drawCircle(12,12,3,p);break;}
            case "paste":canvas.drawRoundRect(5.5f,5,18.5f,21,2.5f,2.5f,p);canvas.drawRoundRect(9,3,15,6.5f,1.4f,1.4f,p);break;
            case "file":path.moveTo(14,3.5f);path.lineTo(7,3.5f);path.quadTo(5,3.5f,5,5.5f);path.lineTo(5,18.5f);path.quadTo(5,20.5f,7,20.5f);path.lineTo(17,20.5f);path.quadTo(19,20.5f,19,18.5f);path.lineTo(19,8.5f);path.close();canvas.drawPath(path,p);poly(canvas,false,14,3.5f,14,8.5f,19,8.5f);break;
            case "check":poly(canvas,false,5,12.5f,10,17.5f,19,7.5f);break;
            case "close":line(canvas,6.5f,6.5f,17.5f,17.5f);line(canvas,17.5f,6.5f,6.5f,17.5f);break;
            case "palette":path.moveTo(12,3.5f);path.cubicTo(7,3.5f,3.5f,7.3f,3.5f,12);path.cubicTo(3.5f,16.7f,7.3f,20.5f,12,20.5f);path.cubicTo(13.4f,20.5f,14,19.6f,13.6f,18.4f);path.cubicTo(13.1f,17,14,15.5f,15.6f,15.5f);path.lineTo(17,15.5f);path.cubicTo(19,15.5f,20.5f,14,20.5f,12);path.cubicTo(20.5f,7.3f,16.7f,3.5f,12,3.5f);canvas.drawPath(path,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(8,11,1.3f,p);canvas.drawCircle(11.5f,7.6f,1.3f,p);canvas.drawCircle(15.6f,9.2f,1.3f,p);break;
            case "bolt":poly(canvas,true,13.5f,3,5,13.5f,11.5f,13.5f,10.5f,21,19,10.5f,12.5f,10.5f);break;
            case "shield":path.moveTo(12,3.2f);path.lineTo(19,6);path.lineTo(19,11.2f);path.cubicTo(19,15.6f,16.1f,19.1f,12,20.8f);path.cubicTo(7.9f,19.1f,5,15.6f,5,11.2f);path.lineTo(5,6);path.close();canvas.drawPath(path,p);break;
            case "moon":{Path cut=new Path();path.addCircle(11.2f,12.8f,8,Path.Direction.CW);cut.addCircle(16.8f,7.4f,6.4f,Path.Direction.CW);path.op(cut,Path.Op.DIFFERENCE);canvas.drawPath(path,p);break;}
            case "grid":for(float[] xy:new float[][]{{4,4},{13.5f,4},{4,13.5f},{13.5f,13.5f}})canvas.drawRoundRect(xy[0],xy[1],xy[0]+6.5f,xy[1]+6.5f,2,2,p);break;
            case "sliders":line(canvas,4,7.5f,7,7.5f);line(canvas,11,7.5f,20,7.5f);canvas.drawCircle(9,7.5f,2,p);line(canvas,4,16.5f,13,16.5f);line(canvas,17,16.5f,20,16.5f);canvas.drawCircle(15,16.5f,2,p);break;
            case "tile":canvas.drawRoundRect(3,6.5f,21,17.5f,5.5f,5.5f,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(15.5f,12,2.8f,p);break;
            case "info":canvas.drawCircle(12,12,8.5f,p);line(canvas,12,11,12,16.2f);p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,7.9f,1.2f,p);break;
            case "download":line(canvas,12,4,12,14.5f);poly(canvas,false,7.5f,10,12,14.5f,16.5f,10);line(canvas,5,19.5f,19,19.5f);break;
            case "upload":line(canvas,12,14.5f,12,4);poly(canvas,false,7.5f,8.5f,12,4,16.5f,8.5f);path.moveTo(5,14);path.lineTo(5,17.5f);path.quadTo(5,19.5f,7,19.5f);path.lineTo(17,19.5f);path.quadTo(19,19.5f,19,17.5f);path.lineTo(19,14);canvas.drawPath(path,p);break;
            case "mail":canvas.drawRoundRect(3.5f,5.5f,20.5f,18.5f,2.5f,2.5f,p);poly(canvas,false,4,7,12,12.8f,20,7);break;
            case "link":canvas.save();canvas.rotate(-45,12,12);path.moveTo(10.5f,8.5f);path.lineTo(6.5f,8.5f);path.arcTo(3,8.5f,10,15.5f,270,-180,false);path.lineTo(10.5f,15.5f);path.moveTo(13.5f,8.5f);path.lineTo(17.5f,8.5f);path.arcTo(14,8.5f,21,15.5f,270,180,false);path.lineTo(13.5f,15.5f);canvas.drawPath(path,p);line(canvas,8.5f,12,15.5f,12);canvas.restore();break;
            case "code":poly(canvas,false,8.5f,7,3.5f,12,8.5f,17);poly(canvas,false,15.5f,7,20.5f,12,15.5f,17);break;
            case "list":canvas.drawRoundRect(4.5f,3.5f,19.5f,20.5f,2.5f,2.5f,p);line(canvas,8.5f,8.5f,15.5f,8.5f);line(canvas,8.5f,12,15.5f,12);line(canvas,8.5f,15.5f,12.5f,15.5f);break;
            case "radio":canvas.drawCircle(12,12,8,p);break;
            case "radio-on":canvas.drawCircle(12,12,8,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,12,4.2f,p);break;
            default:canvas.drawCircle(12,12,8.5f,p);line(canvas,12,7.8f,12,13);p.setStyle(Paint.Style.FILL);canvas.drawCircle(12,16.4f,1.2f,p);
            }canvas.restore();}
        private void line(Canvas c,float x,float y,float x2,float y2){c.drawLine(x,y,x2,y2,p);}
        private void poly(Canvas c,boolean closed,float... xy){path.reset();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);if(closed)path.close();c.drawPath(path,p);path.reset();}
        public void setAlpha(int alpha){p.setAlpha(alpha);}public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
