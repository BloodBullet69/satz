package ink.satz.compare;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import java.util.*;
import org.json.*;

/**
 * Swipes a frozen set of recorded swipe traces into whichever keyboard is selected and records the word it wrote.
 *
 * A trace is given in key units of the letter block (x in key widths from the left edge of the q key, y in rows
 * from the top of the first letter row, time in ms since the finger landed), so the same finger movement lands on
 * the same relative spots of each keyboard. The runner reads the key centres from the keyboard's accessibility
 * nodes (Runner.geometry), sets the field to the words before the swiped one, injects the trace as real touch
 * events at the recorded times, and reads the field and the strip once they have settled.
 * The traces are public recordings (FUTO swipe dataset, MIT); nothing here is personal.
 *
 * am instrument -w -e set /data/local/tmp/gbc/set.jsonl -e out NAME -e from 0 -e to 99999 ink.satz.compare/.SwipeRunner
 * Set lines: {"id":…, "context":"words before ", "word":"meant", "trace":[[x,y,ms],…]}
 */
public class SwipeRunner extends Runner {
    @Override void typeItem(JSONObject item, JSONObject rec, long settle) throws Exception {
        String context = item.getString("context");
        reset(context); SystemClock.sleep(settle);
        if (!value().equals(context)) { reset(context); SystemClock.sleep(settle); }
        float[] q = keys.get("q"), p = keys.get("p"), a = keys.get("a");
        float pitch = (p[0] - q[0]) / 9, left = q[0] - pitch / 2, row = a[1] - q[1], top = q[1] - row / 2;
        JSONArray trace = item.getJSONArray("trace");
        int before = pad.changes, n = trace.length();
        long down = SystemClock.uptimeMillis(), late = 0;
        float x = 0, y = 0;
        for (int i = 0; i < n; i++) {
            JSONArray pt = trace.getJSONArray(i);
            x = left + (float) pt.getDouble(0) * pitch; y = top + (float) pt.getDouble(1) * row;
            long due = down + pt.getLong(2), now = SystemClock.uptimeMillis();
            if (now < due) SystemClock.sleep(due - now); else late = Math.max(late, now - due);
            send(down, i == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE, x, y);
        }
        long up = send(down, MotionEvent.ACTION_UP, x, y);
        long changed = waitChange(before, 2500);
        String text = value(); long stable = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - up < 3000) {
            SystemClock.sleep(60); String now = value();
            if (!now.equals(text)) { text = now; stable = SystemClock.uptimeMillis(); } else if (SystemClock.uptimeMillis() - stable >= 300) break;
        }
        List<String> strip = strip();
        rec.put("text", text).put("ms", changed < 0 ? -1 : changed - up).put("late", late).put("points", n).put("strip", new JSONArray(strip));
    }

    /** One touch event at the present time; unlike a tap it does not wait for the keyboard to take it, so the recorded pace holds. */
    long send(long down, int action, float x, float y) {
        long at = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(down, at, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { ui.injectInputEvent(e, action == MotionEvent.ACTION_UP); } finally { e.recycle(); }
        return at;
    }
}
