package ink.satz;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;

/**
 * The swipe model (assets/swipe.onnx): from the trace of a swipe (SwipeTrace.features) to, for each of its STEPS
 * time steps, how likely the finger means each letter key there, or none.
 *
 * The model knows no letters and no layout. Per step it gives a function over the keyboard, as ORDER × ORDER
 * cosine coefficients, and one value for "a key is meant here". Read at the key centres of the layout in use
 * (basis), the function becomes the keys' probabilities, so QWERTZ, QWERTY and the umlaut row share one model.
 * Trained on the public FUTO swipe dataset (MIT), see docs/research/swipe-tippen.md and app/swipe/train.py.
 */
final class SwipeModel implements AutoCloseable {
    static final int STEPS = SwipeTrace.POINTS / 2, ORDER = 8;
    private final OrtEnvironment env;
    private final OrtSession session;

    private SwipeModel(OrtEnvironment env, OrtSession session) { this.env = env; this.session = session; }

    /** The model from its file's bytes; null when the runtime cannot load it (swiping then stays off). */
    static SwipeModel open(InputStream file) {
        try (InputStream f = file; ByteArrayOutputStream data = new ByteArrayOutputStream(); OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            byte[] buf = new byte[32768];
            for (int n; (n = f.read(buf)) != -1; ) data.write(buf, 0, n);
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            // As for the context model (Predictor.enableNeural): one thread, plain kernels on every CPU.
            options.setIntraOpNumThreads(1); options.setInterOpNumThreads(1);
            options.addConfigEntry("mlas.disable_kleidiai", "1");
            return new SwipeModel(env, env.createSession(data.toByteArray(), options));
        } catch (Exception | LinkageError unavailable) {
            return null;
        }
    }

    /**
     * The cosine basis of a layout's key centres, keys rows of ORDER × ORDER values.
     *
     * @param u     key centres in key widths from the left edge of the letter rows
     * @param v     key centres in rows from the top of the first letter row
     * @param width key widths across the letter rows
     */
    static float[] basis(double[] u, double[] v, double width) {
        float[] out = new float[u.length * ORDER * ORDER];
        for (int k = 0; k < u.length; k++) {
            double x = Math.min(1, Math.max(0, u[k] / width)), y = Math.min(1, Math.max(0, v[k] / 3));
            for (int i = 0; i < ORDER; i++) {
                double cx = Math.cos(Math.PI * i * x);
                for (int j = 0; j < ORDER; j++) out[(k * ORDER + i) * ORDER + j] = (float) (cx * Math.cos(Math.PI * j * y));
            }
        }
        return out;
    }

    /**
     * ln probabilities for SwipeDecoder: STEPS rows of 1 + keys values, "no key" first, then the keys in the
     * order of the basis. Null when the run fails.
     */
    float[] steps(float[] features, float[] basis) {
        int keys = basis.length / (ORDER * ORDER), width = keys + 1;
        try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(features), new long[]{1, SwipeTrace.POINTS, SwipeTrace.FEATURES});
             OrtSession.Result r = session.run(Collections.singletonMap("trace", input))) {
            float[][] coef = ((float[][][]) r.get(0).getValue())[0];
            float[] gate = ((float[][]) r.get(1).getValue())[0];
            float[] out = new float[STEPS * width];
            double[] logit = new double[keys];
            for (int t = 0; t < STEPS; t++) {
                float[] c = coef[t];
                double max = Double.NEGATIVE_INFINITY;
                for (int k = 0; k < keys; k++) {
                    double s = 0;
                    for (int d = 0, o = k * ORDER * ORDER; d < c.length; d++) s += c[d] * basis[o + d];
                    logit[k] = s; if (s > max) max = s;
                }
                double sum = 0;
                for (int k = 0; k < keys; k++) sum += Math.exp(logit[k] - max);
                double norm = max + Math.log(sum), g = gate[t];
                // ln sigmoid(g) and ln sigmoid(-g), stable for large |g|
                double meant = g >= 0 ? -Math.log1p(Math.exp(-g)) : g - Math.log1p(Math.exp(g)), none = meant - g;
                out[t * width] = (float) none;
                for (int k = 0; k < keys; k++) out[t * width + 1 + k] = (float) (logit[k] - norm + meant);
            }
            return out;
        } catch (OrtException | RuntimeException failure) {
            return null;
        }
    }

    @Override public void close() {
        try { session.close(); } catch (OrtException ignored) { }
    }
}
