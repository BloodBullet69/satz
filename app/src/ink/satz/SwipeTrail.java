package ink.satz;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

/**
 * The trail of a swipe on the keyboard. The maintainer chose a fading tail on 2026-12-08 (docs/research/swipe-tippen.md)
 * and on 2026-12-10 five forms to choose from with four settings (docs/design/DECISIONS.md, page "Wischspur" under
 * Design):
 * <ul>
 * <li>Tail (Schweif, the default and the form before): a short tail in the accent, widest and strongest at the finger.
 * <li>Thread (Faden): a fine line in the letter colour with a soft point of light under the finger.
 * <li>Pixels (Pixel): the way falls into fine square pixels with a soft edge, as the dictation strip draws its wave.
 * <li>Ink (Tinte): a line whose width follows the pace, wide where the finger is slow and thin where it is fast.
 * <li>Keys (Tastenleuchten): no line; the keys passed light up and fade, a small accent point follows the finger.
 * </ul>
 * Strength scales the opacity, length how long a point stays, width the line (or pixel and point); the colour is the
 * form's own, the accent, the letter colour or the hint grey of the design.
 *
 * With the system's animations removed (still), nothing moves on its own: the whole way stays as an even mark while
 * the finger is down and is gone when it lifts.
 *
 * The points are screen positions kept only while they are drawn; they are never stored or logged. Colours come
 * from the keyboard design, sizes from the caller in pixels per dp.
 */
final class SwipeTrail {
    /** The forms; their names are the stored values of PREF_STYLE. */
    enum Kind {
        TAIL("schweif", 300), THREAD("faden", 520), PIXELS("pixel", 460), INK("tinte", 420), KEYS("tasten", 600), OFF("aus", 0);
        final String id; final long fade;
        Kind(String id, long fade) { this.id = id; this.fade = fade; }
        static Kind of(String id) { for (Kind k : values()) if (k.id.equals(id)) return k; return TAIL; }
    }
    /** Colour choices; OWN is each form's own (accent for the tail, letter colour for the others). */
    enum Tint {
        OWN("eigen"), ACCENT("akzent"), TEXT("schrift"), GREY("grau");
        final String id;
        Tint(String id) { this.id = id; }
        static Tint of(String id) { for (Tint t : values()) if (t.id.equals(id)) return t; return OWN; }
    }
    static final String PREF_STYLE = "swipeTrailStyle", PREF_STRENGTH = "swipeTrailStrength", PREF_LENGTH = "swipeTrailLength",
        PREF_WIDTH = "swipeTrailWidth", PREF_TINT = "swipeTrailColor";
    /** The stops of the three steppers in percent; the middle one (index NORMAL) is the form as designed. */
    static final int[] STRENGTH = {40, 70, 100, 125, 150}, LENGTH = {50, 75, 100, 175, 300}, WIDTH = {50, 75, 100, 140, 200};
    static final int NORMAL = 2;

    /** What the settings ask for. The switch of 08.12.2026 ("swipeTrail") still counts while no form is chosen. */
    static final class Setup {
        final Kind kind; final float strength, length, width; final Tint tint;
        Setup(Kind kind, float strength, float length, float width, Tint tint) { this.kind = kind; this.strength = strength; this.length = length; this.width = width; this.tint = tint; }
        static Setup of(SharedPreferences p) {
            Kind k = p.contains(PREF_STYLE) ? Kind.of(p.getString(PREF_STYLE, "")) : p.getBoolean("swipeTrail", true) ? Kind.TAIL : Kind.OFF;
            return new Setup(k, STRENGTH[stop(p, PREF_STRENGTH)] / 100f, LENGTH[stop(p, PREF_LENGTH)] / 100f, WIDTH[stop(p, PREF_WIDTH)] / 100f, Tint.of(p.getString(PREF_TINT, "")));
        }
        static int stop(SharedPreferences p, String key) { return Math.max(0, Math.min(STRENGTH.length - 1, p.getInt(key, NORMAL))); }
        static final Setup DEFAULT = new Setup(Kind.TAIL, 1, 1, 1, Tint.OWN);
    }

    /** Fade of the default tail; a point of another form or length lives fade(). */
    static final long FADE_MS = Kind.TAIL.fade;
    /** Width at the tail's end as a share of the width at the finger, and the strongest opacity (0..255). */
    static final float THIN = .25f;
    static final int STRONG = 230;
    private static final int ROOM = 512;
    private final float[] x = new float[ROOM], y = new float[ROOM], ink = new float[ROOM];
    private final long[] at = new long[ROOM];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Pieces replace what is under them inside the trail's own layer, so where two overlap the colour does not add up. */
    private static final PorterDuffXfermode REPLACE = new PorterDuffXfermode(PorterDuff.Mode.SRC);
    private int first, count;
    private boolean down, still;
    private Setup setup = Setup.DEFAULT;
    private int color, accent;
    /** Pixels per dp. */
    private float unit = 1;
    private long fade = FADE_MS;
    /** Keys: the letter keys' centres and size on the screen, and when the finger last passed each (0: not yet). */
    private float[] keyX, keyY; private float keyW, keyH; private long[] lit;
    /** Pixels: cells of this swipe, the latest time and weight each was touched (open addressing, cleared each draw). */
    private final long[] cellKey = new long[2048], cellAt = new long[2048]; private final float[] cellWeight = new float[2048];
    private int cellGen; private final int[] cellSeen = new int[2048];

    SwipeTrail() { paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); fill.setStyle(Paint.Style.FILL); }

    /** The tail as before: colour (opaque) and width at the finger in pixels (the render sheets of 08.12.2026). */
    void start(int color, float width, boolean still) { start(Setup.DEFAULT, color, color, color, width / 8f, still, null); }

    /**
     * A swipe begins. accent, text and grey are the design's accent, letter and hint colours; unit is pixels per dp;
     * keys the letter keys in the same frame of pixels as the points (needed by KEYS only, may be null).
     */
    void start(Setup setup, int accent, int text, int grey, float unit, boolean still, SwipeKeys keys) {
        first = count = 0; down = true; this.still = still; this.setup = setup; this.unit = unit; this.accent = accent;
        Tint tint = setup.tint;
        color = tint == Tint.ACCENT ? accent : tint == Tint.TEXT ? text : tint == Tint.GREY ? grey : setup.kind == Kind.TAIL ? accent : text;
        fade = Math.max(1, Math.round(setup.kind.fade * setup.length));
        paint.setColor(color); paint.setStrokeWidth(8 * unit * setup.width);
        keyX = null; lit = null;
        if (setup.kind == Kind.KEYS && keys != null) {
            int n = keys.layout.length(); keyX = new float[n]; keyY = new float[n]; lit = new long[n];
            for (int i = 0; i < n; i++) { keyX[i] = keys.x(keys.cu[i]); keyY[i] = keys.y(keys.cv[i]); }
            keyW = keys.x(1) - keys.x(0); keyH = keys.y(1) - keys.y(0);
        }
    }

    /** How long a point stays after it was drawn (ms). */
    long fade() { return fade; }

    void add(float px, float py, long millis) {
        if (!down) return;
        if (count == ROOM) { first = (first + 1) % ROOM; count--; }      // a very long swipe loses its oldest points
        int i = (first + count++) % ROOM;
        x[i] = px; y[i] = py; at[i] = millis;
        if (setup.kind == Kind.INK) {                                     // width in dp from the pace since the last point
            int p = (i + ROOM - 1) % ROOM; boolean has = count > 1;
            float pace = has ? (float) Math.hypot(px - x[p], py - y[p]) / unit / Math.max(1, millis - at[p]) : 0;   // dp per ms
            float want = Math.max(1.5f, Math.min(7, 7.5f - pace * 3.2f));
            ink[i] = has ? ink[p] * .7f + want * .3f : 5;
        }
        if (lit != null) for (int k = 0; k < lit.length; k++)
            if (Math.abs(px - keyX[k]) < keyW * .45f && Math.abs(py - keyY[k]) < keyH * .47f) lit[k] = Math.max(lit[k], Math.max(1, millis));
    }

    /** The finger lifted or the swipe was taken away. */
    void end() { down = false; if (still) { count = 0; if (lit != null) java.util.Arrays.fill(lit, 0); } }

    /** Whether there is still something to draw at this time (the view keeps redrawing while true). */
    boolean alive(long now) {
        if (count == 0) return false;
        if (down) return true;
        if (now - at[(first + count - 1) % ROOM] < fade) return true;
        count = 0; if (lit != null) java.util.Arrays.fill(lit, 0);         // faded: the points are not kept
        return false;
    }

    void draw(Canvas canvas, long now) {
        // Points older than the fade are gone for good.
        while (!still && count > 0 && now - at[first] >= fade) { first = (first + 1) % ROOM; count--; }
        if (count == 0) return;
        switch (setup.kind) {
            case TAIL: tail(canvas, now); break;
            case THREAD: thread(canvas, now); break;
            case PIXELS: pixels(canvas, now); break;
            case INK: ink(canvas, now); break;
            case KEYS: keys(canvas, now); break;
            default: break;
        }
    }

    /** 0..1 freshness of a point; 1 when still. */
    private float fresh(long t, long now) { return still ? 1 : Math.max(0, 1 - (now - t) / (float) fade); }
    private int alpha(float a) { return Math.max(0, Math.min(255, Math.round(255 * a * setup.strength))); }

    private void tail(Canvas canvas, long now) {
        if (count < 2) return;
        float width = 8 * unit * setup.width;
        int layer = layer(canvas, width);
        paint.setXfermode(REPLACE); paint.setColor(color);
        for (int k = 1; k < count; k++) {                               // oldest first: the fresher piece wins an overlap
            int a = (first + k - 1) % ROOM, b = (first + k) % ROOM;
            float f = fresh(at[b], now);
            paint.setStrokeWidth(width * (still ? THIN + (1 - THIN) / 2 : THIN + (1 - THIN) * f));
            paint.setAlpha(alpha(STRONG / 255f * (still ? .6f : f * f)));
            canvas.drawLine(x[a], y[a], x[b], y[b], paint);
        }
        canvas.restoreToCount(layer); paint.setXfermode(null);
    }

    private void thread(Canvas canvas, long now) {
        if (count >= 2) {
            int layer = layer(canvas, 2 * unit * setup.width);
            paint.setXfermode(REPLACE); paint.setColor(color); paint.setStrokeWidth(1.5f * unit * setup.width);
            for (int k = 1; k < count; k++) {
                int a = (first + k - 1) % ROOM, b = (first + k) % ROOM;
                paint.setAlpha(alpha(still ? .7f : .9f * fresh(at[b], now)));
                canvas.drawLine(x[a], y[a], x[b], y[b], paint);
            }
            canvas.restoreToCount(layer); paint.setXfermode(null);
        }
        if (down) {                                                       // the soft point of light under the finger
            int i = (first + count - 1) % ROOM; float r = 7 * unit * setup.width;
            fill.setColor(color);                                         // three rings stacked give a soft edge without a shader per frame
            for (int ring = 3; ring >= 1; ring--) { fill.setAlpha(alpha(.18f)); canvas.drawCircle(x[i], y[i], r * ring / 3f, fill); }
        }
    }

    private void pixels(Canvas canvas, long now) {
        float size = Math.max(2, Math.round(3 * unit * setup.width));
        cellGen++;
        if (count == 1) cell(x[first], y[first], at[first], 1, size);
        for (int k = 1; k < count; k++) {
            int a = (first + k - 1) % ROOM, b = (first + k) % ROOM;
            float dx = x[b] - x[a], dy = y[b] - y[a], d = (float) Math.hypot(dx, dy); int n = Math.max(1, (int) Math.ceil(d / (size * .7f)));
            float nx = d == 0 ? 0 : -dy / d, ny = d == 0 ? 0 : dx / d;
            for (int j = 0; j <= n; j++) {
                float px = x[a] + dx * j / n, py = y[a] + dy * j / n; long t = at[a] + (at[b] - at[a]) * j / n;
                for (int o = -2; o <= 2; o++) {
                    float sx = px + nx * o * size, sy = py + ny * o * size;
                    int cx = (int) Math.floor(sx / size), cy = (int) Math.floor(sy / size); float h = hash(cx, cy);
                    float w = o == 0 ? 1 : Math.abs(o) == 1 ? (h > .35f ? .55f : 0) : (h > .8f ? .3f : 0);
                    if (w > 0) cellAt(cx, cy, t, w);
                }
            }
        }
        boolean own = setup.tint == Tint.OWN;
        for (int s = 0; s < cellKey.length; s++) {
            if (cellSeen[s] != cellGen) continue;
            float f = still ? .75f : Math.max(0, 1 - (now - cellAt[s]) / (float) fade); if (f <= 0) continue;
            int cx = (int) (cellKey[s] >> 32), cy = (int) cellKey[s]; float w = cellWeight[s];
            // Own colour: bright at the finger, towards grey behind it, as the dictation wave.
            int c = own ? mix(color, 0xff969696, 1 - f) : color;
            float l = cx * size, t = cy * size;
            fill.setColor(c); fill.setAlpha(alpha(w * f * .35f)); canvas.drawRect(l - 1, t - 1, l + size - 1, t + size - 1, fill);
            fill.setAlpha(alpha(w * f * .95f)); canvas.drawRect(l + .5f, t + .5f, l + size - 2.5f, t + size - 2.5f, fill);
        }
    }
    private void cell(float px, float py, long t, float w, float size) { cellAt((int) Math.floor(px / size), (int) Math.floor(py / size), t, w); }
    private void cellAt(int cx, int cy, long t, float w) {
        long key = ((long) cx << 32) | (cy & 0xffffffffL); int s = (int) ((key * 0x9E3779B97F4A7C15L) >>> 53) & (cellKey.length - 1);
        for (int probe = 0; probe < 64; probe++, s = (s + 1) & (cellKey.length - 1)) {
            if (cellSeen[s] != cellGen) { cellSeen[s] = cellGen; cellKey[s] = key; cellAt[s] = t; cellWeight[s] = w; return; }
            if (cellKey[s] == key) { if (cellAt[s] < t) { cellAt[s] = t; cellWeight[s] = w; } return; }
        }
    }
    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) >>> 1) / (float) Integer.MAX_VALUE;
    }

    private void ink(Canvas canvas, long now) {
        if (count < 2) return;
        int layer = layer(canvas, 8 * unit * setup.width);
        paint.setXfermode(REPLACE); paint.setColor(color);
        for (int k = 1; k < count; k++) {
            int a = (first + k - 1) % ROOM, b = (first + k) % ROOM;
            paint.setStrokeWidth(ink[b] * unit * setup.width);
            paint.setAlpha(alpha(still ? .75f : Math.min(1, fresh(at[b], now) * 1.4f)));
            canvas.drawLine(x[a], y[a], x[b], y[b], paint);
        }
        canvas.restoreToCount(layer); paint.setXfermode(null);
    }

    private void keys(Canvas canvas, long now) {
        if (lit != null) {
            float r = Math.min(keyW, keyH) * .18f; boolean own = setup.tint == Tint.OWN || setup.tint == Tint.TEXT;
            fill.setColor(color);
            for (int k = 0; k < lit.length; k++) {
                if (lit[k] == 0) continue;
                float f = fresh(lit[k], now); if (f <= 0) continue;
                fill.setAlpha(alpha((still ? .12f : .17f * f) * (own ? 1 : 1.6f)));
                canvas.drawRoundRect(keyX[k] - keyW * .45f, keyY[k] - keyH * .46f, keyX[k] + keyW * .45f, keyY[k] + keyH * .46f, r, r, fill);
            }
        }
        if (down) {
            int i = (first + count - 1) % ROOM;
            fill.setColor(setup.tint == Tint.OWN ? accent : color); fill.setAlpha(alpha(.95f));
            canvas.drawCircle(x[i], y[i], 3 * unit * setup.width, fill);
        }
    }

    /** A layer around all points, so the pieces of one trail replace each other instead of adding up. */
    private int layer(Canvas canvas, float width) {
        float left = x[first], right = left, top = y[first], bottom = top;
        for (int k = 1; k < count; k++) {
            int i = (first + k) % ROOM;
            left = Math.min(left, x[i]); right = Math.max(right, x[i]); top = Math.min(top, y[i]); bottom = Math.max(bottom, y[i]);
        }
        return canvas.saveLayer(left - width, top - width, right + width, bottom + width, null);
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xff000000 | (r << 16) | (g << 8) | bl;
    }
}
