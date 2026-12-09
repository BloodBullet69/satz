package ink.satz;

/**
 * Tells a swipe over the letters from a tap, and collects the swipe's trace while it lasts.
 *
 * A finger that lands on a letter key and leaves again is a tap, also when it slips a little. It becomes a swipe
 * once it has moved fast (FAST key widths a second between two points) and since then for at least a time and a
 * way that depend on how hastily the writer is typing: right after another key (within AFTER_TYPING_MS) a slip is
 * likelier than a swipe, so both bounds start high (SLOW_MS, SLOW_WAY) and fall in a line to their usual values
 * (QUICK_MS, QUICK_WAY) over DECAY_MS from the moment the finger landed. The scheme and its values are those of
 * the AOSP keyboard and HeliBoard (docs/research/swipe-tippen.md, section Bedienung).
 *
 * Positions are in key units (SwipeTrace): u in key widths, v in rows; ways are measured in key widths. The trace
 * lives in memory only and is cleared with the next touch.
 */
final class SwipeGesture {
    static final double FAST = 1.5, QUICK_MS = 20, QUICK_WAY = .35, SLOW_MS = 300, SLOW_WAY = 6, DECAY_MS = 450, AFTER_TYPING_MS = 500;
    final SwipeTrace trace = new SwipeTrace();
    private double aspect, lastU, lastV, way, fastWay;
    private long downAt, lastAt, fastAt;
    private boolean hasty, fast, swiping;

    /**
     * The finger lands on a letter key.
     *
     * @param aspect   key height over key width
     * @param millis   time of the touch
     * @param typedAt  time of the last key before it, or a negative number for none
     */
    void down(double u, double v, double aspect, long millis, long typedAt) {
        trace.clear(); trace.add(u, v, millis);
        this.aspect = aspect; lastU = u; lastV = v; way = 0; fastWay = 0;
        downAt = lastAt = millis; fast = swiping = false;
        hasty = typedAt >= 0 && millis - typedAt < AFTER_TYPING_MS;
    }

    /** The finger moved (every point of the motion event, also its historical ones). True once this is a swipe. */
    boolean move(double u, double v, long millis) {
        double du = u - lastU, dv = (v - lastV) * aspect, step = Math.hypot(du, dv);
        long dt = millis - lastAt;
        trace.add(u, v, millis);
        way += step; lastU = u; lastV = v; lastAt = millis;
        if (swiping) return true;
        if (!fast && dt > 0 && step * 1000 > FAST * dt) { fast = true; fastAt = millis - dt; fastWay = way - step; }
        if (fast) {
            double held = millis - downAt, eased = hasty && held < DECAY_MS ? 1 - held / DECAY_MS : 0;
            double needMs = QUICK_MS + (SLOW_MS - QUICK_MS) * eased, needWay = QUICK_WAY + (SLOW_WAY - QUICK_WAY) * eased;
            swiping = millis - fastAt >= needMs && way - fastWay >= needWay;
        }
        return swiping;
    }

    boolean swiping() { return swiping; }

    /** The touch is over or taken away: nothing of it stays. */
    void clear() { trace.clear(); fast = swiping = false; }
}
