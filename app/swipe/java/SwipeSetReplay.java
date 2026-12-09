package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Desktop replay of a recorded swipe set (gbswipe.py / heliswipe.py format, one JSON object per line: word, context,
 * trace as [u, v, ms] in key units) through the keyboard's own chain: SwipeTrace.features, swipe.onnx (SwipeModel),
 * SwipeWords.read on Satz's QWERTZ key centres without the umlaut row. No emulator, no Gboard; for paired runs of two
 * word lists on the same set (docs/research/swipe-komposita.md). Prints per case: place of the meant word among the
 * readings (-1: not among them), whether the first reading is an extra word, nanos of the reading.
 *
 * Usage: java ink.satz.SwipeSetReplay <set.jsonl> <from> <to> [-Dbench.extra=file,zmin,beta,minlen,gate] [-Dbench.show=<file>]
 * Without -Dbench.extra the extra words stay out; the app's own setting is -Dbench.extra=app/assets/swipe-extra.txt,1.5,0.01,6.
 * The set and the show file hold words of the data and stay out of the repository.
 */
public final class SwipeSetReplay {
    static final String LAYOUT = "qwertzuiopasdfghjklyxcvbnm";
    static final double ASPECT = 1.4, WIDTH = 10;

    public static void main(String[] a) throws Exception {
        double[] u = new double[LAYOUT.length()], v = new double[LAYOUT.length()];
        for (int i = 0; i < LAYOUT.length(); i++) {
            int row = i < 10 ? 0 : i < 19 ? 1 : 2, col = i < 10 ? i : i < 19 ? i - 10 : i - 19;
            u[i] = (row == 0 ? .5 : row == 1 ? 1 : 2) + col; v[i] = row + .5;
        }
        float[] basis = SwipeModel.basis(u, v, WIDTH);
        SwipeExtra extraWords = SwipeExtra.NONE; double extraEnglish = SwipeWords.EXTRA_ENGLISH;
        if (System.getProperty("bench.extra") != null) {   // file,zmin,beta,minlen[,English share up to which they take part]
            String[] e = System.getProperty("bench.extra").split(",");
            try (InputStream f = new FileInputStream(e[0])) { extraWords = SwipeExtra.load(f, Double.parseDouble(e[1]), Integer.parseInt(e[3]), Math.log(Double.parseDouble(e[2]))); }
            System.err.println("extra words: " + extraWords.size()); if (e.length > 4) extraEnglish = Double.parseDouble(e[4]);
        }
        Set<String> extra = new HashSet<>();
        for (int i = 0; i < extraWords.size(); i++) extra.add(extraWords.word(i));
        SwipeWords.Tuning tuning = new SwipeWords.Tuning(); tuning.extraEnglish = extraEnglish;
        int from = Integer.parseInt(a[1]), to = Integer.parseInt(a[2]);
        List<String> lines = Files.readAllLines(Paths.get(a[0]), StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(), show = System.getProperty("bench.show") == null ? null : new StringBuilder();
        SwipeModel model;
        try (InputStream f = new FileInputStream("app/assets/swipe.onnx")) { model = SwipeModel.open(f); }
        if (model == null) throw new IllegalStateException("swipe.onnx did not load");
        try (Predictor predictor = new Predictor(new android.content.Context(), false)) {
            predictor.enableNeural(new android.content.Context());
            SwipeWords reader = new SwipeWords(predictor, SwipeWords.WIDE, extraWords);
            for (int n = from; n < to && n < lines.size(); n++) {
                String line = lines.get(n);
                String word = field(line, "word"), context = field(line, "context");
                SwipeTrace trace = new SwipeTrace();
                int at = line.indexOf("\"trace\":[") + 9;
                for (String point : line.substring(at, line.indexOf("]]", at) + 1).split("\\],\\[")) {
                    String[] p = point.replace("[", "").replace("]", "").split(",");
                    trace.add(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
                }
                float[] features = trace.features(ASPECT, WIDTH);
                float[] steps = model.steps(features, basis);
                predictor.context(context);
                long t0 = System.nanoTime();
                List<String> found = reader.read(steps, LAYOUT, false, tuning, context, features, WIDTH, u, v);
                long nanos = System.nanoTime() - t0;
                String want = Predictor.fold(word);
                int place = -1;
                for (int i = 0; i < found.size() && place < 0; i++) if (Predictor.fold(Predictor.norm(found.get(i))).equals(want)) place = i;
                boolean firstExtra = !found.isEmpty() && extra.contains(found.get(0).toLowerCase(Locale.ROOT));
                out.append(n).append('\t').append(place).append('\t').append(firstExtra ? 1 : 0).append('\t').append(predictor.lexiconId(want) >= 0 ? 1 : 0).append('\t').append(nanos).append('\n');
                if (show != null) show.append(word).append('\t').append(String.join(",", found.subList(0, Math.min(3, found.size())))).append('\n');
            }
        }
        System.out.print(out);
        if (show != null) Files.write(Paths.get(System.getProperty("bench.show")), show.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String field(String json, String name) {
        int at = json.indexOf("\"" + name + "\":\"");
        if (at < 0) return "";
        at += name.length() + 4;
        return json.substring(at, json.indexOf('"', at));
    }
}
