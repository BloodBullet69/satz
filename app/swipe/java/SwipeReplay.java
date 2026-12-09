package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Desktop replay of swiped words in their sentences: step probabilities written by train.py --emit go through
 * SwipeWords.read with the words before them as context, as the keyboard will call it. For every swipe and every
 * context weight it prints the place of the meant word among the results (-1: not among them) and the time.
 * replay.py writes the panel and counts; no text is written to the results.
 *
 * Usage: java ink.satz.SwipeReplay <emit dir> <split> <panel.tsv> <W,W,...>     (-Dbench.english=1: English only,
 *        -Dbench.bonus=<B>: another bonus per key than SwipeWords.KEYS, -Dbench.shape=<S>: the weight of the
 *        geometry, with <split>.trace and centres.tsv of train.py --emit, -Dbench.square=1: squared distances,
 *        -Dbench.wide=1|0: with or without the words the lexicon has only from its sentences (SwipeWords.WIDE),
 *        -Dbench.language=<L>[,<floor>[,<words>]]: weight of the sentence's language (SwipeWords.LANGUAGE),
 *        -Dbench.languages=<L,floor,words>;...: several of these in one run, the places of each setting in turn,
 *        -Dbench.show=<file>: for looking at single swipes, the meant word and the first three readings of every
 *        line with the last weight; the file holds words of the data and stays out of the repository)
 * After the places of a line: whether the meant word is in the lexicon, and the time of the first weight's reading of
 * the first setting; with several -Dbench.languages settings then that time for each setting. The settings take turns
 * at reading a swipe first (row by row), so that each gets the cold first reading equally often.
 * Panel lines: row in the emit file, layout name, meant word, context, and optionally the text before the swipe for
 * its language (SwipeWords.read's before; without it the context stands for it). Rows must come in ascending order.
 */
public final class SwipeReplay {
    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        Map<String, String> layouts = new HashMap<>();
        for (String line : Files.readAllLines(dir.resolve("layouts.tsv"), StandardCharsets.UTF_8)) { String[] p = line.split("\t"); if (p.length == 2) layouts.put(p[0], p[1]); }
        double[] weights = Arrays.stream(a[3].split(",")).mapToDouble(Double::parseDouble).toArray();
        boolean english = "1".equals(System.getProperty("bench.english")), neural = !"0".equals(System.getProperty("bench.neural"));
        double bonus = Double.parseDouble(System.getProperty("bench.bonus", String.valueOf(SwipeWords.KEYS)));
        double shape = Double.parseDouble(System.getProperty("bench.shape", String.valueOf(SwipeWords.SHAPE)));
        boolean square = System.getProperty("bench.square") == null ? SwipeWords.SHAPE_SQUARE : "1".equals(System.getProperty("bench.square"));
        String[] tongue = System.getProperty("bench.language", String.valueOf(SwipeWords.LANGUAGE)).split(",");
        SwipeWords.Tuning tuning = new SwipeWords.Tuning();
        tuning.keys = bonus; tuning.shape = shape; tuning.square = square;
        tuning.language = Double.parseDouble(tongue[0]); if (tongue.length > 1) tuning.languageFloor = Double.parseDouble(tongue[1]); if (tongue.length > 2) tuning.languageWords = Integer.parseInt(tongue[2]);
        // -Dbench.languages=L,floor,words;L,floor,words;...: every setting of the language in one run, its places before the next
        List<double[]> tongues = new ArrayList<>();
        if (System.getProperty("bench.languages") == null) tongues.add(null);
        else for (String one : System.getProperty("bench.languages").split(";")) { String[] p = one.split(","); tongues.add(new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])}); }
        Map<String, double[][]> centres = new HashMap<>();   // layout name -> {{width}, u, v}
        if (shape != 0) for (String line : Files.readAllLines(dir.resolve("centres.tsv"), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t"); if (p.length != 3) continue;
            String[] c = p[2].split(";"); double[] u = new double[c.length], v = new double[c.length];
            for (int i = 0; i < c.length; i++) { String[] uv = c[i].split(","); u[i] = Double.parseDouble(uv[0]); v[i] = Double.parseDouble(uv[1]); }
            centres.put(p[0], new double[][]{{Double.parseDouble(p[1])}, u, v});
        }
        SwipeExtra extraWords = SwipeExtra.NONE; double extraEnglish = SwipeWords.EXTRA_ENGLISH;
        if (System.getProperty("bench.extra") != null) {   // file,zmin,beta,minlen[,English share up to which they take part]
            String[] e = System.getProperty("bench.extra").split(",");
            try (InputStream f = new FileInputStream(e[0])) { extraWords = SwipeExtra.load(f, Double.parseDouble(e[1]), Integer.parseInt(e[3]), Math.log(Double.parseDouble(e[2]))); }
            System.err.println("extra words: " + extraWords.size()); if (e.length > 4) extraEnglish = Double.parseDouble(e[4]);
        }
        StringBuilder out = new StringBuilder(), show = System.getProperty("bench.show") == null ? null : new StringBuilder();
        try (Predictor predictor = new Predictor(new android.content.Context(), english);
             BufferedReader panel = Files.newBufferedReader(Paths.get(a[2]), StandardCharsets.UTF_8);
             DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[1] + ".emit").toFile()), 1 << 22));
             DataInputStream traces = shape != 0 ? new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[1] + ".trace").toFile()), 1 << 22)) : null) {
            if (neural) {
                predictor.enableNeural(new android.content.Context());
                if (!predictor.neural()) throw new IllegalStateException("neural context model did not load");
            }
            boolean wide = System.getProperty("bench.wide") == null ? SwipeWords.WIDE : "1".equals(System.getProperty("bench.wide"));
            SwipeWords reader = new SwipeWords(predictor, wide, extraWords); tuning.extraEnglish = extraEnglish;
            if (in.readInt() != 0x53574950) throw new IOException("not an emit file");
            int count = in.readInt(), steps = in.readInt(), keys = in.readInt(), width = keys + 1, at = 0;
            byte[] raw = new byte[steps * width * 4]; float[] row = new float[steps * width];
            float[] trace = null; byte[] rawTrace = null;
            if (shape != 0) {
                if (traces.readInt() != 0x53575452 || traces.readInt() != count || traces.readInt() != SwipeTrace.POINTS || traces.readInt() != SwipeTrace.FEATURES) throw new IOException("trace file does not belong to the emit file");
                trace = new float[SwipeTrace.POINTS * SwipeTrace.FEATURES]; rawTrace = new byte[trace.length * 4];
            }
            int lines = 0;
            for (String line; (line = panel.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                int want = Integer.parseInt(f[0]);
                if (want >= count) throw new IOException("panel row beyond the emit file");
                while (at <= want) { in.readFully(raw); if (shape != 0) traces.readFully(rawTrace); at++; }
                java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(row);
                double[][] c = shape != 0 ? centres.get(f[1]) : null;
                if (shape != 0) { if (c == null) throw new IOException("no centres for layout " + f[1]); java.nio.ByteBuffer.wrap(rawTrace).asFloatBuffer().get(trace); }
                String layout = layouts.get(f[1]);
                int k = layout.length();
                float[] lp = new float[steps * (k + 1)];
                for (int t = 0; t < steps; t++) System.arraycopy(row, t * width, lp, t * (k + 1), k + 1);
                predictor.context(f[3]);
                if (neural && !predictor.neural()) throw new IllegalStateException("neural context model was switched off");
                String target = Predictor.fold(f[2]), before = f.length > 4 ? f[4] : f[3];
                int nt = tongues.size(), first = lines % nt;   // the settings in turn, each one first as often: the first reading of a swipe runs cold
                int[][] places = new int[nt][weights.length]; long[] nanos = new long[nt]; String shown = null;
                for (int j = 0; j < nt; j++) { int ti = (first + j) % nt; double[] t = tongues.get(ti);
                    for (int wi = 0; wi < weights.length; wi++) { double w = weights[wi];
                    tuning.context = w; tuning.shape = c == null ? 0 : shape;
                    if (t != null) { tuning.language = t[0]; tuning.languageFloor = t[1]; tuning.languageWords = (int) t[2]; }
                    long t0 = System.nanoTime();
                    List<String> found = c == null ? reader.read(lp, layout, false, tuning, before, null, 0, null, null) : reader.read(lp, layout, false, tuning, before, trace, c[0][0], c[1], c[2]);
                    if (wi == 0) nanos[ti] = System.nanoTime() - t0;
                    int place = -1;
                    for (int i = 0; i < found.size() && place < 0; i++) if (Predictor.fold(Predictor.norm(found.get(i))).equals(target)) place = i;
                    places[ti][wi] = place;
                    if (show != null && wi == weights.length - 1 && ti == nt - 1) shown = f[2] + '\t' + String.join(",", found.subList(0, Math.min(3, found.size()))) + '\n';
                } }
                for (int[] p : places) for (int place : p) out.append(place).append('\t');
                if (shown != null) show.append(shown);
                out.append(predictor.lexiconId(f[2]) >= 0 ? 1 : 0).append('\t').append(nanos[0]);
                if (nt > 1) for (long n : nanos) out.append('\t').append(n);
                out.append('\n'); lines++;
                if (out.length() > 1 << 16) { System.out.print(out); out.setLength(0); }
            }
        }
        System.out.print(out);
        if (show != null) Files.write(Paths.get(System.getProperty("bench.show")), show.toString().getBytes(StandardCharsets.UTF_8));
    }
}
