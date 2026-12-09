package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Desktop benchmark of the swipe word search (SwipeDecoder) on step probabilities written by train.py --emit.
 * Word weight here is the lexicon prior only (no sentence context): score = fit of the keys + W · ln prior.
 * Every W of the list is evaluated on the same search result (the 64 best fits), so the figures are paired.
 * With a third list, a bonus B per key of the word is added (fit + W · ln prior + B · keys) and every pair W, B is
 * evaluated; "weights" and "bonus" in the result then name the pairs in order.
 * With a fourth list, S times the way the swipe runs off the word's own line (SwipeDecoder.away, the model input of
 * train.py --emit in <split>.trace and the key centres in centres.tsv) is taken off, and every triple W, B, S is
 * evaluated; -Dbench.square=1 takes the mean of the squared distances.
 * Only counts are written; the swipes are the public FUTO dataset.
 *
 * Usage: java ink.satz.SwipeBench <lex.pack> <emit dir> <split> <out.json> [W,W,...] [B,B,...] [S,S,...]
 */
public final class SwipeBench {
    public static void main(String[] a) throws Exception {
        String[] words; float[] prior;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(a[0]), 1 << 20))) {
            int n = in.readInt(); words = new String[n];
            for (int i = 0; i < n; i++) { byte[] b = new byte[in.readUnsignedShort()]; in.readBoolean(); in.readFully(b); words[i] = new String(b, StandardCharsets.UTF_8); }
            prior = new float[n];
            for (int i = 0; i < n; i++) in.readFloat();
            for (int i = 0; i < n; i++) prior[i] = in.readFloat();
        }
        boolean[] use = new boolean[words.length];
        for (int i = 0; i < use.length; i++) use[i] = prior[i] > 0;
        Path dir = Paths.get(a[1]);
        Map<String, String> layouts = new HashMap<>();
        for (String line : Files.readAllLines(dir.resolve("layouts.tsv"), StandardCharsets.UTF_8)) { String[] p = line.split("\t"); if (p.length == 2) layouts.put(p[0], p[1]); }
        List<String> meta = Files.readAllLines(dir.resolve(a[2] + ".tsv"), StandardCharsets.UTF_8);
        double[] ws = Arrays.stream((a.length > 4 ? a[4] : "0,0.25,0.5,0.75,1,1.25,1.5").split(",")).mapToDouble(Double::parseDouble).toArray();
        double[] bs = Arrays.stream((a.length > 5 ? a[5] : "0").split(",")).mapToDouble(Double::parseDouble).toArray();
        double[] ss = Arrays.stream((a.length > 6 ? a[6] : "0").split(",")).mapToDouble(Double::parseDouble).toArray();
        double[] weights = new double[ws.length * bs.length * ss.length], bonus = new double[weights.length], shape = new double[weights.length];
        for (int i = 0; i < weights.length; i++) { weights[i] = ws[i / (bs.length * ss.length)]; bonus[i] = bs[i / ss.length % bs.length]; shape[i] = ss[i % ss.length]; }
        boolean geometry = ss.length > 1 || ss[0] != 0, square = "1".equals(System.getProperty("bench.square"));
        Map<String, double[][]> centres = new HashMap<>();   // layout name -> {{width}, u, v}
        if (geometry) for (String line : Files.readAllLines(dir.resolve("centres.tsv"), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t"); if (p.length != 3) continue;
            String[] c = p[2].split(";"); double[] u = new double[c.length], v = new double[c.length];
            for (int i = 0; i < c.length; i++) { String[] uv = c[i].split(","); u[i] = Double.parseDouble(uv[0]); v[i] = Double.parseDouble(uv[1]); }
            centres.put(p[0], new double[][]{{Double.parseDouble(p[1])}, u, v});
        }
        int[] keysOf = new int[64]; double[] away = new double[64];
        Map<String, SwipeDecoder> decoders = new HashMap<>();
        Map<String, long[][]> groups = new TreeMap<>();   // group -> per weight {top1, top3}, last row {n, oov, found8}
        int keep = 64; int[] ids = new int[keep]; double[] fit = new double[keep];
        long[] nanos = new long[meta.size()]; int timed = 0;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[2] + ".emit").toFile()), 1 << 22));
             DataInputStream traces = geometry ? new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[2] + ".trace").toFile()), 1 << 22)) : null) {
            if (in.readInt() != 0x53574950) throw new IOException("not an emit file");
            int count = in.readInt(), steps = in.readInt(), keys = in.readInt(), width = keys + 1;
            if (count != meta.size()) throw new IOException("emit and tsv differ: " + count + " " + meta.size());
            byte[] raw = new byte[steps * width * 4]; float[] row = new float[steps * width];
            float[] trace = null; byte[] rawTrace = null;
            if (geometry) {
                if (traces.readInt() != 0x53575452 || traces.readInt() != count) throw new IOException("trace file does not belong to the emit file");
                int points = traces.readInt(), features = traces.readInt();
                if (points != SwipeTrace.POINTS || features != SwipeTrace.FEATURES) throw new IOException("trace file of another shape");
                trace = new float[points * features]; rawTrace = new byte[trace.length * 4];
            }
            for (int s = 0; s < count; s++) {
                in.readFully(raw);
                java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(row);
                if (geometry) { traces.readFully(rawTrace); java.nio.ByteBuffer.wrap(rawTrace).asFloatBuffer().get(trace); }
                String[] m = meta.get(s).split("\t");
                String layout = layouts.get(m[1]);
                if (layout == null) continue;
                String target = target(m[0]);
                if (target.isEmpty()) continue;
                SwipeDecoder d = decoders.get(m[1]);
                if (d == null) { d = new SwipeDecoder(words, use, layout); decoders.put(m[1], d); }
                int k = layout.length();
                float[] lp = new float[steps * (k + 1)];
                for (int t = 0; t < steps; t++) System.arraycopy(row, t * width, lp, t * (k + 1), k + 1);
                long t0 = System.nanoTime();
                int found = d.decode(lp, steps, id -> 0, ids, fit);
                nanos[timed++] = System.nanoTime() - t0;
                int id = Arrays.binarySearch(words, target);
                boolean known = id >= 0 && use[id];
                int at = -1;
                for (int j = 0; j < found; j++) if (ids[j] == id) at = j;
                if (geometry) {
                    double[][] c = centres.get(m[1]);
                    if (c == null) throw new IOException("no centres for layout " + m[1]);
                    for (int j = 0; j < found; j++) away[j] = d.away(trace, c[0][0], c[1], c[2], words[ids[j]], square);
                }
                int length = rowLength(target);
                String[] in3 = {"all", "lang " + m[2] + " layout " + m[1], "keys " + Math.min(12, length),
                    "lang " + m[2] + " keys " + (length <= 3 ? "1-3" : length <= 6 ? "4-6" : length <= 9 ? "7-9" : "10+")};
                for (String g : in3) {
                    long[][] c = groups.computeIfAbsent(g, x -> new long[weights.length + 1][3]);
                    c[weights.length][0]++; if (!known) c[weights.length][1]++; if (at >= 0) c[weights.length][2]++;
                    if (at < 0) continue;
                    for (int j = 0; j < found; j++) keysOf[j] = rowLength(words[ids[j]]);
                    for (int w = 0; w < weights.length; w++) {
                        double mine = fit[at] + weights[w] * Math.log(prior[id]) + bonus[w] * keysOf[at] - shape[w] * away[at]; int better = 0;
                        for (int j = 0; j < found; j++) if (j != at && fit[j] + weights[w] * Math.log(prior[ids[j]]) + bonus[w] * keysOf[j] - shape[w] * away[j] >= mine) better++;
                        if (better == 0) c[w][0]++; if (better < 3) c[w][1]++;
                    }
                }
            }
        }
        Arrays.sort(nanos, 0, timed);
        StringBuilder out = new StringBuilder("{\n \"split\": \"" + a[2] + "\", \"weights\": " + Arrays.toString(weights) + (bs.length > 1 || bs[0] != 0 || geometry ? ", \"bonus\": " + Arrays.toString(bonus) : "")
            + (geometry ? ", \"shape\": " + Arrays.toString(shape) + ", \"shape_square\": " + square : "")
            + ",\n \"decode_ms\": {\"median\": " + (timed == 0 ? 0 : nanos[timed / 2] / 1e6) + ", \"p95\": " + (timed == 0 ? 0 : nanos[(int) (timed * .95)] / 1e6) + "},\n \"groups\": {\n");
        boolean first = true;
        for (Map.Entry<String, long[][]> e : groups.entrySet()) {
            long[][] c = e.getValue(); long n = c[weights.length][0];
            out.append(first ? "" : ",\n").append("  \"").append(e.getKey()).append("\": {\"n\": ").append(n).append(", \"not_in_lexicon\": ").append(c[weights.length][1])
               .append(", \"among_64\": ").append(c[weights.length][2]).append(", \"top1\": [");
            for (int w = 0; w < weights.length; w++) out.append(w > 0 ? ", " : "").append(String.format(Locale.ROOT, "%.4f", c[w][0] / (double) n));
            out.append("], \"top3\": [");
            for (int w = 0; w < weights.length; w++) out.append(w > 0 ? ", " : "").append(String.format(Locale.ROOT, "%.4f", c[w][1] / (double) n));
            out.append("]}"); first = false;
        }
        out.append("\n }\n}\n");
        Files.write(Paths.get(a[3]), out.toString().getBytes(StandardCharsets.UTF_8));
        System.out.print(out);
    }

    /** The word as the lexicon spells it: lower case, without the punctuation around it. */
    static String target(String word) {
        String w = java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replace('’', '\'');
        int a = 0, b = w.length();
        while (a < b && !Character.isLetterOrDigit(w.charAt(a))) a++;
        while (b > a && !Character.isLetterOrDigit(w.charAt(b - 1))) b--;
        return w.substring(a, b);
    }

    private static int rowLength(String w) { int n = 0; char last = 0; for (char c : w.toCharArray()) if (Character.isLetter(c) && c != last) { n++; last = c; } return n; }
}
