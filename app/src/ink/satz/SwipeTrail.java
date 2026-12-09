package ink.satz;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

/**
 * The trail of a swipe on the keyboard: a short tail that follows the finger and fades (the maintainer's choice of
 * 2026-12-08, docs/research/swipe-tippen.md). Every point lives FADE_MS; the tail is widest and strongest at the
 * finger and thins out toward its end. After the finger lifts, what is left fades out the same way.
 *
 * With the system's animations removed (still), nothing moves on its own: the whole way stays as an even line
 * while the finger is down and is gone when it lifts.
 *
 * The points are screen positions kept only while they are drawn; they are never stored or logged. Colour and
 * width come from the caller (the keyboard palette and sizes of Style).
 */
final class SwipeTrail {
    static final long FADE_MS = 300;
    /** Width at the tail's end as a share of the width at the finger, and the strongest opacity (0..255). */
    static final float THIN = .25f;
    static final int STRONG = 230;
    private static final int ROOM = 512;
    private final float[] x = new float[ROOM], y = new float[ROOM];
    private final long[] at = new long[ROOM];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Pieces replace what is under them inside the trail's own layer, so where two overlap the colour does not add up. */
    private static final PorterDuffXfermode REPLACE = new PorterDuffXfermode(PorterDuff.Mode.SRC);
    private int first, count;
    private boolean down, still;

    SwipeTrail() { paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); }

    /** A swipe begins: colour (opaque) and width at the finger in pixels; still when animations are switched off. */
    void start(int color, float width, boolean still) {
        first = count = 0; down = true; this.still = still;
        paint.setColor(color); paint.setStrokeWidth(width);
    }

    void add(float px, float py, long millis) {
        if (!down) return;
        if (count == ROOM) { first = (first + 1) % ROOM; count--; }      // a very long swipe loses its oldest points
        int i = (first + count++) % ROOM;
        x[i] = px; y[i] = py; at[i] = millis;
    }

    /** The finger lifted or the swipe was taken away. */
    void end() { down = false; if (still) count = 0; }

    /** Whether there is still something to draw at this time (the view keeps redrawing while true). */
    boolean alive(long now) {
        if (count == 0) return false;
        if (down) return true;
        if (now - at[(first + count - 1) % ROOM] < FADE_MS) return true;
        count = 0;                                                        // faded: the points are not kept
        return false;
    }

    void draw(Canvas canvas, long now) {
        if (count < 2) return;
        float width = paint.getStrokeWidth(); int color = paint.getColor();
        // Points older than the fade are gone for good.
        while (!still && count > 0 && now - at[first] >= FADE_MS) { first = (first + 1) % ROOM; count--; }
        if (count < 2) return;
        float left = x[first], right = left, top = y[first], bottom = top;
        for (int k = 1; k < count; k++) {
            int i = (first + k) % ROOM;
            left = Math.min(left, x[i]); right = Math.max(right, x[i]); top = Math.min(top, y[i]); bottom = Math.max(bottom, y[i]);
        }
        int layer = canvas.saveLayer(left - width, top - width, right + width, bottom + width, null);
        paint.setXfermode(REPLACE);
        for (int k = 1; k < count; k++) {                               // oldest first: the fresher piece wins an overlap
            int a = (first + k - 1) % ROOM, b = (first + k) % ROOM;
            float fresh = still ? 1 : Math.max(0, 1 - (now - at[b]) / (float) FADE_MS);
            paint.setStrokeWidth(width * (still ? THIN + (1 - THIN) / 2 : THIN + (1 - THIN) * fresh));
            paint.setAlpha(Math.round(STRONG * (still ? .6f : fresh * fresh)));
            canvas.drawLine(x[a], y[a], x[b], y[b], paint);
        }
        canvas.restoreToCount(layer);
        paint.setXfermode(null); paint.setStrokeWidth(width); paint.setColor(color);
    }
}
