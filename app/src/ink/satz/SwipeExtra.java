package ink.satz;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * German words the lexicon lacks, for swiping only (assets/swipe-extra.txt, docs/research/swipe-komposita.md): the
 * rest of the same frequency list lex.pack comes from (wordfreq 3.1.1 large_de, CC BY-SA 4.0), words of at least
 * MIN_LETTERS letters with a Zipf frequency of at least MIN_ZIPF, without spellings whose ß or umlaut form is more
 * frequent. Many are joined words ("Apothekenmuseum") and forms of words the lexicon has. They are real words of a
 * large count, so a swipe can mean them; none is ever made up from parts. Typing and the strip while typing never see
 * them. Kept as one string with offsets, not one object per word.
 */
final class SwipeExtra {
    static final String ASSET = "swipe-extra.txt";
    /** Chosen on half A of the German dev swipes (swipe-5 dev) and confirmed once on held-out swipes (heliswipe1 500-999). */
    static final double MIN_ZIPF = 1.5;
    static final int MIN_LETTERS = 6;
    /** ln of what an extra word's frequency counts for against a lexicon word's share in the context scores: the
     *  context model has never seen it, so it counts a hundredth of its plain frequency. */
    static final double SHARE = Math.log(.01);
    static final SwipeExtra NONE = new SwipeExtra("", new int[]{0}, new double[0]);

    private final String text;
    private final int[] start;
    /** ln of the share each word stands in with (frequency times SHARE). */
    final double[] weight;

    private SwipeExtra(String text, int[] start, double[] weight) { this.text = text; this.start = start; this.weight = weight; }

    int size() { return weight.length; }

    String word(int i) { return text.substring(start[i], start[i + 1]); }

    /** Lines "word TAB Zipf frequency"; words below the limits are left out. A broken file gives NONE. */
    static SwipeExtra load(InputStream in) {
        return load(in, MIN_ZIPF, MIN_LETTERS, SHARE);
    }

    /** The same with other limits (the replays compare them on dev). */
    static SwipeExtra load(InputStream in, double minZipf, int minLetters, double share) {
        StringBuilder text = new StringBuilder(1 << 21);
        int[] start = new int[1 << 16];
        double[] weight = new double[1 << 16];
        int n = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
            for (String line; (line = r.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab < 0 || tab < minLetters) continue;
                double zipf = Double.parseDouble(line.substring(tab + 1));
                if (zipf < minZipf) continue;
                if (n + 1 >= start.length) { start = java.util.Arrays.copyOf(start, start.length * 2); weight = java.util.Arrays.copyOf(weight, weight.length * 2); }
                start[n] = text.length(); text.append(line, 0, tab);
                weight[n++] = (zipf - 9) * Math.log(10) + share;
            }
        } catch (IOException | RuntimeException broken) {
            return NONE;
        }
        start[n] = text.length();
        return new SwipeExtra(text.toString(), java.util.Arrays.copyOf(start, n + 1), java.util.Arrays.copyOf(weight, n));
    }
}
