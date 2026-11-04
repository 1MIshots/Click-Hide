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
    private float downX,downY,start;private boolean dragging,vertical;private int open;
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
        ImageView icon=new ImageView(context);icon.setImageDrawable(new Ui.Glyph(glyph,Color.WHITE));button.addView(icon,new FrameLayout.LayoutParams(Ui.dp(context,27),Ui.dp(context,27),Gravity.CENTER));button.setOnClickListener(v->{Ui.feedback(v);run.run();});return button;
    }
    private void showActions(float offset){pingView.setVisibility(offset>0?VISIBLE:INVISIBLE);deleteView.setVisibility(offset<0?VISIBLE:INVISIBLE);}
    private void begin(MotionEvent e){row.animate().cancel();downX=e.getX();downY=e.getY();start=row.getTranslationX();showActions(start);dragging=false;vertical=false;}
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){begin(e);return false;}
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){float dx=e.getX()-downX,dy=e.getY()-downY;if(!dragging&&!vertical&&Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx))vertical=true;
            if(!vertical&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.3f){dragging=true;getParent().requestDisallowInterceptTouchEvent(true);return true;}}
        return dragging;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:begin(e);return true;
            case MotionEvent.ACTION_MOVE:float offset=Math.max(-width,Math.min(width,start+e.getX()-downX));showActions(offset);row.setTranslationX(offset);return true;
            case MotionEvent.ACTION_UP:float current=row.getTranslationX();reveal(Math.abs(current)>width*.45f?(current>0?1:-1):0);getParent().requestDisallowInterceptTouchEvent(false);dragging=false;return true;
            case MotionEvent.ACTION_CANCEL:reveal(open);getParent().requestDisallowInterceptTouchEvent(false);dragging=false;return true;
        }return super.onTouchEvent(e);
    }
    void reveal(boolean value){reveal(value?1:0);}
    private void reveal(int direction){open=direction;if(direction!=0)showActions(direction);row.animate().translationX(direction*width).setDuration(140).withEndAction(()->showActions(row.getTranslationX())).start();}
}
