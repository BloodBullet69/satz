package ink.satz;

import java.io.*;

/** Prints SwipeModel.steps for lines "width keys u v ... features"; check_model.py compares them with PyTorch. */
public final class SwipeModelCheck {
    public static void main(String[] a) throws Exception {
        SwipeModel model = SwipeModel.open(new FileInputStream(a[0]));
        if (model == null) throw new IllegalStateException("model did not load");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        StringBuilder out = new StringBuilder();
        for (String line; (line = in.readLine()) != null; ) {
            String[] p = line.trim().split(" ");
            double width = Double.parseDouble(p[0]);
            int keys = Integer.parseInt(p[1]), at = 2;
            double[] u = new double[keys], v = new double[keys];
            for (int k = 0; k < keys; k++) { u[k] = Double.parseDouble(p[at++]); v[k] = Double.parseDouble(p[at++]); }
            float[] features = new float[SwipeTrace.POINTS * SwipeTrace.FEATURES];
            for (int i = 0; i < features.length; i++) features[i] = Float.parseFloat(p[at++]);
            float[] steps = model.steps(features, SwipeModel.basis(u, v, width));
            for (int i = 0; i < steps.length; i++) out.append(i > 0 ? " " : "").append(steps[i]);
            out.append('\n');
        }
        System.out.print(out);
        model.close();
    }
}
