package ink.satz;

/**
 * Checks of SwipeGesture: what stays a tap and what becomes a swipe. Fails with an exception.
 *
 * Run: javac --release 11 -d out app/src/ink/satz/SwipeTrace.java app/src/ink/satz/SwipeGesture.java app/swipe/java/SwipeGestureCheck.java
 *      java -cp out ink.satz.SwipeGestureCheck
 */
public final class SwipeGestureCheck {
    /** A finger moving at a constant speed (key widths a second) for a way, sampled every 8 ms; true when it became a swipe. */
    static boolean slide(SwipeGesture g, double speed, double way, long typedAt, long restMs) {
        long t = 1000;
        g.down(3, 1.5, 1.4, t, typedAt);
        for (long r = 8; r <= restMs; r += 8) g.move(3, 1.5, t + r);     // the finger rests on the key first
        t += restMs;
        double step = speed * .008;
        boolean swipe = false;
        for (double done = step; done <= way + 1e-9; done += step) { t += 8; swipe = g.move(3 + done, 1.5, t); }
        return swipe;
    }

    static void expect(boolean want, boolean got, String what) {
        if (want != got) throw new AssertionError(what + ": expected " + want);
        System.out.println((got ? "swipe  " : "tap    ") + what);
    }

    public static void main(String[] a) {
        SwipeGesture g = new SwipeGesture();
        g.down(3, 1.5, 1.4, 1000, -1);
        expect(false, g.swiping(), "finger lands and lifts");
        expect(false, slide(g, 1.0, 2.0, -1, 0), "slow drag over two keys (1 key width a second)");
        expect(false, slide(g, 4.0, .3, -1, 0), "quick slip of a third of a key");
        expect(true, slide(g, 4.0, .6, -1, 0), "quick move over more than a third of a key");
        expect(true, slide(g, 8.0, 5.0, -1, 0), "ordinary swipe over five keys");
        expect(false, slide(g, 8.0, 1.5, 900, 0), "slip of one and a half keys 100 ms after another key");
        expect(true, slide(g, 8.0, 7.0, 900, 0), "long swipe right after another key");
        expect(true, slide(g, 8.0, 1.5, 900, 480), "the same slip after resting half a second on the key");
        expect(true, slide(g, 8.0, 1.5, 400, 0), "one and a half keys 600 ms after another key");
        // Vertical ways count in key widths: one row is 1.4 key widths here.
        g.down(3, .5, 1.4, 1000, -1);
        boolean swipe = false;
        for (int i = 1; i <= 5; i++) swipe = g.move(3, .5 + .06 * i, 1000 + 8 * i);
        expect(true, swipe, "quick move down by a third of a row");
        if (g.trace.features(1.4, 10) == null) throw new AssertionError("a swipe has a trace");
        g.clear();
        if (g.swiping() || g.trace.features(1.4, 10) != null) throw new AssertionError("clear leaves nothing");
        System.out.println("all checks passed");
    }
}
