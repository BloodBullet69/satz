package androidx.test.platform.app;
public final class InstrumentationRegistry {
    private static volatile android.app.Instrumentation instrumentation;private static volatile android.os.Bundle arguments;
    private InstrumentationRegistry(){}
    public static android.app.Instrumentation getInstrumentation(){if(instrumentation==null)throw new IllegalStateException("No instrumentation registered");return instrumentation;}
    public static android.os.Bundle getArguments(){return arguments==null?new android.os.Bundle():new android.os.Bundle(arguments);}
    public static void registerInstance(android.app.Instrumentation instance,android.os.Bundle args){instrumentation=instance;arguments=args;}
}
