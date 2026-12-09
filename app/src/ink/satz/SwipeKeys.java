package ink.satz;

import java.util.Arrays;

/**
 * The letter keys of the keyboard as the swipe model sees them: positions in key widths from the left edge of the
 * first letter row and in rows from its top, the unit of the training data (app/swipe/prep.py). Built from where
 * the keys really are on the screen, so margins, gaps and other layouts need no table of their own.
 *
 * A key width is the distance between two neighbours of the first row, a row the distance between two rows.
 */
final class SwipeKeys {
    /** The letters in reading order; the model's key columns and the decoder's layout follow this order. */
    final String layout;
    /** Key widths across the first row, and row height over key width on the screen. */
    final double width, aspect;
    /** SwipeModel.basis of the key centres. */
    final float[] basis;
    /** The key centres in key widths and rows, in the order of the layout. */
    final double[] cu, cv;
    private final double left, top, pitch, row;

    private SwipeKeys(String layout, double left, double top, double pitch, double row, double width, double[] u, double[] v) {
        this.layout = layout; this.left = left; this.top = top; this.pitch = pitch; this.row = row;
        this.width = width; this.aspect = row / pitch; this.cu = u; this.cv = v; this.basis = SwipeModel.basis(u, v, width);
    }

    /**
     * @param letter the keys' letters, lower case, in any order
     * @param cx,cy  their centres in one frame of pixels (the one u() and v() are asked in)
     * @return null when the keys are no letter rows (fewer than two rows, or fewer than two keys in the first)
     */
    static SwipeKeys of(char[] letter, float[] cx, float[] cy, int count) {
        if (count < 3) return null;
        Integer[] order = new Integer[count];
        for (int i = 0; i < count; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> cy[a] != cy[b] ? Float.compare(cy[a], cy[b]) : Float.compare(cx[a], cx[b]));
        // Rows: keys of a row share their height on the screen up to rounding.
        int[] rowOf = new int[count]; double[] rowY = new double[count]; int rows = 0;
        for (int k = 0; k < count; k++) {
            int i = order[k];
            if (rows == 0 || cy[i] - rowY[rows - 1] > 2) rowY[rows++] = cy[i];
            rowOf[i] = rows - 1;
        }
        if (rows < 2) return null;
        Arrays.sort(order, (a, b) -> rowOf[a] != rowOf[b] ? rowOf[a] - rowOf[b] : Float.compare(cx[a], cx[b]));
        int first = 0;
        while (first < count && rowOf[order[first]] == 0) first++;
        if (first < 2) return null;
        double pitch = (cx[order[first - 1]] - cx[order[0]]) / (first - 1), row = (rowY[rows - 1] - rowY[0]) / (rows - 1);
        if (pitch <= 0 || row <= 0) return null;
        double left = cx[order[0]] - pitch / 2, top = rowY[0] - row / 2;
        StringBuilder layout = new StringBuilder(count);
        double[] u = new double[count], v = new double[count];
        for (int k = 0; k < count; k++) {
            int i = order[k];
            layout.append(letter[i]); u[k] = (cx[i] - left) / pitch; v[k] = (cy[i] - top) / row;
        }
        double width = first;
        return new SwipeKeys(layout.toString(), left, top, pitch, row, width, u, v);
    }

    /** A screen position (same frame as the centres) in key widths and rows. */
    double u(double x) { return (x - left) / pitch; }

    double v(double y) { return (y - top) / row; }

    /** And back: key widths and rows as a screen position (for the trail of the points before the swipe was one). */
    float x(double u) { return (float) (left + u * pitch); }

    float y(double v) { return (float) (top + v * row); }
}
