package androidx.test.internal.runner.lifecycle;
import android.app.Activity;
import androidx.test.runner.lifecycle.*;
import java.util.*;
public final class ActivityLifecycleMonitorImpl implements ActivityLifecycleMonitor {
    private final List<ActivityLifecycleCallback> callbacks=new ArrayList<>();
    private final Map<Activity,Stage> stages=new IdentityHashMap<>();
    public ActivityLifecycleMonitorImpl(){}
    public synchronized void addLifecycleCallback(ActivityLifecycleCallback callback){callbacks.add(callback);}
    public synchronized void removeLifecycleCallback(ActivityLifecycleCallback callback){callbacks.remove(callback);}
    public synchronized Stage getLifecycleStageOf(Activity activity){Stage s=stages.get(activity);if(s==null)throw new IllegalArgumentException("Unknown activity: "+activity);return s;}
    public synchronized Collection<Activity> getActivitiesInStage(Stage stage){List<Activity> out=new ArrayList<>();for(Map.Entry<Activity,Stage> e:stages.entrySet())if(e.getValue()==stage)out.add(e.getKey());return out;}
    public void signalLifecycleChange(Stage stage,Activity activity){
        List<ActivityLifecycleCallback> copy;
        synchronized(this){if(stage==Stage.DESTROYED)stages.remove(activity);else stages.put(activity,stage);copy=new ArrayList<>(callbacks);}
        for(ActivityLifecycleCallback c:copy)c.onActivityLifecycleChanged(activity,stage);
    }
}
