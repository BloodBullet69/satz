package ink.satz;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The advanced key assignment (docs/research/erweiterte-anpassung.md, stage 1): a second sign per letter, the order of
 * the two symbol layers and the order of the number pad. It only changes which sign a key gives; letters, key sizes,
 * touch areas and everything the correction knows about the layout stay as they are. Stored as plain settings, no text.
 * <ul>
 * <li>"hintKeys": letter and sign pairs ("q1w2"), one sign per letter; a letter not listed keeps its built-in sign.</li>
 * <li>"symbolKeys": the signs of both symbol layers in reading order. Only a permutation of {@link #SYMBOLS} counts, so
 *   no sign can get lost by editing: anything else (an older or broken value) reads as the built-in order.</li>
 * <li>"numpad": "calc" puts 7-8-9 on top, as on a calculator; anything else is the phone order with 1-2-3 on top.</li>
 * <li>"periodHold": what holding the period gives (maintainer, 2026-12-15). Missing or anything unknown: nothing, a hold
 *   writes the period as a tap does; "signs": the sentence signs {@link #PERIOD_SIGNS} to slide over (the behaviour of
 *   0.11.0 and 0.11.1); one sign of the symbol layers: that sign.</li>
 * </ul>
 * Immutable; the editing methods return the preference value to store.
 */
final class KeyCustom {
    /** Both symbol layers as the board drew them before this class: four rows each. */
    static final String SYMBOLS = "1234567890" + "@#$%&-+()" + "_=[]{}<>/" + "!\"':;?"
        + "~`|•√π÷×¶∆" + "£¢€¥°^©®™" + "§±≠≈∞µ†…‰" + "{}[]<>";
    private static final int[] ROWS = {10, 9, 9, 6, 10, 9, 9, 6};
    static final int LAYER = 34;
    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";
    /** The sentence signs holding the period offered in 0.11.0 and 0.11.1; now a choice ("signs"). */
    static final String PERIOD_SIGNS = "?!:;…-";
    static final String PERIOD_SET = "signs";

    final String symbols;
    private final char[] hints = new char[LETTERS.length()];
    final boolean calculator;
    /** What holding the period offers: "" nothing (the default), {@link #PERIOD_SIGNS}, or one sign. */
    final String period;
    /** The setting "aUmlaut": holding a gives ä first. Needed to tell whether a chosen sign changes what holding gives. */
    private final boolean aUmlaut;
    /** Typing language English only: holding a letter offers no umlauts (Board.character). */
    private boolean english;

    private KeyCustom(String symbols, String hintKeys, boolean calculator) {this(symbols, hintKeys, calculator, false, null);}

    private KeyCustom(String symbols, String hintKeys, boolean calculator, boolean aUmlaut, String periodHold) {
        this.aUmlaut = aUmlaut;
        this.period = periodOptions(periodHold);
        this.symbols = permutation(symbols) ? symbols : SYMBOLS;
        this.calculator = calculator;
        if (hintKeys != null) for (int i = 0; i + 1 < hintKeys.length(); i += 2) {
            int at = LETTERS.indexOf(hintKeys.charAt(i));
            char sign = hintKeys.charAt(i + 1);
            if (at >= 0 && choosable(sign)) hints[at] = sign;
        }
    }

    static KeyCustom of(SharedPreferences prefs) {
        if (prefs == null) return new KeyCustom(SYMBOLS, "", false);
        KeyCustom k = new KeyCustom(prefs.getString("symbolKeys", SYMBOLS), prefs.getString("hintKeys", ""), "calc".equals(prefs.getString("numpad", "")), prefs.getBoolean("aUmlaut", false), prefs.getString("periodHold", ""));
        k.english = Lang.englishOnly(prefs);
        return k;
    }

    /** A sign a letter may carry: any sign of the symbol layers, all of them single UTF-16 units. */
    static boolean choosable(char sign) {
        return SYMBOLS.indexOf(sign) >= 0;
    }

    /** The signs a letter may carry, each once, in the order of the symbol layers. */
    static List<String> choices() {
        List<String> out = new ArrayList<>();
        for (char c : SYMBOLS.toCharArray()) if (!out.contains(String.valueOf(c))) out.add(String.valueOf(c));
        return out;
    }

    private static boolean permutation(String s) {
        if (s == null || s.length() != SYMBOLS.length()) return false;
        char[] a = s.toCharArray(), b = SYMBOLS.toCharArray();
        Arrays.sort(a); Arrays.sort(b);
        return Arrays.equals(a, b);
    }

    /** The sign on a letter key: the chosen one, else the built-in sign of the layout. Empty for anything but a-z. */
    String hint(String letter, boolean german) {
        if (letter.length() != 1) return "";
        String l = letter.toLowerCase(Locale.ROOT);
        int at = LETTERS.indexOf(l.charAt(0));
        if (at >= 0 && hints[at] != 0) return String.valueOf(hints[at]);
        return AlternateKeys.symbol(l, german);
    }

    /** True when a sign was chosen for the letter, even one equal to the built-in sign of the other layout. */
    boolean chosen(String letter) {
        if (letter.length() != 1) return false;
        int at = LETTERS.indexOf(letter.toLowerCase(Locale.ROOT).charAt(0));
        return at >= 0 && hints[at] != 0;
    }

    /** What holding the letter gives first and what its corner shows, as the keyboard draws it (Board.character). */
    String primary(String letter, boolean german, boolean aUmlaut) {
        String o = AlternateKeys.options(letter, hint(letter, german), false, aUmlaut, chosen(letter));
        if (english) o = AlternateKeys.withoutUmlauts(o);
        return o.isEmpty() ? "" : o.substring(0, 1);
    }

    /** The same without any chosen sign: the built-in first choice the change list compares with. */
    static String builtInPrimary(String letter, boolean german, boolean aUmlaut) {return builtInPrimary(letter, german, aUmlaut, false);}

    static String builtInPrimary(String letter, boolean german, boolean aUmlaut, boolean english) {
        String o = AlternateKeys.options(letter, AlternateKeys.symbol(letter, german), false, aUmlaut, false);
        if (english) o = AlternateKeys.withoutUmlauts(o);
        return o.isEmpty() ? "" : o.substring(0, 1);
    }

    /**
     * True when the letter's chosen sign changes what holding it gives in this layout: a sign equal to the built-in
     * corner sign still counts on a, o, u and s, where it moves ahead of @, ä, ö, ü or ß (review finding on #186).
     */
    boolean hintChanged(String letter, boolean german) {
        int at = LETTERS.indexOf(letter);
        if (at < 0 || hints[at] == 0) return false;
        String own = String.valueOf(hints[at]);
        return !AlternateKeys.options(letter, own, false, aUmlaut, true).equals(AlternateKeys.options(letter, AlternateKeys.symbol(letter, german), false, aUmlaut, false));
    }

    /** The options of the period's hold for a stored value; anything unknown (an older or broken value) is nothing. */
    static String periodOptions(String stored) {
        if (PERIOD_SET.equals(stored)) return PERIOD_SIGNS;
        return stored != null && stored.length() == 1 && choosable(stored.charAt(0)) ? stored : "";
    }

    /** The small sign on the period key: "?!" for the sentence signs, the sign itself, or nothing. */
    String periodCorner() {
        return period.length() > 1 ? "?!" : period;
    }

    /** One row of a symbol layer: layer 0 is "?123", layer 1 is "=\<"; rows 0-3 from the top. */
    String symbolRow(int layer, int row) {
        int start = 0;
        for (int i = 0; i < layer * 4 + row; i++) start += ROWS[i];
        return symbols.substring(start, start + ROWS[layer * 4 + row]);
    }

    /** The three digit rows of the number pad, top first. */
    String[] numberRows() {
        return calculator ? new String[]{"789", "456", "123"} : new String[]{"123", "456", "789"};
    }

    // ---- editing: each returns the value to store under its key -------------------------------------------------

    /** "hintKeys" with the letter's sign set; null or empty removes the entry. The page passes null for the built-in first choice. */
    String withHint(String letter, String sign, boolean german) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < hints.length; i++) {
            String l = String.valueOf(LETTERS.charAt(i));
            char c = l.equals(letter) ? (sign == null || sign.isEmpty() ? 0 : sign.charAt(0)) : hints[i];
            if (c != 0 && choosable(c)) out.append(l).append(c);
        }
        return out.toString();
    }

    /** "symbolKeys" with the signs at two positions exchanged. */
    String withSwap(int a, int b) {
        char[] s = symbols.toCharArray();
        char t = s[a]; s[a] = s[b]; s[b] = t;
        return new String(s);
    }

    /** "symbolKeys" with the positions of one change (see {@link #moves}) back at their built-in signs. */
    String withoutMove(int[] move) {
        char[] s = symbols.toCharArray();
        for (int p : move) s[p] = SYMBOLS.charAt(p);
        return new String(s);
    }

    /** Letters whose sign was changed, a-z. */
    List<String> changedHints(boolean german) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < hints.length; i++) { String l = String.valueOf(LETTERS.charAt(i)); if (hintChanged(l, german)) out.add(l); }
        return out;
    }

    /**
     * The changes of the symbol layers as cycles of positions: a swap of two signs is one change of two positions, a
     * sign moved round three places one change of three. Positions whose sign equals the built-in one (the layers hold
     * some signs twice) do not count.
     */
    List<int[]> moves() {
        List<int[]> out = new ArrayList<>();
        boolean[] seen = new boolean[symbols.length()];
        for (int p = 0; p < symbols.length(); p++) {
            if (seen[p] || symbols.charAt(p) == SYMBOLS.charAt(p)) continue;
            // Follow where the sign now standing here came from; duplicated signs resolve to the first unvisited match.
            List<Integer> cycle = new ArrayList<>();
            int at = p;
            while (at >= 0 && !seen[at]) {
                seen[at] = true; cycle.add(at);
                char wanted = SYMBOLS.charAt(at);
                int next = -1;
                for (int q = 0; q < symbols.length(); q++) if (!seen[q] && symbols.charAt(q) == wanted && symbols.charAt(q) != SYMBOLS.charAt(q)) { next = q; break; }
                at = next;
            }
            int[] m = new int[cycle.size()];
            for (int i = 0; i < m.length; i++) m[i] = cycle.get(i);
            out.add(m);
        }
        return out;
    }

    /** Number of changes the page lists: changed letter signs, symbol moves, the calculator pad and the period's hold. */
    int changes(boolean german) {
        return changedHints(german).size() + moves().size() + (calculator ? 1 : 0) + (period.isEmpty() ? 0 : 1);
    }
}
