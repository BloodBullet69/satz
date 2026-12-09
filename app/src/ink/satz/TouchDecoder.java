package ink.satz;

import java.util.ArrayList;
import java.util.List;

/**
 * Word decoder over tap positions: a Gaussian key model per tap times the lexicon prior.
 * Taps live only in memory for the word being typed. A tap is {x, y}: x is the share of the row width
 * (0 left edge, 1 right edge), y the position inside the key (0 top, 1 bottom). A null tap is a letter
 * without position (typed by long press, restored or edited); it counts as a tap on its key centre.
 * Parameters were chosen on the dev split of app/everyday/touch_bench.py only.
 */
final class TouchDecoder {
    static final String SYMBOLS = "abcdefghijklmnopqrstuvwxyzäöüß";
    static final double SIGMA_X = .31, SIGMA_Y = .22, EDIT = 7, LONG_PRESS = 4, FAR = 60;
    static final int MAX_LENGTH = 24, KEEP = 8;

    private final String[] words;
    private final int[][] ids = new int[MAX_LENGTH + 2][];
    private final byte[][] codes = new byte[MAX_LENGTH + 2][];
    private final float[][] priorCost = new float[MAX_LENGTH + 2][];

    TouchDecoder(String[] words, float[] prior) {
        this.words = words;
        int[] counts = new int[MAX_LENGTH + 2];
        for (int i = 0; i < words.length; i++) if (indexable(words[i], prior[i])) counts[words[i].length()]++;
        for (int l = 1; l <= MAX_LENGTH; l++) { ids[l] = new int[counts[l]]; codes[l] = new byte[counts[l] * l]; priorCost[l] = new float[counts[l]]; }
        int[] fill = new int[MAX_LENGTH + 2];
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (!indexable(w, prior[i])) continue;
            int l = w.length(), at = fill[l]++;
            ids[l][at] = i; priorCost[l][at] = (float) -Math.log(prior[i]);
            for (int c = 0; c < l; c++) codes[l][at * l + c] = (byte) SYMBOLS.indexOf(w.charAt(c));
        }
    }

    private static boolean indexable(String w, float p) {
        if (p <= 0 || w.isEmpty() || w.length() > MAX_LENGTH) return false;
        for (int i = 0; i < w.length(); i++) if (SYMBOLS.indexOf(w.charAt(i)) < 0) return false;
        return true;
    }

    static double[][] costs(String typed, List<float[]> taps, boolean german, boolean umlautKeys) {
        return costs(typed, taps, german, umlautKeys, null);
    }

    /**
     * Negative log likelihood of every tap for every symbol, shifted so each tap's best symbol costs 0.
     * With a personal model, every key is scored around the centre this person's taps have shown.
     */
    static double[][] costs(String typed, List<float[]> taps, boolean german, boolean umlautKeys, TouchModel personal) {
        LetterGeometry g = LetterGeometry.of(german, umlautKeys);
        LetterGeometry.Row[] rows = {g.top, g.middle, g.bottom};
        double[][] out = new double[typed.length()][SYMBOLS.length()];
        for (int t = 0; t < typed.length(); t++) {
            char c = Character.toLowerCase(typed.charAt(t));
            float[] tap = t < taps.size() ? taps.get(t) : null;
            int row = -1; for (int r = 0; r < 3; r++) if (rows[r].letters.indexOf(c) >= 0) row = r;
            double[] cost = out[t];
            if (row < 0) { java.util.Arrays.fill(cost, FAR); int s = SYMBOLS.indexOf(c); if (s >= 0) cost[s] = 0; continue; }
            double x, y;
            if (tap != null) { x = tap[0]; y = row + tap[1]; }
            else {
                int own = SYMBOLS.indexOf(c);
                x = centre(rows[row], rows[row].letters.indexOf(c)) + (personal == null ? 0 : personal.dx[own] / rows[row].totalWeight());
                y = row + .5 + (personal == null ? 0 : personal.dy[own]);
            }
            for (int s = 0; s < SYMBOLS.length(); s++) {
                char k = SYMBOLS.charAt(s), base = k == 'ä' ? 'a' : k == 'ö' ? 'o' : k == 'ü' ? 'u' : k;
                int r = -1; for (int q = 0; q < 3; q++) if (rows[q].letters.indexOf(k) >= 0) r = q;
                double extra = 0; char at = k;  // a dedicated umlaut key scores at its own position
                if (r < 0 && base != k) { at = base; for (int q = 0; q < 3; q++) if (rows[q].letters.indexOf(base) >= 0) r = q; extra = LONG_PRESS; }
                if (r < 0) { cost[s] = FAR; continue; }
                LetterGeometry.Row key = rows[r];
                int place = SYMBOLS.indexOf(at);
                double shiftX = personal == null ? 0 : personal.dx[place], shiftY = personal == null ? 0 : personal.dy[place];
                double unit = 1 / key.totalWeight(), dx = (x - centre(key, key.letters.indexOf(at)) - shiftX * unit) / (SIGMA_X * unit), dy = (y - r - .5 - shiftY) / SIGMA_Y;
                cost[s] = .5 * (dx * dx + dy * dy) + extra;
            }
            double min = Double.MAX_VALUE; for (double v : cost) min = Math.min(min, v);
            for (int s = 0; s < cost.length; s++) cost[s] -= min;
        }
        return out;
    }

    private static double centre(LetterGeometry.Row row, int index) {
        return (row.sideWeight + (index + .5) * LetterGeometry.LETTER_WEIGHT) / row.totalWeight();
    }

    /**
     * Best words for the taps in two views, each cheapest first and as many as its arrays hold: {@code whole} with
     * words of one tap more or less (the word may be finished), {@code prefix} with completions of the tapped prefix
     * (the word goes on). Scores are total costs (taps plus prior). On dev, a completion cost per letter helped
     * finished words and hurt early recognition, so both views are kept separately.
     */
    void views(double[][] cost, String[] whole, double[] wholeScore, String[] prefix, double[] prefixScore) {
        int n = cost.length, keep = whole.length;
        java.util.Arrays.fill(whole, null); java.util.Arrays.fill(prefix, null);
        java.util.Arrays.fill(wholeScore, Double.MAX_VALUE); java.util.Arrays.fill(prefixScore, Double.MAX_VALUE);
        if (n == 0) return;
        for (int l = Math.max(1, n - 1); l <= MAX_LENGTH; l++) {
            byte[] code = codes[l]; float[] prior = priorCost[l]; int count = ids[l].length;
            boolean finished = l <= n + 1;
            for (int w = 0; w < count; w++) {
                double wholeBound = finished ? wholeScore[keep - 1] - prior[w] : 0, prefixBound = l >= n ? prefixScore[keep - 1] - prior[w] : 0;
                double bound = Math.max(wholeBound, prefixBound);
                if (bound <= 0) continue;
                int at = w * l; String word = null;
                if (l >= n) {
                    double s = 0; for (int t = 0; t < n && s < bound; t++) s += cost[t][code[at + t]];
                    if (s < prefixBound) insert(prefix, prefixScore, word = words[ids[l][w]], s + prior[w]);
                    if (l == n + 1) s = missing(cost, code, at, l, wholeBound);
                    if (finished && s < wholeBound) insert(whole, wholeScore, word == null ? words[ids[l][w]] : word, s + prior[w]);
                } else {
                    double s = extra(cost, code, at, l, wholeBound);
                    if (s < wholeBound) insert(whole, wholeScore, words[ids[l][w]], s + prior[w]);
                }
            }
        }
    }

    /**
     * Tap cost, without the prior, of a given word as a completion of the taps. {@link Double#MAX_VALUE} when the
     * word is shorter than the taps or starts with a symbol the decoder does not know.
     */
    static double tapCost(double[][] cost, String word) {
        int n = cost.length;
        if (word.length() < n || word.length() > MAX_LENGTH) return Double.MAX_VALUE;
        double s = 0;
        for (int t = 0; t < n; t++) { int c = SYMBOLS.indexOf(word.charAt(t)); if (c < 0) return Double.MAX_VALUE; s += cost[t][c]; }
        return s;
    }

    /**
     * Finished words only, for the Space decision: the cheapest {@code limit} words of the tapped length and of one
     * tap more or less, cheapest first, with each word's total cost (taps plus prior) added to {@code scores}.
     */
    List<String> whole(double[][] cost, int limit, List<Double> scores) {
        int n = cost.length, keep = Math.min(limit, KEEP);
        String[] best = new String[keep]; double[] score = new double[keep];
        java.util.Arrays.fill(score, Double.MAX_VALUE);
        List<String> out = new ArrayList<>();
        if (n == 0 || keep == 0) return out;
        for (int l = Math.max(1, n - 1); l <= Math.min(MAX_LENGTH, n + 1); l++) {
            byte[] code = codes[l]; float[] prior = priorCost[l]; int count = ids[l].length;
            for (int w = 0; w < count; w++) {
                double bound = score[keep - 1] - prior[w];
                if (bound <= 0) continue;
                int at = w * l; double s;
                if (l == n) {
                    s = 0; for (int t = 0; t < n && s < bound; t++) s += cost[t][code[at + t]];
                    double v = swapped(cost, code, at, n, Math.min(s, bound)); if (v < s) s = v;
                }
                else s = l > n ? missing(cost, code, at, l, bound) : extra(cost, code, at, l, bound);
                if (s < bound) insert(best, score, words[ids[l][w]], s + prior[w]);
            }
        }
        for (int i = 0; i < keep && best[i] != null; i++) { out.add(best[i]); scores.add(score[i]); }
        return out;
    }

    /**
     * As whole() for one part of a compound (SpaceCorrection.compoundTouch): among the words marked in {@code only} alone
     * (by lexicon index; null for all words), and only words whose first letter costs at most {@code reach} on the first
     * or the second tap, so that whole runs of words that start elsewhere on the keyboard are skipped.
     */
    List<String> part(double[][] cost, int limit, List<Double> scores, boolean[] only, double reach) {
        int n = cost.length, keep = Math.min(limit, KEEP);
        String[] best = new String[keep]; double[] score = new double[keep];
        java.util.Arrays.fill(score, Double.MAX_VALUE);
        List<String> out = new ArrayList<>();
        if (n == 0 || keep == 0) return out;
        for (int l = Math.max(1, n - 1); l <= Math.min(MAX_LENGTH, n + 1); l++) {
            byte[] code = codes[l]; float[] prior = priorCost[l]; int[] run = runs(l);
            for (int r = 0; r + 1 < run.length; r++) {
                int first = code[run[r] * l];
                if (cost[0][first] > reach && (n < 2 || cost[1][first] > reach)) continue;
                for (int w = run[r]; w < run[r + 1]; w++) {
                    double bound = score[keep - 1] - prior[w];
                    if (bound <= 0 || only != null && !only[ids[l][w]]) continue;
                    int at = w * l; double s;
                    if (l == n) {
                        s = 0; for (int t = 0; t < n && s < bound; t++) s += cost[t][code[at + t]];
                        double v = swapped(cost, code, at, n, Math.min(s, bound)); if (v < s) s = v;
                    }
                    else s = l > n ? missing(cost, code, at, l, bound) : extra(cost, code, at, l, bound);
                    if (s < bound) insert(best, score, words[ids[l][w]], s + prior[w]);
                }
            }
        }
        for (int i = 0; i < keep && best[i] != null; i++) { out.add(best[i]); scores.add(score[i]); }
        return out;
    }

    /** Where the runs of words with the same first letter start among the words of length l, closed by their count. */
    private int[] runs(int l) {
        if (runStart[l] == null) {
            int count = ids[l].length, n = 0; int[] start = new int[count + 1];
            for (int w = 0; w < count; w++) if (w == 0 || codes[l][w * l] != codes[l][(w - 1) * l]) start[n++] = w;
            start[n++] = count;
            runStart[l] = java.util.Arrays.copyOf(start, n);
        }
        return runStart[l];
    }
    private final int[][] runStart = new int[MAX_LENGTH + 2][];

    /**
     * Two neighbouring taps in the wrong order (dei for die), each scored on the key of the other letter, so a swap
     * together with a slip onto a neighbouring key is found too (issue #61). Costs one edit like a missing tap.
     */
    private static double swapped(double[][] cost, byte[] code, int at, int n, double bound) {
        double best = Double.MAX_VALUE, head = 0;
        for (int j = 0; j + 1 < n; j++) {
            if (head + EDIT >= bound) break;
            int a = code[at + j], b = code[at + j + 1];
            if (a != b) {
                double s = head + EDIT + cost[j][b] + cost[j + 1][a];
                for (int t = j + 2; t < n && s < bound; t++) s += cost[t][code[at + t]];
                best = Math.min(best, s);
            }
            head += cost[j][a];
        }
        return best;
    }

    /** The word has one letter without a tap (an omitted tap). */
    private static double missing(double[][] cost, byte[] code, int at, int l, double bound) {
        int n = l - 1; double best = Double.MAX_VALUE, head = 0;
        for (int j = 0; j < l; j++) {
            if (head + EDIT >= bound) break;
            double s = head + EDIT; for (int t = j; t < n && s < bound; t++) s += cost[t][code[at + t + 1]];
            best = Math.min(best, s);
            if (j < n) head += cost[j][code[at + j]];
        }
        return best;
    }

    /** One tap too many (a double or stray tap): the cheapest tap is skipped. */
    private static double extra(double[][] cost, byte[] code, int at, int l, double bound) {
        int n = l + 1; double best = Double.MAX_VALUE, head = 0;
        for (int j = 0; j < n; j++) {
            if (head + EDIT >= bound) break;
            double s = head + EDIT; for (int t = j + 1; t < n && s < bound; t++) s += cost[t][code[at + t - 1]];
            best = Math.min(best, s);
            if (j < l) head += cost[j][code[at + j]];
        }
        return best;
    }

    private static void insert(String[] best, double[] score, String word, double s) {
        for (int i = 0; i < best.length; i++) if (word.equals(best[i])) { if (s >= score[i]) return; remove(best, score, i); break; }
        int i = best.length - 1; if (s >= score[i]) return;
        while (i > 0 && score[i - 1] > s) { score[i] = score[i - 1]; best[i] = best[i - 1]; i--; }
        score[i] = s; best[i] = word;
    }

    private static void remove(String[] best, double[] score, int i) {
        for (; i < best.length - 1; i++) { best[i] = best[i + 1]; score[i] = score[i + 1]; }
        best[best.length - 1] = null; score[score.length - 1] = Double.MAX_VALUE;
    }
}
