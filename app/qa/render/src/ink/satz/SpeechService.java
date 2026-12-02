package ink.satz;
/** Render-only stand-in: the real service needs the sherpa-onnx classes, which the desktop render does not load. */
public final class SpeechService extends android.app.Service {
    @Override public android.os.IBinder onBind(android.content.Intent intent){return null;}
}
