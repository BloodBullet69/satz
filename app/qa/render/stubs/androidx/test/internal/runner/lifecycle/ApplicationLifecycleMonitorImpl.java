package androidx.test.internal.runner.lifecycle;
import androidx.test.runner.lifecycle.*;
import java.util.*;
public class ApplicationLifecycleMonitorImpl implements ApplicationLifecycleMonitor {
    private final List<ApplicationLifecycleCallback> callbacks=new ArrayList<>();
    public ApplicationLifecycleMonitorImpl(){}
    public synchronized void addLifecycleCallback(ApplicationLifecycleCallback callback){callbacks.add(callback);}
    public synchronized void removeLifecycleCallback(ApplicationLifecycleCallback callback){callbacks.remove(callback);}
    public void signalLifecycleChange(android.app.Application app,ApplicationStage stage){
        List<ApplicationLifecycleCallback> copy;synchronized(this){copy=new ArrayList<>(callbacks);}
        for(ApplicationLifecycleCallback c:copy)c.onApplicationLifecycleChanged(app,stage);
    }
}
