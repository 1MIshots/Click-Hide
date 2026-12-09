package app.aster.vpn;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ScrollView;

/**
 * Shared motion tokens. Every animation in the app uses these curves and durations so
 * screens feel like one product. Android scales or disables all of them through the
 * system "Animator duration scale" / "Remove animations" accessibility settings.
 */
final class Motion {
    private Motion(){}
    /** Material 3 emphasized decelerate: elements arriving on screen. */
    static final Interpolator ENTER=new PathInterpolator(0.05f,0.7f,0.1f,1f);
    /** Material 3 emphasized accelerate: elements leaving the screen. */
    static final Interpolator EXIT=new PathInterpolator(0.3f,0f,0.8f,0.15f);
    /** Material 3 standard: on-screen changes (colour, size, position). */
    static final Interpolator STANDARD=new PathInterpolator(0.2f,0f,0f,1f);
    static final long SHORT=150,MEDIUM=250,LONG=350;

    /** In-app "Less motion" preference; Android's own "Remove animations" is honoured as well. */
    static volatile boolean reduced;
    static boolean enabled(){return !reduced&&ValueAnimator.areAnimatorsEnabled();}

    /** Gentle press feedback: the view sinks to 97% and springs back. Does not touch click handling. */
    static <T extends View> T pressable(T view){return pressable(view,.97f);}
    static <T extends View> T pressable(T view,float scale){
        if(reduced)return view;
        StateListAnimator states=new StateListAnimator();
        states.addState(new int[]{android.R.attr.state_pressed,android.R.attr.state_enabled},scaleTo(view,scale,90,STANDARD));
        states.addState(new int[0],scaleTo(view,1f,260,new PathInterpolator(0.34f,1.45f,0.64f,1f)));
        view.setStateListAnimator(states);return view;
    }
    private static Animator scaleTo(View view,float scale,long duration,Interpolator curve){
        ObjectAnimator a=ObjectAnimator.ofPropertyValuesHolder(view,
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X,scale),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y,scale));
        a.setDuration(duration);a.setInterpolator(curve);return a;
    }

    /** Animates visibility changes inside the nearest scrolling content: expanding blocks grow, siblings slide. */
    static void reveal(View view,boolean show){
        int target=show?View.VISIBLE:View.GONE;if(view.getVisibility()==target)return;
        ViewGroup scene=scene(view);
        if(scene!=null&&view.isAttachedToWindow()&&enabled()){
            AutoTransition transition=new AutoTransition();transition.setOrdering(AutoTransition.ORDERING_TOGETHER);
            transition.setDuration(MEDIUM);transition.setInterpolator(STANDARD);
            TransitionManager.beginDelayedTransition(scene,transition);
        }
        view.setVisibility(target);
    }
    private static ViewGroup scene(View view){
        ViewParent parent=view.getParent();View child=view;
        while(parent instanceof ViewGroup){if(parent instanceof ScrollView)return child instanceof ViewGroup?(ViewGroup)child:(ViewGroup)parent;child=(View)parent;parent=parent.getParent();}
        return view.getParent() instanceof ViewGroup?(ViewGroup)view.getParent():null;
    }

    /** New content settles in: fades up from a few pixels lower. */
    static void enter(View view,long delay){
        if(!enabled()||view==null)return;
        view.animate().cancel();view.setAlpha(0f);view.setTranslationY(Ui.dp(view.getContext(),10));
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(LONG).setInterpolator(ENTER).withLayer().start();
    }

    /** Smoothly recolours the fill of a background built by Ui.shape or a ripple around it. */
    static void tint(View view,int from,int to){
        Drawable background=view.getBackground();
        if(background instanceof RippleDrawable&&((RippleDrawable)background).getNumberOfLayers()>0)background=((RippleDrawable)background).getDrawable(0);
        if(!(background instanceof GradientDrawable)||from==to||!enabled())return;
        GradientDrawable fill=(GradientDrawable)background.mutate();fill.setColor(from);
        ValueAnimator a=ValueAnimator.ofArgb(from,to);a.setDuration(MEDIUM);a.setInterpolator(STANDARD);a.addUpdateListener(v->fill.setColor((int)v.getAnimatedValue()));a.start();
    }

    /** A value that changed (ping result, status) pops in instead of jumping. */
    static void changed(View view){
        if(!enabled()||view==null||!view.isAttachedToWindow())return;
        view.animate().cancel();view.setAlpha(.2f);view.setTranslationY(-Ui.dp(view.getContext(),4));
        view.animate().alpha(1f).translationY(0f).setDuration(MEDIUM).setInterpolator(ENTER).start();
    }
}
