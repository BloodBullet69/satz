package androidx.test.internal.runner.intent;
import androidx.test.runner.intent.*;
import java.util.*;
public final class IntentMonitorImpl implements IntentMonitor {
    private final List<IntentCallback> callbacks=new ArrayList<>();
    public IntentMonitorImpl(){}
    public synchronized void addIntentCallback(IntentCallback callback){callbacks.add(callback);}
    public synchronized void removeIntentCallback(IntentCallback callback){callbacks.remove(callback);}
    public void signalIntent(android.content.Intent intent){List<IntentCallback> copy;synchronized(this){copy=new ArrayList<>(callbacks);}for(IntentCallback c:copy)c.onIntentSent(new android.content.Intent(intent));}
}
