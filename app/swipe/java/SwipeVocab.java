package ink.satz;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Which words a swipe can bring: the words SwipeWords.ready() takes into use (the lexicon with WIDE, without stretched
 *  spellings; of an ß/ss pair that ready() joins, the other spelling counts as available through its twin), whether the
 *  lexicon weights the word and its English share from lang.share. Built and run by vocab.py; app code stays untouched.
 *  Usage: SwipeVocab <out.tsv> [<words.txt>] - without a list every lexicon word. Columns: word, in_lexicon, available,
 *  via_twin, weighted, english_share. */
public final class SwipeVocab {
    public static void main(String[] a) throws Exception {
        try (Predictor predictor = new Predictor(new android.content.Context(), false)) {
            String[] words = predictor.lexicon();
            boolean[] use = new boolean[words.length];
            for (int i = 0; i < use.length; i++) use[i] = (predictor.weighted(i) || SwipeWords.WIDE && predictor.corpus(i) > 0) && !SwipeWords.stretched(words[i]);
            int[] twin = new int[words.length];
            java.util.Arrays.fill(twin, -1);
            if (SwipeWords.WIDE) for (int i = 0; i < use.length; i++) {           // as in SwipeWords.ready()
                if (!use[i] || words[i].indexOf('ß') < 0) continue;
                int other = predictor.lexiconId(words[i].replace("ß", "ss"));
                if (other < 0 || !use[other]) continue;
                double sharp = predictor.corpus(i), plain = predictor.corpus(other);
                if (sharp >= 3 * plain) { twin[i] = other; use[other] = false; } else if (plain >= 3 * sharp) { twin[other] = i; use[i] = false; }
            }
            boolean[] viaTwin = new boolean[words.length];
            for (int i = 0; i < words.length; i++) if (twin[i] >= 0 && use[i]) viaTwin[twin[i]] = true;
            byte[] share = null;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream("app/assets/lang.share")))) {
                if (in.readInt() == words.length) { share = new byte[words.length]; in.readFully(share); }
            }
            if (share == null) throw new IllegalStateException("lang.share does not belong to lex.pack");
            List<String> want = new ArrayList<>();
            if (a.length > 1) for (String w : Files.readAllLines(Paths.get(a[1]), StandardCharsets.UTF_8)) { if (!w.isEmpty()) want.add(Predictor.norm(w)); }
            else java.util.Collections.addAll(want, words);
            StringBuilder out = new StringBuilder();
            for (String w : want) {
                int i = predictor.lexiconId(w);
                boolean in = i >= 0;
                out.append(w).append('\t').append(in ? 1 : 0).append('\t').append(in && (use[i] || viaTwin[i]) ? 1 : 0).append('\t').append(in && viaTwin[i] ? 1 : 0)
                   .append('\t').append(in && predictor.weighted(i) ? 1 : 0).append('\t').append(in ? String.format(java.util.Locale.ROOT, "%.4f", Predictor.share(share[i] & 0xff)) : "").append('\n');
            }
            Files.write(Paths.get(a[0]), out.toString().getBytes(StandardCharsets.UTF_8));
        }
    }
}
