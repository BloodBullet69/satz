package ink.satz.compare;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * Types a frozen set of tap sequences into whichever keyboard is selected and records what the keyboard did.
 *
 * Every tap is given as key plus offset in key widths and row heights, so the same sequence lands on the same
 * relative spot of each keyboard. The runner reads the key bounds from the keyboard's accessibility nodes,
 * injects real touch events, reads the field after Space and the suggestion strip after every tap.
 * Nothing typed here is personal: the set holds public or synthetic sentences only.
 *
 * am instrument -w -e set /data/local/tmp/gbc/set.jsonl -e out NAME -e from 0 -e to 99999 ink.satz.compare/.Runner
 * Output goes to /sdcard/Android/data/ink.satz.compare/files/NAME (one JSON object per line, appended).
 */
public class Runner extends Instrumentation {
    UiAutomation ui; Pad pad; Bundle args;
    final Map<String, float[]> keys = new LinkedHashMap<>(); int letterTop;

    @Override public void onCreate(Bundle b) { super.onCreate(b); args = b; start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try { run(); result.putString("result", "ok"); finish(-1, result); }
        catch (Throwable t) { StringWriter w = new StringWriter(); t.printStackTrace(new PrintWriter(w)); result.putString("result", "error " + w); finish(1, result); }
    }

    void run() throws Exception {
        ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS; ui.setServiceInfo(info);
        Intent intent = new Intent(getTargetContext(), Pad.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        pad = (Pad) startActivitySync(intent); waitForIdleSync();
        File dir = getTargetContext().getExternalFilesDir(null);
        File out = new File(dir, args.getString("out", "run.jsonl"));
        int from = Integer.parseInt(args.getString("from", "0")), to = Integer.parseInt(args.getString("to", "1000000"));
        long settle = Long.parseLong(args.getString("settle", "350"));
        List<JSONObject> items = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(args.getString("set")), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) if (!line.trim().isEmpty()) items.add(new JSONObject(line));
        }
        reset(""); SystemClock.sleep(800); geometry();
        try (Writer w = new OutputStreamWriter(new FileOutputStream(out, true), StandardCharsets.UTF_8)) {
            JSONObject head = new JSONObject().put("ime", Settings.Secure.getString(getTargetContext().getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD))
                .put("sdk", Build.VERSION.SDK_INT).put("from", from).put("to", to).put("settle", settle);
            JSONObject g = new JSONObject(); for (Map.Entry<String, float[]> e : keys.entrySet()) g.put(e.getKey(), new JSONArray(e.getValue())); head.put("geometry", g);
            w.write(head.toString() + "\n"); w.flush();
            for (int i = from; i < Math.min(to, items.size()); i++) {
                JSONObject item = items.get(i), rec = new JSONObject().put("id", item.getString("id"));
                try { typeItem(item, rec, settle); } catch (Throwable t) { rec.put("error", String.valueOf(t)); }
                w.write(rec.toString() + "\n"); w.flush();
            }
        }
    }

    void reset(String text) {
        runOnMainSync(() -> pad.reset(text)); waitForIdleSync();
        for (int i = 0; i < 60 && !imeVisible(); i++) SystemClock.sleep(50);
    }

    void typeItem(JSONObject item, JSONObject rec, long settle) throws Exception {
        String context = item.getString("context");
        reset(context); SystemClock.sleep(settle);
        if (!value().equals(context)) { reset(context); SystemClock.sleep(settle); }
        JSONArray taps = item.getJSONArray("taps"), log = new JSONArray();
        for (int t = 0; t < taps.length(); t++) {
            JSONArray tap = taps.getJSONArray(t); String key = tap.getString(0);
            float[] k = keys.get(key); if (k == null) throw new IllegalStateException("no key " + key);
            float x = k[0] + (float) tap.getDouble(1) * k[2], y = k[1] + (float) tap.getDouble(2) * k[3];
            int before = pad.changes; long t0 = touch(x, y);
            JSONObject entry = new JSONObject();
            if (key.equals("Shift")) { SystemClock.sleep(160); log.put(entry.put("shift", true)); continue; }
            long changed = waitChange(before, 1500);
            entry.put("ms", changed < 0 ? -1 : changed - t0);
            // The strip counts once it holds the same content on two reads 40 ms apart.
            List<String> last = null; long lastAt = 0, first = SystemClock.uptimeMillis();
            while (SystemClock.uptimeMillis() - first < 1200) {
                List<String> now = strip(); long at = SystemClock.uptimeMillis();
                if (now.equals(last) && at - t0 >= 120) break;
                if (!now.equals(last)) { last = now; lastAt = at; }
                SystemClock.sleep(40);
            }
            entry.put("strip", new JSONArray(last == null ? Collections.emptyList() : last)).put("stripMs", lastAt - t0);
            log.put(entry);
        }
        rec.put("before", value());
        int before = pad.changes; float[] space = keys.get("Space"); long t0 = touch(space[0], space[1]);
        long changed = waitChange(before, 2000);
        String text = value(); long stable = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - t0 < 2500) { SystemClock.sleep(60); String now = value(); if (!now.equals(text)) { text = now; stable = SystemClock.uptimeMillis(); } else if (SystemClock.uptimeMillis() - stable >= 300) break; }
        rec.put("taps", log).put("text", text).put("spaceMs", changed < 0 ? -1 : changed - t0).put("spaceFinalMs", stable - t0);
    }

    long waitChange(int before, long timeout) {
        long start = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - start < timeout) { if (pad.changes != before) return pad.changedAt; SystemClock.sleep(3); }
        return -1;
    }

    String value() { String[] v = {""}; runOnMainSync(() -> v[0] = pad.field.getText().toString()); return v[0]; }

    long touch(float x, float y) {
        long down = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(e, true); e.recycle();
        SystemClock.sleep(45);
        e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); ui.injectInputEvent(e, true); e.recycle();
        return down;
    }

    AccessibilityNodeInfo imeRoot() {
        if (Build.VERSION.SDK_INT >= 33) ui.clearCache();
        for (AccessibilityWindowInfo w : ui.getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return w.getRoot();
        return null;
    }
    boolean imeVisible() { AccessibilityNodeInfo r = imeRoot(); return r != null && r.getChildCount() > 0; }

    void collect(AccessibilityNodeInfo n, List<Object[]> out) {
        if (n == null) return;
        CharSequence d = n.getContentDescription(), t = n.getText();
        String label = d != null && d.length() > 0 ? d.toString() : t != null ? t.toString() : null;
        if (label != null && n.isVisibleToUser()) { Rect b = new Rect(); n.getBoundsInScreen(b); if (!b.isEmpty()) out.add(new Object[]{label, b}); }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    /** Key centres from the keyboard's own nodes. Wide edge keys (touch area runs to the screen edge) get a regular key's centre. */
    void geometry() {
        List<Object[]> nodes = new ArrayList<>();
        for (int i = 0; i < 40 && nodes.isEmpty(); i++) { collect(imeRoot(), nodes); if (nodes.isEmpty()) SystemClock.sleep(100); }
        Map<String, Rect> letters = new LinkedHashMap<>(); Rect space = null, shift = null;
        for (Object[] o : nodes) {
            String l = (String) o[0]; Rect b = (Rect) o[1];
            if (l.length() == 1 && Character.isLetter(l.charAt(0))) letters.put(l.toLowerCase(Locale.ROOT), b);
            else if (l.equals("Space") || l.equals("Leertaste") || l.equals("Leerzeichen")) space = b;
            else if (l.startsWith("Shift") || l.startsWith("Umschalt")) shift = b;                       // Gboard 17: "Shift enabled"
        }
        if (letters.size() < 26 || space == null || shift == null) throw new IllegalStateException("keyboard nodes incomplete: " + letters.keySet() + " space=" + space + " shift=" + shift);
        List<Integer> widths = new ArrayList<>(); for (Rect b : letters.values()) widths.add(b.width()); Collections.sort(widths);
        float w = widths.get(widths.size() / 2); letterTop = Integer.MAX_VALUE;
        for (Map.Entry<String, Rect> e : letters.entrySet()) {
            Rect b = e.getValue(); float cx = b.exactCenterX();
            if (b.width() > 1.25f * w) {
                boolean leftmost = true, rightmost = true;
                for (Rect o : letters.values()) if (o != b && Math.abs(o.centerY() - b.centerY()) < 5) { if (o.centerX() < b.centerX()) leftmost = false; else rightmost = false; }
                if (leftmost) cx = b.right - w / 2; else if (rightmost) cx = b.left + w / 2;
            }
            keys.put(e.getKey(), new float[]{cx, b.exactCenterY(), w, b.height()}); letterTop = Math.min(letterTop, b.top);
        }
        keys.put("Space", new float[]{space.exactCenterX(), space.exactCenterY(), w, space.height()});
        keys.put("Shift", new float[]{shift.exactCenterX(), shift.exactCenterY(), w, shift.height()});
    }

    /** Labels of the keyboard's nodes above the letter rows, left to right: the suggestion strip (and controls). */
    List<String> strip() {
        List<Object[]> nodes = new ArrayList<>(); collect(imeRoot(), nodes);
        nodes.removeIf(o -> ((Rect) o[1]).bottom > letterTop + 2 || ((String) o[0]).matches("[0-9]"));
        nodes.sort((a, b) -> Integer.compare(((Rect) a[1]).left, ((Rect) b[1]).left));
        List<String> out = new ArrayList<>(); for (Object[] o : nodes) out.add((String) o[0]); return out;
    }
}
