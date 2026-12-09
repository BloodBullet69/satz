package ink.satz;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/**
 * Word search for a swiped trace. The swipe model (SwipeModel) says for every step of the trace how likely it means
 * each letter key, or no key at all; this class finds the words of a word list whose keys fit those steps best.
 *
 * A word is the row of keys its letters lie on, with a letter typed twice counted once ("hello" passes h, e, l, o):
 * a finger does not leave a key to come back to it. Letters without a key of their own go to their base letter's key
 * (ä on a, ß on s without the umlaut row, é on e); apostrophes and hyphens are passed over. Words sharing a row of
 * keys ("to" and "too", "schon" and "schön") are told apart only by the weight the caller gives them (context).
 *
 * The search is the prefix search of connectionist temporal classification over a trie of all rows: a step either
 * means no key, stays on the key of the step before, or moves on to the next key of the word. The trace itself is
 * never kept: the search sees only the step probabilities, which live as long as the call.
 */
final class SwipeDecoder {
    /** Rows of keys followed at once, and how far (in ln) one may fall behind the best before it is dropped. */
    static final int BEAM = 768;
    static final double WIDTH = 16;
    private static final double NONE = Double.NEGATIVE_INFINITY;

    private final int[] childStart, wordStart, wordIds;
    private final byte[] key, of = new byte[0x250], passed;
    final int keys;

    /**
     * @param words   the word list, lower case
     * @param use     which of them take part (a word without weight is never suggested), or null for all
     * @param layout  the letter keys in the order of the model's key probabilities, e.g. "qwertzuiopasdfghjklyxcvbnm"
     */
    SwipeDecoder(String[] words, boolean[] use, String layout) { this(words.length, i -> words[i], use, layout); }

    /** The same from words given one by one (the lexicon's words followed by SwipeExtra's, without one array of all). */
    SwipeDecoder(int size, java.util.function.IntFunction<String> word, boolean[] use, String layout) {
        keys = layout.length();
        Arrays.fill(of, (byte) -1);
        for (int i = 0; i < layout.length(); i++) if (layout.charAt(i) < of.length) of[layout.charAt(i)] = (byte) i;
        // Building: a trie with sibling lists, then numbered level by level so that a node's children lie side by side.
        int room = 1 << 16, count = 1;
        int[] first = new int[room], next = new int[room], head = new int[room];
        byte[] via = new byte[room];
        first[0] = -1; head[0] = -1;
        int[] after = new int[size];
        passed = new byte[size];
        byte[] row = new byte[64];
        int used = 0;
        for (int w = 0; w < size; w++) {
            if (use != null && !use[w]) continue;
            int n = row(word.apply(w), of, row);
            if (n <= 0) continue;
            int node = 0;
            for (int i = 0; i < n; i++) {
                int c = first[node];
                while (c >= 0 && via[c] != row[i]) c = next[c];
                if (c < 0) {
                    if (count == room) {
                        room *= 2;
                        first = Arrays.copyOf(first, room); next = Arrays.copyOf(next, room);
                        head = Arrays.copyOf(head, room); via = Arrays.copyOf(via, room);
                    }
                    c = count++;
                    via[c] = row[i]; first[c] = -1; head[c] = -1; next[c] = first[node]; first[node] = c;
                }
                node = c;
            }
            after[w] = head[node]; head[node] = w; used++; passed[w] = (byte) n;
        }
        childStart = new int[count + 1]; wordStart = new int[count + 1]; wordIds = new int[used]; key = new byte[count];
        int[] old = new int[count];
        int placed = 1, filled = 0;
        for (int n = 0; n < count; n++) {
            int o = old[n];
            childStart[n] = placed;
            for (int c = first[o]; c >= 0; c = next[c]) { old[placed] = c; key[placed++] = via[c]; }
            wordStart[n] = filled;
            for (int w = head[o]; w >= 0; w = after[w]) wordIds[filled++] = w;
        }
        childStart[count] = placed; wordStart[count] = filled;
    }

    /** The keys a swipe for this word passes, written to out; their number, or -1 when a letter has no key. */
    static int row(String word, byte[] of, byte[] out) {
        int n = 0;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            int k = c < of.length ? of[c] : -1;
            if (k < 0) {
                char base = base(c);
                if (base == 0) { if (Character.isLetterOrDigit(c)) return -1; continue; }
                k = base < of.length ? of[base] : -1;
                if (k < 0) return -1;
            }
            if (n > 0 && out[n - 1] == k) continue;
            if (n == out.length) return -1;
            out[n++] = (byte) k;
        }
        return n;
    }

    /** The plain letter an accented letter is swiped as; 0 for anything that is no letter with a base. */
    private static char base(char c) {
        switch (c) {
            case 'ä': case 'á': case 'à': case 'â': case 'å': case 'ã': return 'a';
            case 'ö': case 'ó': case 'ò': case 'ô': case 'õ': case 'ø': return 'o';
            case 'ü': case 'ú': case 'ù': case 'û': return 'u';
            case 'ß': case 'ś': case 'š': return 's';
            case 'é': case 'è': case 'ê': case 'ë': return 'e';
            case 'í': case 'ì': case 'î': case 'ï': return 'i';
            case 'ñ': case 'ń': return 'n';
            case 'ç': case 'č': case 'ć': return 'c';
            case 'ý': case 'ÿ': return 'y';
            case 'ž': case 'ź': case 'ż': return 'z';
            default: return 0;
        }
    }

    /** Number of rows of keys in the trie (its nodes), for diagnostics. */
    int size() { return key.length; }

    /** How many keys a swipe for the word with this index passes ("hallo": four); 0 for a word that takes no part. */
    int length(int id) { return passed[id]; }

    /** The same for a word that need not be in the list; 0 when no swipe can mean it. */
    int length(String word) { return Math.max(0, row(word, of, new byte[64])); }

    /**
     * How far a trace runs from the straight way through a word's key centres: both at the trace's places uniform along
     * their paths, the mean distance of each pair in key widths (a row counts as the key's height over its width).
     * A second view beside the model's fit, plain geometry that knows no language: a word whose way turns elsewhere
     * than the finger did lies far off, however well its letters suit the model. Infinity for a word no swipe can mean.
     *
     * @param features SwipeTrace.features of the swipe (places, and the key's height over its width)
     * @param width    key widths across the letter rows, as given to features
     * @param u,v      the key centres in key widths and rows, in the order of the layout
     * @param square   the mean of the squared distances instead (far points count more)
     */
    double away(float[] features, double width, double[] u, double[] v, String word, boolean square) {
        byte[] row = new byte[64];
        int n = row(word, of, row), points = features.length / SwipeTrace.FEATURES;
        if (n <= 0 || points < 2) return Double.POSITIVE_INFINITY;
        double aspect = features[5], total = 0;
        for (int i = 1; i < n; i++) total += Math.hypot(u[row[i]] - u[row[i - 1]], (v[row[i]] - v[row[i - 1]]) * aspect);
        double sum = 0, before = 0, span = n > 1 ? Math.hypot(u[row[1]] - u[row[0]], (v[row[1]] - v[row[0]]) * aspect) : 0;
        int at = 0;
        for (int p = 0; p < points; p++) {
            double s = p == points - 1 ? total : total * p / (points - 1);
            while (at < n - 2 && before + span < s) {
                before += span; at++;
                span = Math.hypot(u[row[at + 1]] - u[row[at]], (v[row[at + 1]] - v[row[at]]) * aspect);
            }
            double f = span <= 1e-9 ? 0 : Math.min(1, Math.max(0, (s - before) / span));
            int next = Math.min(at + 1, n - 1), o = p * SwipeTrace.FEATURES;
            double wu = u[row[at]] + (u[row[next]] - u[row[at]]) * f, wv = v[row[at]] + (v[row[next]] - v[row[at]]) * f;
            double du = features[o] + width / 2 - wu, dv = (features[o + 1] + 1.5 - wv) * aspect;
            sum += square ? du * du + dv * dv : Math.hypot(du, dv);
        }
        return sum / points;
    }

    /**
     * How well the steps fit one word that need not be in the list (a writer's own word): ln of the probability of all
     * ways to pass its keys, the fit decode adds a word's weight to. Negative infinity for a word no swipe can mean
     * (a letter without a key, or more keys than steps).
     */
    double fit(float[] logp, int steps, String word) {
        byte[] row = new byte[64];
        int n = row(word, of, row), width = keys + 1;
        if (n <= 0 || n > steps) return NONE;
        // Standard forward pass: at[2i] is "before key i, on no key", at[2i+1] "on key i"; at[2n] "past the last key".
        double[] at = new double[2 * n + 1], to = new double[2 * n + 1];
        Arrays.fill(at, NONE);
        at[0] = logp[0]; at[1] = logp[1 + row[0]];
        for (int t = 1; t < steps; t++) {
            int o = t * width;
            for (int s = 0; s <= 2 * n; s++) {
                double a = at[s];
                if (s > 0) a = add(a, at[s - 1]);
                if ((s & 1) == 1 && s > 1) a = add(a, at[s - 2]);
                to[s] = a == NONE ? NONE : a + ((s & 1) == 0 ? logp[o] : logp[o + 1 + row[s >> 1]]);
            }
            double[] swap = at; at = to; to = swap;
        }
        return add(at[2 * n], at[2 * n - 1]);
    }

    // One search at a time (the prediction worker decodes); the arrays are kept between calls.
    private int[] node = new int[BEAM * 8], nextNode = new int[BEAM * 8];
    private double[] blank = new double[BEAM * 8], letter = new double[BEAM * 8], nextBlank = new double[BEAM * 8], nextLetter = new double[BEAM * 8];
    private int[] table = new int[1 << 16], stamp = new int[1 << 16];
    private int round;
    private final int[] bins = new int[64];

    /**
     * The best words for the step probabilities, best first.
     *
     * @param logp   ln probabilities, steps rows of 1 + keys values: no key first, then the keys in layout order
     * @param weight ln weight of a word of the list by its index (context, prior), added to the fit of its keys;
     *               negative infinity leaves the word out
     * @param ids    receives the indices of the best words; as many as it holds are searched
     * @param scores receives their scores (ln, higher is better)
     * @return how many words were found
     */
    int decode(float[] logp, int steps, IntToDoubleFunction weight, int[] ids, double[] scores) {
        int width = keys + 1, n = 1;
        node[0] = 0; blank[0] = 0; letter[0] = NONE;
        for (int t = 0; t < steps; t++) {
            int at = t * width, m = 0;
            if (++round == 0) { Arrays.fill(stamp, 0); round = 1; }
            double none = logp[at], best = NONE;
            // The best any row can reach in this step bounds what is worth following.
            double top = none;
            for (int k = 1; k < width; k++) top = Math.max(top, logp[at + k]);
            double lead = NONE;
            for (int i = 0; i < n; i++) lead = Math.max(lead, Math.max(blank[i], letter[i]));
            double floor = lead + top - WIDTH - .7;
            for (int i = 0; i < n; i++) {
                int nd = node[i];
                double total = add(blank[i], letter[i]);
                if (total + top < floor) continue;
                if (m + keys + 2 > nextNode.length) {
                    int size = nextNode.length * 2;
                    nextNode = Arrays.copyOf(nextNode, size); nextBlank = Arrays.copyOf(nextBlank, size); nextLetter = Arrays.copyOf(nextLetter, size);
                    node = Arrays.copyOf(node, size); blank = Arrays.copyOf(blank, size); letter = Arrays.copyOf(letter, size);
                }
                if ((m + keys + 2) * 2 > table.length) {  // rehash what was placed so far into a larger table
                    table = new int[table.length * 2]; stamp = new int[table.length]; round = 1;
                    for (int j = 0; j < m; j++) { int h = slot(nextNode[j]); stamp[h] = round; table[h] = j; }
                }
                // no key in this step: the row stays as it is
                double v = total + none;
                if (v >= floor) {
                    int j = place(nd, m); if (j == m) { m++; nextBlank[j] = v; nextLetter[j] = NONE; } else nextBlank[j] = add(nextBlank[j], v);
                    if (v > best) best = v;
                }
                // still on the row's last key
                if (nd != 0) {
                    v = letter[i] + logp[at + 1 + key[nd]];
                    if (v >= floor) {
                        int j = place(nd, m); if (j == m) { m++; nextBlank[j] = NONE; nextLetter[j] = v; } else nextLetter[j] = add(nextLetter[j], v);
                        if (v > best) best = v;
                    }
                }
                // on to a next key
                for (int c = childStart[nd], end = childStart[nd + 1]; c < end; c++) {
                    v = total + logp[at + 1 + key[c]];
                    if (v < floor) continue;
                    int j = place(c, m); if (j == m) { m++; nextBlank[j] = NONE; nextLetter[j] = v; } else nextLetter[j] = add(nextLetter[j], v);
                    if (v > best) best = v;
                }
            }
            // Keep what lies within WIDTH of the best, and of that about BEAM rows (whole steps of a 64th of WIDTH).
            double cut = best - WIDTH;
            int kept = 0;
            Arrays.fill(bins, 0);
            for (int j = 0; j < m; j++) {
                double total = Math.max(nextBlank[j], nextLetter[j]);
                if (total < cut) continue;
                bins[Math.max(0, Math.min(63, (int) ((best - total) * (64 / WIDTH))))]++;   // a row reached twice lies a little above best
                nextNode[kept] = nextNode[j]; nextBlank[kept] = nextBlank[j]; nextLetter[kept++] = nextLetter[j];
            }
            if (kept > BEAM) {
                int bin = 0, sum = bins[0];
                while (sum < BEAM) sum += bins[++bin];
                double least = best - (bin + 1) * (WIDTH / 64);
                int k2 = 0;
                for (int j = 0; j < kept; j++) {
                    if (Math.max(nextBlank[j], nextLetter[j]) < least) continue;
                    nextNode[k2] = nextNode[j]; nextBlank[k2] = nextBlank[j]; nextLetter[k2++] = nextLetter[j];
                }
                kept = k2;
            }
            int[] swap = node; node = nextNode; nextNode = swap;
            double[] s = blank; blank = nextBlank; nextBlank = s;
            s = letter; letter = nextLetter; nextLetter = s;
            n = kept;
            if (n == 0) return 0;
        }
        int found = 0;
        for (int i = 0; i < n; i++) {
            int nd = node[i];
            if (wordStart[nd] == wordStart[nd + 1]) continue;
            double fit = add(blank[i], letter[i]);
            for (int w = wordStart[nd], end = wordStart[nd + 1]; w < end; w++) {
                double own = weight.applyAsDouble(wordIds[w]);
                if (own == NONE) continue;   // left out for this swipe
                double score = fit + own;
                if (found == ids.length && score <= scores[found - 1]) continue;
                int p = found < ids.length ? found++ : found - 1;
                while (p > 0 && scores[p - 1] < score) { scores[p] = scores[p - 1]; ids[p] = ids[p - 1]; p--; }
                scores[p] = score; ids[p] = wordIds[w];
            }
        }
        return found;
    }

    private int slot(int nd) {
        int mask = table.length - 1, h = (nd * 0x9E3779B1) >>> 7 & mask;
        while (stamp[h] == round && nextNode[table[h]] != nd) h = h + 1 & mask;
        return h;
    }

    /** Index of the node among the next step's rows; m, with the node entered there, when it is new. */
    private int place(int nd, int m) {
        int h = slot(nd);
        if (stamp[h] == round) return table[h];
        stamp[h] = round; table[h] = m; nextNode[m] = nd;
        return m;
    }

    /** ln(e^a + e^b). */
    private static double add(double a, double b) {
        if (a == NONE) return b;
        if (b == NONE) return a;
        return a > b ? a + Math.log1p(Math.exp(b - a)) : b + Math.log1p(Math.exp(a - b));
    }
}
