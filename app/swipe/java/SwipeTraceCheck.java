package ink.satz;

import java.io.*;
import java.util.*;

/** Prints SwipeTrace.features for traces given as lines "aspect width n u v t u v t ..."; check_trace.py compares them with Python. */
public final class SwipeTraceCheck {
    public static void main(String[] a) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        StringBuilder out = new StringBuilder();
        for (String line; (line = in.readLine()) != null; ) {
            String[] p = line.trim().split(" ");
            SwipeTrace trace = new SwipeTrace();
            int n = Integer.parseInt(p[2]);
            for (int i = 0; i < n; i++) trace.add(Double.parseDouble(p[3 + 3 * i]), Double.parseDouble(p[4 + 3 * i]), Double.parseDouble(p[5 + 3 * i]));
            float[] f = trace.features(Double.parseDouble(p[0]), Double.parseDouble(p[1]));
            if (f == null) { out.append("null\n"); continue; }
            for (int i = 0; i < f.length; i++) out.append(i > 0 ? " " : "").append(f[i]);
            out.append('\n');
        }
        System.out.print(out);
    }
}
