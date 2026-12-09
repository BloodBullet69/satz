package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Per-swipe companion of SwipeBench for error analysis (errors.py): the same word search and score
 * (fit + W · ln prior), one line per swipe with the target, whether it is in the lexicon, its rank among the
 * 64 best fits (-1 when it is not among them), the word the search would put first, and the trace quality.
 * The lines name words of the public FUTO dataset and stay local; errors.py writes only counts.
 *
 * Usage: java ink.satz.SwipeErrors <lex.pack> <emit dir> <split> <out.tsv> <W>
 */
public final class SwipeErrors {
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
        double w = Double.parseDouble(a[4]);
        Map<String, SwipeDecoder> decoders = new HashMap<>();
        int keep = 64; int[] ids = new int[keep]; double[] fit = new double[keep];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(dir.resolve(a[2] + ".emit").toFile()), 1 << 22));
             Writer out = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(a[3]), StandardCharsets.UTF_8))) {
            if (in.readInt() != 0x53574950) throw new IOException("not an emit file");
            int count = in.readInt(), steps = in.readInt(), keys = in.readInt(), width = keys + 1;
            if (count != meta.size()) throw new IOException("emit and tsv differ: " + count + " " + meta.size());
            byte[] raw = new byte[steps * width * 4]; float[] row = new float[steps * width];
            for (int s = 0; s < count; s++) {
                in.readFully(raw);
                java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(row);
                String[] m = meta.get(s).split("\t");
                String layout = layouts.get(m[1]);
                if (layout == null) continue;
                String target = SwipeBench.target(m[0]);
                if (target.isEmpty()) continue;
                SwipeDecoder d = decoders.get(m[1]);
                if (d == null) { d = new SwipeDecoder(words, use, layout); decoders.put(m[1], d); }
                int k = layout.length();
                float[] lp = new float[steps * (k + 1)];
                for (int t = 0; t < steps; t++) System.arraycopy(row, t * width, lp, t * (k + 1), k + 1);
                int found = d.decode(lp, steps, id -> 0, ids, fit);
                int id = Arrays.binarySearch(words, target);
                boolean known = id >= 0 && use[id];
                int at = -1, best = -1; double top = Double.NEGATIVE_INFINITY;
                for (int j = 0; j < found; j++) {
                    double score = fit[j] + w * Math.log(prior[ids[j]]);
                    if (score > top) { top = score; best = j; }
                    if (ids[j] == id) at = j;
                }
                int rank = -1;
                if (at >= 0) {
                    double mine = fit[at] + w * Math.log(prior[id]); rank = 1;
                    for (int j = 0; j < found; j++) if (j != at && fit[j] + w * Math.log(prior[ids[j]]) >= mine) rank++;
                }
                out.write(s + "\t" + target + "\t" + m[1] + "\t" + m[2] + "\t" + (known ? 1 : 0) + "\t" + rank + "\t" + (best < 0 ? "" : words[ids[best]]) + "\t" + m[8] + "\n");
            }
        }
    }
}
