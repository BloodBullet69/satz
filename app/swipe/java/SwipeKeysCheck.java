package ink.satz;

import java.util.Arrays;
import java.util.List;

/**
 * Checks of SwipeKeys (screen positions of the letter keys to the model's key units), SwipeDecoder.away (how far a
 * swipe runs from a word's own way) and SwipeWord (what the keyboard remembers about the word just swiped). Fails
 * with an exception.
 *
 * Run: javac --release 11 -cp <onnxruntime jar> -d out app/src/ink/satz/SwipeTrace.java app/src/ink/satz/SwipeModel.java \
 *        app/src/ink/satz/SwipeKeys.java app/src/ink/satz/SwipeWord.java app/src/ink/satz/SwipeDecoder.java \
 *        app/swipe/java/SwipeKeysCheck.java
 *      java -cp out:<onnxruntime jar> ink.satz.SwipeKeysCheck
 */
public final class SwipeKeysCheck {
    static void near(double want, double got, String what) {
        if (Math.abs(want - got) > 1e-4) throw new AssertionError(what + ": expected " + want + ", got " + got);
        System.out.println("ok  " + what);
    }
    static void same(Object want, Object got, String what) {
        if (!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError(what + ": expected " + want + ", got " + got);
        System.out.println("ok  " + what);
    }

    /** A board as Satz lays it out: rows fill the width, the second row is set in, the third sits between wider side keys. */
    static SwipeKeys board(String[] rows, double[] inset, double width, double rowHeight, double x0, double y0) {
        int n = 0; for (String r : rows) n += r.length();
        char[] letters = new char[n]; float[] cx = new float[n], cy = new float[n];
        int k = 0;
        for (int r = 0; r < rows.length; r++) {
            double pitch = (width - 2 * inset[r]) / rows[r].length();
            for (int i = 0; i < rows[r].length(); i++) {
                letters[k] = rows[r].charAt(i); cx[k] = (float) (x0 + inset[r] + pitch * (i + .5)); cy[k++] = (float) (y0 + rowHeight * (r + .5));
            }
        }
        // The keys arrive in any order.
        for (int i = 0; i < n / 2; i += 2) { int j = n - 1 - i; char c = letters[i]; letters[i] = letters[j]; letters[j] = c; float f = cx[i]; cx[i] = cx[j]; cx[j] = f; f = cy[i]; cy[i] = cy[j]; cy[j] = f; }
        return SwipeKeys.of(letters, cx, cy, n);
    }

    public static void main(String[] a) {
        // QWERTZ, 1080 px wide, 108 px keys, rows 150 px, the keyboard starting 40 px below the strip and 0 px from the left.
        SwipeKeys de = board(new String[]{"qwertzuiop", "asdfghjkl", "yxcvbnm"}, new double[]{0, 54, 162}, 1080, 150, 0, 40);
        same("qwertzuiopasdfghjklyxcvbnm", de.layout, "keys in reading order whatever order they came in");
        near(10, de.width, "ten key widths across"); near(150 / 108.0, de.aspect, "row height over key width");
        near(.5, de.u(54), "q is half a key from the left"); near(.5, de.v(40 + 75), "first row is half a row from the top");
        near(1, de.u(54 + 54), "a sits half a key further in"); near(1.5, de.v(40 + 225), "second row");
        near(2, de.u(162 + 54), "y"); near(2.5, de.v(40 + 375), "third row");
        near(-.2, de.v(40 - 30), "above the letters is a negative row (the finger may wander into the number row)");
        float[] want = SwipeModel.basis(new double[]{.5, 1.5}, new double[]{.5, .5}, 10);
        for (int i = 0; i < want.length; i++) if (Math.abs(want[i] - de.basis[i]) > 1e-6) throw new AssertionError("basis differs at " + i);
        System.out.println("ok  basis is SwipeModel.basis of the key centres");
        same(26 * SwipeModel.ORDER * SwipeModel.ORDER, de.basis.length, "basis has a row per key");

        // The umlaut layout: eleven keys in the first two rows; a board with a margin and with gaps does not change the units.
        SwipeKeys um = board(new String[]{"qwertzuiopü", "asdfghjklöä", "yxcvbnm"}, new double[]{0, 0, 180}, 990, 140, 45, 300);
        same("qwertzuiopüasdfghjklöäyxcvbnm", um.layout, "umlaut keys are keys"); near(11, um.width, "eleven key widths");
        near(.5, um.u(45 + 45), "margin left of the keys does not count"); near(10.5, um.u(45 + 990 - 45), "ü");
        near(140 / 90.0, um.aspect, "aspect with eleven keys");

        // English, three rows as QWERTY.
        SwipeKeys en = board(new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"}, new double[]{0, 54, 162}, 1080, 150, 0, 0);
        same("qwertyuiopasdfghjklzxcvbnm", en.layout, "qwerty");

        // Nothing to work with: no keys, one row, one key.
        same(null, SwipeKeys.of(new char[0], new float[0], new float[0], 0), "no keys");
        same(null, SwipeKeys.of(new char[]{'q', 'w'}, new float[]{50, 150}, new float[]{50, 50}, 2), "a single row");
        same(null, SwipeKeys.of(new char[]{'q', 'a'}, new float[]{50, 100}, new float[]{50, 150}, 2), "a single key in the first row");

        // SwipeWord: the word just swiped, its other readings, and what a taken-back swipe leaves behind.
        SwipeWord w = new SwipeWord();
        same(null, w.word(), "nothing swiped yet");
        same("hallo", w.decoded(list("hallo", "halle", "hello")), "the best word goes in");
        same(list("halle", "hello"), w.others(), "the strip offers the other readings");
        same(true, w.offers("halle")); same(false, w.offers("hallo")); same(false, w.offers("haus"));
        w.chosen("halle");
        same("halle", w.word(), "a reading chosen in the strip replaces the word");
        same(list("hallo", "hello"), w.others(), "the replaced word is offered in its place");
        w.takenBack();
        same(null, w.word(), "backspace takes the swiped word away");
        same("hello", w.decoded(list("hallo", "halle", "hello")), "swiping again right away skips both words that were taken back");
        same(list("hallo", "halle"), w.others(), "they stay within reach in the strip, after the fresh readings");
        w.takenBack();
        same("hallo", w.decoded(list("hallo", "halle", "hello")), "every reading taken back: the best one goes in again, a swipe never ends in nothing");
        w.left();
        same(null, w.word(), "typing on ends the swiped word"); same(list(), w.others(), "and its readings");
        same(false, w.offers("halle"));
        w.decoded(list("hallo")); w.takenBack(); w.left();
        same("hallo", w.decoded(list("hallo", "halle")), "after anything else the taken-back words are forgotten");
        w = new SwipeWord(); w.decoded(list("hallo", "halle")); w.takenBack(); w.decoded(list("welt", "wert"));
        same("hallo", w.decoded(list("hallo", "halle")), "a swipe that was kept ends the skipping");
        // The geometry: a finger straight through h, e, u, t, e lies on the way of "heute" and far from that of "here".
        SwipeDecoder words = new SwipeDecoder(new String[]{"heute", "here", "h", "über"}, null, de.layout);
        SwipeTrace line = new SwipeTrace(); double clock = 0;
        for (char c : "heute".toCharArray()) { int k = de.layout.indexOf(c); line.add(de.cu[k], de.cv[k], clock); clock += 300; }
        float[] f = line.features(de.aspect, de.width);
        near(0, words.away(f, de.width, de.cu, de.cv, "heute", false), "a swipe along a word's own way is no way off it");
        near(0, words.away(f, de.width, de.cu, de.cv, "heute", true), "nor in squares");
        if (words.away(f, de.width, de.cu, de.cv, "here", false) < 1) throw new AssertionError("\"here\" turns three keys before the finger did: " + words.away(f, de.width, de.cu, de.cv, "here", false));
        System.out.println("ok  a word that turns elsewhere lies more than a key width off");
        double one = words.away(f, de.width, de.cu, de.cv, "h", false);
        if (!(one > 1 && one < 6)) throw new AssertionError("a word of one key is its key: " + one);
        System.out.println("ok  a word of one key is measured from that key");
        same(Double.POSITIVE_INFINITY, words.away(f, de.width, de.cu, de.cv, "h1", false), "a word no swipe can mean");
        near(words.away(f, de.width, de.cu, de.cv, "uber", false), words.away(f, de.width, de.cu, de.cv, "über", false), "ü without a key of its own lies on u");
        w = new SwipeWord(); w.decoded(list("hallo", "halle")); w.takenBack(); w.decoded(list("welt", "wert")); w.takenBack();
        same("wert", w.decoded(list("hallo", "welt", "wert")), "swipe, take back, swipe, take back: all words seen on the way are skipped");
        same(null, new SwipeWord().decoded(list()), "a swipe without a word");
        w = new SwipeWord(); w.decoded(list("Hallo", "Halle")); w.takenBack();
        same("halle", w.decoded(list("hallo", "halle")), "skipping ignores case");
        w.takenBack(); w.takenBack();
        same(null, w.word(), "taking back twice is harmless");
        System.out.println("all checks passed");
    }
    static void same(boolean want, boolean got) { same(want, got, "offers"); }
    static List<String> list(String... s) { return Arrays.asList(s); }
}
