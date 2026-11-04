package app.aster.vpn;
import android.os.*;
import java.util.concurrent.CopyOnWriteArraySet;

/** Process-local notifications, subscribed only while an activity is visible. */
final class UiSignals {
    private static final CopyOnWriteArraySet<Runnable> listeners=new CopyOnWriteArraySet<>();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final Runnable dispatch=()->{if(SettingsReset.inProgress)return;for(Runnable listener:listeners)listener.run();};
    static void add(Runnable listener){listeners.add(listener);}
    static void remove(Runnable listener){listeners.remove(listener);if(listeners.isEmpty())main.removeCallbacks(dispatch);}
    static synchronized void emit(){if(SettingsReset.inProgress||listeners.isEmpty())return;main.removeCallbacks(dispatch);main.post(dispatch);}
    static int listenerCount(){return listeners.size();}
}
