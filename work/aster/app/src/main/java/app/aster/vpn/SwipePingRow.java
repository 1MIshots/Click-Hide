package app.aster.vpn;

import android.content.Context;
import android.graphics.Color;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;

/** Right reveals ping, left reveals local deletion; vertical scrolling remains native. */
final class SwipePingRow extends FrameLayout {
    private static final int PING_ACTION=0x07001115,DELETE_ACTION=0x07001117;
    private final View row,pingView,deleteView;private final int width,slop;private final Runnable ping,delete;
    private float downX,downY,start;private boolean dragging,vertical,armed;private int open;private VelocityTracker velocity;private android.animation.TimeAnimator spring;
    SwipePingRow(Context context,View content,Appearance colors,Runnable action,Runnable remove,String name){
        super(context);row=content;ping=action;delete=remove;width=Ui.dp(context,76);slop=ViewConfiguration.get(context).getScaledTouchSlop();setClipChildren(true);
        pingView=action(context,"ping","Пинг сервера: "+name,"Проверить пинг",0xff26b85c,()->{reveal(0);ping.run();});
        deleteView=action(context,"trash","Удалить сервер: "+name,"Удалить с устройства",0xffbd454c,()->{reveal(0);delete.run();});
        addView(pingView,new FrameLayout.LayoutParams(width,-1,Gravity.LEFT));addView(deleteView,new FrameLayout.LayoutParams(width,-1,Gravity.RIGHT));addView(row,new FrameLayout.LayoutParams(-1,-2));
        row.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.addAction(new AccessibilityNodeInfo.AccessibilityAction(PING_ACTION,"Проверить пинг сервера"));info.addAction(new AccessibilityNodeInfo.AccessibilityAction(DELETE_ACTION,"Удалить сервер с устройства"));}
            @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle args){if(action==PING_ACTION){ping.run();return true;}if(action==DELETE_ACTION){delete.run();return true;}return super.performAccessibilityAction(host,action,args);}
        });
    }
    private View action(Context context,String glyph,String description,String tooltip,int color,Runnable run){
        FrameLayout button=new FrameLayout(context);button.setVisibility(INVISIBLE);button.setBackgroundColor(color);button.setContentDescription(description);button.setTooltipText(tooltip);button.setFocusable(true);button.setClickable(true);
        ImageView icon=new ImageView(context);icon.setTag("swipe-icon");icon.setImageDrawable(new Ui.Glyph(glyph,Color.WHITE));button.addView(icon,new FrameLayout.LayoutParams(Ui.dp(context,27),Ui.dp(context,27),Gravity.CENTER));button.setOnClickListener(v->{Ui.feedback(v);run.run();});return button;
    }
    private void showActions(float offset){pingView.setVisibility(offset>0?VISIBLE:INVISIBLE);deleteView.setVisibility(offset<0?VISIBLE:INVISIBLE);}
    /** The tray icon grows and brightens with the finger, so the action feels attached to the key. */
    private void follow(float offset){row.setTranslationX(offset);float progress=Math.min(1f,Math.abs(offset)/width);View tray=offset>=0?pingView:deleteView;View icon=tray.findViewWithTag("swipe-icon");if(icon!=null){float scale=.55f+.45f*Motion.ENTER.getInterpolation(progress);icon.setScaleX(scale);icon.setScaleY(scale);icon.setAlpha(Math.min(1f,progress*1.4f));}
        boolean beyond=Math.abs(offset)>width*.45f;if(dragging&&beyond!=armed){armed=beyond;if(beyond&&AppSettings.load(getContext()).haptics)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}}
    /** Past the tray the key keeps moving, but with growing resistance instead of a hard stop. */
    private float resist(float raw){float limit=width;if(Math.abs(raw)<=limit)return raw;float excess=Math.abs(raw)-limit;return Math.signum(raw)*(limit+excess/(1f+excess/(limit*.35f))*.45f);}
    private void stopSpring(){if(spring!=null){spring.cancel();spring=null;}}
    private void begin(MotionEvent e){stopSpring();row.animate().cancel();downX=e.getX();downY=e.getY();start=row.getTranslationX();showActions(start);dragging=false;vertical=false;armed=Math.abs(start)>width*.45f;if(velocity!=null)velocity.recycle();velocity=VelocityTracker.obtain();velocity.addMovement(e);}
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){begin(e);return false;}
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){if(velocity!=null)velocity.addMovement(e);float dx=e.getX()-downX,dy=e.getY()-downY;if(!dragging&&!vertical&&Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx))vertical=true;
            if(!vertical&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.3f){dragging=true;getParent().requestDisallowInterceptTouchEvent(true);return true;}}
        return dragging;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:begin(e);return true;
            case MotionEvent.ACTION_MOVE:if(velocity!=null)velocity.addMovement(e);float offset=resist(start+e.getX()-downX);showActions(offset);follow(offset);return true;
            case MotionEvent.ACTION_UP:{float current=row.getTranslationX(),speed=0;if(velocity!=null){velocity.addMovement(e);velocity.computeCurrentVelocity(1000);speed=velocity.getXVelocity();}
                float fling=Ui.dp(getContext(),650);int target=Math.abs(speed)>fling?(Math.signum(speed)==Math.signum(current)||current==0?(speed>0?1:-1):0):Math.abs(current)>width*.45f?(current>0?1:-1):0;
                release(target,speed);getParent().requestDisallowInterceptTouchEvent(false);dragging=false;return true;}
            case MotionEvent.ACTION_CANCEL:release(open,0);getParent().requestDisallowInterceptTouchEvent(false);dragging=false;return true;
        }return super.onTouchEvent(e);
    }
    @Override protected void onDetachedFromWindow(){stopSpring();if(velocity!=null){velocity.recycle();velocity=null;}super.onDetachedFromWindow();}
    void reveal(boolean value){reveal(value?1:0);}
    private void reveal(int direction){release(direction,0);}
    /** Settles the key with a lightly damped spring that continues the finger's speed. */
    private void release(int direction,float speed){
        open=direction;if(direction!=0)showActions(direction);if(velocity!=null){velocity.recycle();velocity=null;}stopSpring();
        final float target=direction*width,from=row.getTranslationX();
        if(!Motion.enabled()||from==target){follow(target);showActions(target);return;}
        final double stiffness=700,damping=.82,omega=Math.sqrt(stiffness),decay=damping*omega,omegaD=omega*Math.sqrt(1-damping*damping);
        final double x0=from-target,v0=speed;final float rest=Ui.dp(getContext(),.5f);
        android.animation.TimeAnimator animator=new android.animation.TimeAnimator();spring=animator;
        animator.setTimeListener((a,total,delta)->{double t=total/1000.0,envelope=Math.exp(-decay*t),cos=Math.cos(omegaD*t),sin=Math.sin(omegaD*t),b=(v0+decay*x0)/omegaD;
            double x=envelope*(x0*cos+b*sin),v=envelope*((b*omegaD-decay*x0)*cos-(x0*omegaD+decay*b)*sin);
            if((Math.abs(x)<rest&&Math.abs(v)<rest*20)||t>.6){a.cancel();if(spring==a)spring=null;follow(target);showActions(target);return;}
            follow((float)(x+target));});
        animator.start();
    }
}
