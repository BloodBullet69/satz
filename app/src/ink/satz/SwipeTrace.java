package ink.satz;

/**
 * The finger's way across the letter keys during one swipe, and what the swipe model reads from it.
 *
 * Points are kept in key units: u counts key widths from the left edge of the letter rows, v counts rows from the
 * top of the first letter row. The trace lives only in memory, for the swipe in progress: it is overwritten by
 * the next one and never stored or logged (AGENTS.md, "Lokal erhobene Daten").
 *
 * The model input is the trace at POINTS places uniform along its path, each with position, direction, step
 * length, the key's height over its width and the time the finger took per key width there. The same
 * computation prepares the training data (app/swipe/swipe_common.py resample, train.py batch); the two must agree.
 */
final class SwipeTrace {
    static final int POINTS = 64, FEATURES = 7;
    private static final double MAX_PACE = 5000;

    private double[] u = new double[256], v = new double[256], t = new double[256];
    private int n;

    void clear() { n = 0; }

    int size() { return n; }

    /** A point in key units at a time in milliseconds (any clock, only differences count). */
    void add(double keyWidths, double rows, double millis) {
        if (n == u.length) {
            int size = n * 2;
            u = java.util.Arrays.copyOf(u, size); v = java.util.Arrays.copyOf(v, size); t = java.util.Arrays.copyOf(t, size);
        }
        u[n] = keyWidths; v[n] = rows; t[n++] = millis;
    }

    double u(int i) { return u[i]; }

    double v(int i) { return v[i]; }

    double millis(int i) { return t[i]; }

    /** Length of the path in key widths (a row counts as aspect key widths). */
    double length(double aspect) {
        double sum = 0;
        for (int i = 1; i < n; i++) sum += Math.hypot(u[i] - u[i - 1], (v[i] - v[i - 1]) * aspect);
        return sum;
    }

    /**
     * The model input, POINTS rows of FEATURES values; null for a trace without a path.
     *
     * @param aspect key height over key width on the screen
     * @param width  key widths across the letter rows (10, or 11 with the umlaut row)
     */
    float[] features(double aspect, double width) {
        if (n < 2) return null;
        double[] tau = new double[n], arc = new double[n];
        for (int i = 1; i < n; i++) {
            tau[i] = tau[i - 1] + Math.max(t[i] - t[i - 1], 1);   // a clock that stands still or runs back: one millisecond
            arc[i] = arc[i - 1] + Math.hypot(u[i] - u[i - 1], (v[i] - v[i - 1]) * aspect);
        }
        double total = arc[n - 1];
        if (total <= 1e-6) return null;
        for (int i = 0; i < n; i++) arc[i] += i * 1e-9;           // strictly increasing, as in the training data
        total = arc[n - 1];
        double[] pu = new double[POINTS], pv = new double[POINTS], when = new double[POINTS];
        int at = 0;
        for (int p = 0; p < POINTS; p++) {
            double s = p == POINTS - 1 ? total : total * p / (POINTS - 1);
            while (at < n - 2 && arc[at + 1] < s) at++;
            double f = (s - arc[at]) / (arc[at + 1] - arc[at]);
            f = f < 0 ? 0 : f > 1 ? 1 : f;
            pu[p] = u[at] + (u[at + 1] - u[at]) * f; pv[p] = v[at] + (v[at + 1] - v[at]) * f; when[p] = tau[at] + (tau[at + 1] - tau[at]) * f;
        }
        float[] out = new float[POINTS * FEATURES];
        double step = total / (POINTS - 1);
        for (int p = 0; p < POINTS; p++) {
            int a = p == 0 ? 0 : p - 1, b = p == POINTS - 1 ? p : p + 1;
            double span = b - a;
            double du = (pu[b] - pu[a]) / span, dv = (pv[b] - pv[a]) / span * aspect, pace = (when[b] - when[a]) / span / step;
            pace = pace < 0 ? 0 : pace > MAX_PACE ? MAX_PACE : pace;
            int o = p * FEATURES;
            out[o] = (float) (pu[p] - width / 2); out[o + 1] = (float) (pv[p] - 1.5);
            out[o + 2] = (float) du; out[o + 3] = (float) dv; out[o + 4] = (float) Math.hypot(du, dv);
            out[o + 5] = (float) aspect; out[o + 6] = (float) Math.log1p(pace / 50);
        }
        return out;
    }
}
