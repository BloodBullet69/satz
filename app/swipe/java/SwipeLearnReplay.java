package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Desktop replay of learning from the strip after a swipe (learn_replay.py): a swipe read wrongly whose meant word
 * stands among the first three readings is the case where the writer taps the word in the strip. SatzIME then counts
 * it in the memory as chosen (WordMemory.Origin.CHOSEN, SatzIME.replaceSwipe). Here the same happens in a real
 * WordMemory (on a temporary path; the replay never writes the file), and then
 *   - the same swipe is read again in the same sentence ("again"),
 *   - another swipe of the same word is read in its own sentence ("other"),
 *   - swipes of other words that had the learned word among their first three readings and were read right are read
 *     again ("near"): a word learned must not take their place.
 * Each case starts from the same memory: empty, or with the writer's background (-Dlearn.background=<file>, one
 * word per line with the case's language, its cue and the word, written TYPED before every case of that language).
 * Prints per case: where the word is (lexicon, extra word of SwipeExtra, other), place again, other, before and after
 * (-1 not among the readings), then near: count right before, count right after, then the time in ns of reading the
 * same swipe before and after. No words are printed.
 *
 * Usage: java ink.satz.SwipeLearnReplay <emit dir> <split> <panel.tsv> <cases.tsv>
 *   panel: row, layout, meant word, context, text before (ascending rows); cases: teach row, other row (or -1), near rows
 *   (comma separated), language of the case (D or E)
 *   -Dlearn.origin=CHOSEN|TYPED|...: how the tapped word is counted; -Dlearn.times=N: how often (default 1);
 *   -Dlearn.pair=1: the idea of a remembered mix-up (see pairFrom), in the replay only; -Dlearn.extraOwn=1: the memory
 *   knows the swipe-only words (WordMemory.extra); -Dlearn.after=N: N words of the history typed after the taps
 */
public final class SwipeLearnReplay {
    static final class Swipe { String layout, target, context, before; float[] lp, trace; }

    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        Map<String, String> layouts = new HashMap<>();
        for (String line : Files.readAllLines(dir.resolve("layouts.tsv"), StandardCharsets.UTF_8)) { String[] p = line.split("\t"); if (p.length == 2) layouts.put(p[0], p[1]); }
        Map<String, double[][]> centres = new HashMap<>();
        for (String line : Files.readAllLines(dir.resolve("centres.tsv"), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t"); if (p.length != 3) continue;
            String[] c = p[2].split(";"); double[] u = new double[c.length], v = new double[c.length];
            for (int i = 0; i < c.length; i++) { String[] uv = c[i].split(","); u[i] = Double.parseDouble(uv[0]); v[i] = Double.parseDouble(uv[1]); }
            centres.put(p[0], new double[][]{{Double.parseDouble(p[1])}, u, v});
        }
        Map<Integer, Swipe> swipes = new HashMap<>();
        try (BufferedReader panel = Files.newBufferedReader(Paths.get(a[2]), StandardCharsets.UTF_8);
             DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[1] + ".emit").toFile()), 1 << 22));
             DataInputStream traces = new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[1] + ".trace").toFile()), 1 << 22))) {
            if (in.readInt() != 0x53574950) throw new IOException("not an emit file");
            int count = in.readInt(), steps = in.readInt(), keys = in.readInt(), width = keys + 1, at = 0;
            if (traces.readInt() != 0x53575452 || traces.readInt() != count || traces.readInt() != SwipeTrace.POINTS || traces.readInt() != SwipeTrace.FEATURES) throw new IOException("trace file does not belong to the emit file");
            byte[] raw = new byte[steps * width * 4], rawTrace = new byte[SwipeTrace.POINTS * SwipeTrace.FEATURES * 4]; float[] row = new float[steps * width];
            for (String line; (line = panel.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                int want = Integer.parseInt(f[0]);
                while (at <= want) { in.readFully(raw); traces.readFully(rawTrace); at++; }
                Swipe s = new Swipe(); s.layout = f[1]; s.target = f[2]; s.context = f[3]; s.before = f[4];
                java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(row);
                int k = layouts.get(f[1]).length();
                s.lp = new float[steps * (k + 1)];
                for (int t = 0; t < steps; t++) System.arraycopy(row, t * width, s.lp, t * (k + 1), k + 1);
                s.trace = new float[SwipeTrace.POINTS * SwipeTrace.FEATURES]; java.nio.ByteBuffer.wrap(rawTrace).asFloatBuffer().get(s.trace);
                swipes.put(want, s);
            }
        }
        WordMemory.Origin origin = WordMemory.Origin.valueOf(System.getProperty("learn.origin", "CHOSEN"));
        int times = Integer.parseInt(System.getProperty("learn.times", "1"));
        boolean pair = "1".equals(System.getProperty("learn.pair"));
        Map<String, List<String[]>> background = new HashMap<>();   // per language of the cases
        if (System.getProperty("learn.background") != null)
            for (String line : Files.readAllLines(Paths.get(System.getProperty("learn.background")), StandardCharsets.UTF_8)) { String[] p = line.split("\t"); if (p.length == 3) background.computeIfAbsent(p[0], k -> new ArrayList<>()).add(new String[]{p[1], p[2]}); }
        File file = File.createTempFile("swipe-learn", ".v1"); file.delete();
        StringBuilder out = new StringBuilder();
        try (Predictor predictor = new Predictor(new android.content.Context(), false)) {
            predictor.enableNeural(new android.content.Context());
            if (!predictor.neural()) throw new IllegalStateException("neural context model did not load");
            SwipeExtra extra = extra();
            SwipeWords reader = new SwipeWords(predictor, SwipeWords.WIDE, extra);
            Set<String> extraWords = new HashSet<>();
            for (int i = 0; i < extra.size(); i++) extraWords.add(Predictor.fold(extra.word(i)));
            WordMemory memory = new WordMemory(new android.util.AtomicFile(file));
            memory.lexicon(predictor::lexiconId);
            if (Boolean.getBoolean("learn.extraOwn")) memory.extra(extra::contains);   // as SatzIME.loadSwipe: a swipe-only word chosen twice stays
            int after = Integer.getInteger("learn.after", 0);   // words typed after the taps (from the case's history, in turn), before reading again
            for (String line : Files.readAllLines(Paths.get(a[3]), StandardCharsets.UTF_8)) {
                String[] f = line.split("\t", -1);
                Swipe teach = swipes.get(Integer.parseInt(f[0])), other = Integer.parseInt(f[1]) < 0 ? null : swipes.get(Integer.parseInt(f[1]));
                List<Swipe> near = new ArrayList<>();
                if (f.length > 2 && !f[2].isEmpty()) for (String n : f[2].split(",")) near.add(swipes.get(Integer.parseInt(n)));
                pairFrom = null;   // no pair of an earlier case in this case's readings before
                memory.clear(); for (String[] b : background.getOrDefault(f.length > 3 ? f[3] : "", Collections.emptyList())) memory.observe(b[0], b[1], WordMemory.Origin.TYPED, WordMemory.Field.CHAT); memory.drain();
                predictor.personal(memory.view(), Collections.emptySet(), false);
                long t0 = System.nanoTime(); int againBefore = place(predictor, reader, teach, layouts, centres); long timeBefore = System.nanoTime() - t0;
                int otherBefore = other == null ? -2 : place(predictor, reader, other, layouts, centres);
                boolean[] nearBefore = new boolean[near.size()];
                for (int i = 0; i < near.size(); i++) nearBefore[i] = place(predictor, reader, near.get(i), layouts, centres) == 0;
                String[] words = teach.context.isEmpty() ? new String[0] : teach.context.split(" ");
                String cue = words.length == 0 ? WordMemory.START : words[words.length - 1];
                if (pair) { predictor.context(teach.context); double[][] c = centres.get(teach.layout);
                    List<String> read = reader.read(teach.lp, layouts.get(teach.layout), false, new SwipeWords.Tuning(), teach.before, teach.trace, c[0][0], c[1], c[2]);
                    String first = read.isEmpty() ? null : Predictor.fold(Predictor.norm(read.get(0)));
                    if (first != null && !first.equals(Predictor.fold(teach.target))) { pairFrom = first; pairTo = Predictor.fold(teach.target); } }
                for (int t = 0; t < times; t++) memory.observe(cue, teach.target, origin, WordMemory.Field.CHAT);
                List<String[]> history = background.getOrDefault(f.length > 3 ? f[3] : "", Collections.emptyList());
                for (int k = 0; k < after && !history.isEmpty(); k++) { String[] b = history.get(k % history.size()); memory.observe(b[0], b[1], WordMemory.Origin.TYPED, WordMemory.Field.CHAT); }
                memory.drain();
                predictor.personal(memory.view(), Collections.emptySet(), false);
                t0 = System.nanoTime(); int againAfter = place(predictor, reader, teach, layouts, centres); long timeAfter = System.nanoTime() - t0;
                int otherAfter = other == null ? -2 : place(predictor, reader, other, layouts, centres);
                int right = 0, still = 0;
                for (int i = 0; i < near.size(); i++) if (nearBefore[i]) { right++; still += place(predictor, reader, near.get(i), layouts, centres) == 0 ? 1 : 0; }
                out.append(predictor.lexiconId(teach.target) >= 0 ? "lexicon" : extraWords.contains(Predictor.fold(teach.target)) ? "extra" : "other").append('\t').append(againBefore).append('\t').append(againAfter).append('\t').append(otherBefore).append('\t').append(otherAfter).append('\t').append(right).append('\t').append(still).append('\t').append(timeBefore).append('\t').append(timeAfter).append('\n');
            }
            memory.clear(); memory.drain();
        } finally { file.delete(); new File(file + ".bak").delete(); new File(file + ".new").delete(); }
        System.out.print(out);
        System.exit(0);   // the memory's thread
    }

    static SwipeExtra extra() throws IOException {
        String[] e = System.getProperty("bench.extra", "app/assets/swipe-extra.txt,1.5,0.01,6").split(",");
        try (InputStream f = new FileInputStream(e[0])) { return SwipeExtra.load(f, Double.parseDouble(e[1]), Integer.parseInt(e[3]), Math.log(Double.parseDouble(e[2]))); }
    }

    /** An idea tried in the replay only (-Dlearn.pair=1): the memory also keeps "read as A, B chosen", and a later swipe
     *  read as A with B among its readings shows B first. */
    static String pairFrom, pairTo;

    static int place(Predictor predictor, SwipeWords reader, Swipe s, Map<String, String> layouts, Map<String, double[][]> centres) {
        predictor.context(s.context);
        double[][] c = centres.get(s.layout);
        List<String> found = new ArrayList<>(reader.read(s.lp, layouts.get(s.layout), false, new SwipeWords.Tuning(), s.before, s.trace, c[0][0], c[1], c[2]));
        if (pairFrom != null && !found.isEmpty() && Predictor.fold(Predictor.norm(found.get(0))).equals(pairFrom))
            for (int i = 1; i < found.size(); i++) if (Predictor.fold(Predictor.norm(found.get(i))).equals(pairTo)) { found.add(0, found.remove(i)); break; }
        String target = Predictor.fold(s.target);
        for (int i = 0; i < found.size(); i++) if (Predictor.fold(Predictor.norm(found.get(i))).equals(target)) return i;
        return -1;
    }
}
