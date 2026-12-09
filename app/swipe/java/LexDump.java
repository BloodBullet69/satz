package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Writes every lexicon word with its weight flags (word, weighted, corpus, capital, English share, stretched), for
 *  app/swipe/tools/extra_words.py. Only words of lex.pack, nothing of any data set. */
public final class LexDump {
    public static void main(String[] a) throws Exception {
        try (Predictor p = new Predictor(new android.content.Context(), false);
             PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(a[0]), StandardCharsets.UTF_8))) {
            String[] ws = p.lexicon();
            for (int i = 0; i < ws.length; i++)
                w.println(ws[i] + "\t" + (p.weighted(i) ? 1 : 0) + "\t" + p.corpus(i) + "\t" + (p.capital(i) ? 1 : 0) + "\t" + p.english(i) + "\t" + (SwipeWords.stretched(ws[i]) ? 1 : 0));
        }
    }
}
