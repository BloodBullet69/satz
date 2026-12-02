package ink.satz;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import ink.satz.keyboard.R;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

/** Storage and settings checks. VERIFY.ps1 runs these around real touches in a separate app. */
public class TouchHistogramChecks extends SettingsChecks {
    private static final String BACKUP = "qaTouchHistogramBackup";
    private static final String PROFILE = "DE/46/1/10";
    private static final String OTHER_PROFILE = "EN/54/2/12";
    private static final String[] GROUPS = {"touch", "touchHistogram", "learn"};
    private static final String[] PREFS = {"touchPersonal", "touchEverydayStats", "touchContext",
        "learn", "private", "capital", "autocorrect", "setupSeen"};
    private String mode;
    private Vault vault;

    @Override public void onCreate(Bundle args) {
        mode = args.getString("mode", "");
        super.onCreate(args);
    }

    @Override public void onStart() {
        Bundle out = new Bundle();
        try {
            prefs = getTargetContext().getSharedPreferences("preferences", 0);
            loadVault();
            switch (mode) {
                case "prepare": prepare(); break;
                case "enable": enable(); break;
                case "live": auditAndClear(); break;
                case "reload": onMain(() -> requireEmpty("reset survived reloading")); break;
                case "restore": restore(); break;
                default: throw new IllegalArgumentException("Unknown touch check " + mode);
            }
            runOnMainSync(vault::flush);
            AppChecks.awaitSnapshot(vault);
            runOnMainSync(() -> check("encrypted vault write succeeded", !vault.failed));
            out.putString("result", new JSONObject().put("passed", passed).toString());
            finish(Activity.RESULT_OK, out);
        } catch (Throwable failure) {
            out.putString("error", "After " + passed + " " + android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, out);
        }
    }

    private void loadVault() {
        runOnMainSync(() -> vault = Vault.get(getTargetContext()));
        boolean[] ready = {false};
        for (int i = 0; i < 80 && !ready[0]; i++) {
            runOnMainSync(() -> ready[0] = vault.ready);
            if (!ready[0]) SystemClock.sleep(50);
        }
        check("vault opened", ready[0]);
    }

    private interface MainCheck { void run() throws Exception; }

    private void onMain(MainCheck task) throws Throwable {
        Throwable[] failure = {null};
        runOnMainSync(() -> {
            try { task.run(); } catch (Throwable error) { failure[0] = error; }
        });
        if (failure[0] != null) throw failure[0];
    }

    private JSONObject data() throws ReflectiveOperationException {
        Field data = Vault.class.getDeclaredField("data");
        data.setAccessible(true);
        return (JSONObject) data.get(vault);
    }

    private void prepare() throws Throwable {
        onMain(() -> {
            JSONObject state = data();
            check("no pending QA backup", !state.has(BACKUP));
            JSONObject backup = new JSONObject();
            for (String group : GROUPS) if (state.has(group)) backup.put(group, state.get(group));
            JSONObject settings = new JSONObject();
            for (String pref : PREFS) if (prefs.contains(pref)) settings.put(pref, prefs.getBoolean(pref, false));
            backup.put("prefs", settings);
            state.put(BACKUP, backup);
            vault.clear("touch");
            vault.clear("learn");

            vault.confirmTouches(Collections.singletonMap(PROFILE + "/l", new double[]{4, .4}), 1);
            check("legacy calibration alone yields no heatmap", profiles().isEmpty() && stats(PROFILE) == null);
            check("bin bounds and orientation", Insights.KeyStats.bin(-.75, -.75) == 0
                && Insights.KeyStats.bin(0, 0) == 31 && Insights.KeyStats.bin(.75, .75) == 62
                && Insights.KeyStats.bin(.8, 0) == -1 && Insights.KeyStats.bin(0, Double.NaN) == -1);
            vault.recordTouchBin(PROFILE, "l", 0);
            vault.recordTouchBin(PROFILE, "l", 31);
            vault.recordTouchBin(PROFILE, "l", 62);
            vault.recordTouchBin(OTHER_PROFILE, "a", 31);
            vault.recordTouchBin(PROFILE, "l", 63);
            vault.recordTouchBin(PROFILE, "12", 31);
            vault.recordTouchBin("invalid/profile", "l", 31);
            Insights.KeyStats key = stats(PROFILE).keys.get("l");
            check("bins, moments, validation and profile order", profiles().equals(List.of(PROFILE, OTHER_PROFILE))
                && stats(PROFILE).samples() == 3 && stats(OTHER_PROFILE).samples() == 1
                && key.bins[0] == 1 && key.bins[31] == 1 && key.bins[62] == 1
                && Math.abs(key.meanX) < .001 && Math.abs(key.meanY) < .001 && key.varX > 0 && key.varY > 0);
            key.bins[31] = 100;
            check("readout bins are detached", stats(PROFILE).keys.get("l").bins[31] == 1);
            for (int i = 0; i < 600; i++) vault.recordTouchBin(PROFILE, "l", 31);
            int retained = stats(PROFILE).keys.get("l").n;
            check("per-key history is bounded", retained > 0 && retained <= 512);

            vault.clear("touch");
            requireEmpty("direct reset cleared both touch stores");
            vault.confirmTouches(Collections.singletonMap(PROFILE + "/l", new double[]{4, .4}), 1);
            check("everyday collection switched off", prefs.edit().putBoolean("touchEverydayStats", false)
                .putBoolean("touchPersonal", false).putBoolean("touchContext", false).putBoolean("learn", true)
                .putBoolean("private", false).putBoolean("capital", false).putBoolean("autocorrect", false)
                .putBoolean("setupSeen", true).commit());
        });
    }

    private List<String> profiles() { return Insights.source.touchProfiles(getTargetContext()); }
    private Insights.TouchStats stats(String profile) { return Insights.source.touchStats(getTargetContext(), profile); }

    private void requireEmpty(String name) {
        check(name, profiles().isEmpty() && stats(PROFILE) == null && vault.touchKeys().isEmpty());
    }

    private void openTouchPage() {
        activity = (Settings) startActivitySync(new Intent(getTargetContext(), Settings.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        // Row titles from Satz's resources in the system language (#106).
        click(getTargetContext().getString(R.string.home_keys));
        click(getTargetContext().getString(R.string.touch_title));
    }

    private View findChart(View view) {
        if (view instanceof Charts.TouchHeatmap) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View chart = findChart(group.getChildAt(i));
                if (chart != null) return chart;
            }
        }
        return null;
    }

    private View root() { return activity.getWindow().getDecorView(); }

    private void enable() throws Throwable {
        onMain(() -> check("switched off excludes everyday touches", profiles().isEmpty()
            && vault.touchKeys().size() == 1 && !prefs.getBoolean("touchEverydayStats", true)));
        openTouchPage();
        onMain(() -> check("empty heatmap while switched off", item(root(), activity.getString(R.string.touch_heatmap_empty)) != null));
        click(activity.getString(R.string.touch_everyday));
        check("everyday learning switched on from settings", prefs.getBoolean("touchEverydayStats", false));
        // The typing that follows runs as on a fresh installation: no stored switch, practice calibration off.
        check("everyday switch left unset for the default path", prefs.edit().remove("touchEverydayStats").commit()
            && !prefs.contains("touchEverydayStats") && !prefs.getBoolean("touchPersonal", true));
    }

    private void auditAndClear() throws Throwable {
        onMain(() -> {
            List<String> profiles = profiles();
            check("collected with the default switches", !prefs.contains("touchEverydayStats")
                && !prefs.getBoolean("touchPersonal", true));
            check("one real keyboard geometry reloaded", profiles.size() == 1);
            Insights.TouchStats real = stats(profiles.get(0));
            check("only eligible letters persisted", real.samples() == 75
                && real.keys.size() == 4 && real.keys.get("l").n == 30
                && real.keys.get("h").n == 15 && real.keys.get("e").n == 15 && real.keys.get("o").n == 15);
            for (Insights.KeyStats key : real.keys.values()) check("physical center bin", key.bins[31] == key.n);
        });
        openTouchPage();
        onMain(() -> {
            Charts.TouchHeatmap chart = (Charts.TouchHeatmap) findChart(root());
            check("heatmap reads persisted real data", chart != null && chart.stats != null && chart.stats.samples() == 75);
            check("key analysis shows its sample count", item(root(), activity.getString(R.string.touch_samples_legend) + " · L") != null
                && item(root(), activity.getString(R.string.touch_analysis_empty)) == null);
        });
        click(activity.getString(R.string.touch_reset));
        dialog(activity.getString(R.string.touch_erase));
        onMain(() -> {
            requireEmpty("settings reset removed practice and histogram data");
            check("heatmap returns to its empty state", item(root(), activity.getString(R.string.touch_heatmap_empty)) != null);
        });
    }

    private void restore() throws Throwable {
        onMain(() -> {
            JSONObject state = data();
            JSONObject backup = state.optJSONObject(BACKUP);
            if (backup == null) return;
            JSONObject settings = backup.getJSONObject("prefs");
            SharedPreferences.Editor restore = prefs.edit();
            for (String pref : PREFS) {
                if (settings.has(pref)) restore.putBoolean(pref, settings.getBoolean(pref));
                else restore.remove(pref);
            }
            check("original preferences restored", restore.commit());
            for (String group : GROUPS) {
                state.remove(group);
                if (backup.has(group)) state.put(group, backup.get(group));
            }
            // Removing the QA backup marks the restored encrypted state dirty and flushes it.
            vault.clear(BACKUP);
        });
    }
}
