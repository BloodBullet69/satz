package ink.satz;

import android.content.SharedPreferences;

/**
 * Learning pause (#323, maintainer's go of 2026-12-10): private input (pref "private") for one hour, after which it turns
 * itself off and Satz learns again. It is the same private input with every rule it has, nothing of its own; the only thing
 * added is its end as a wall-clock time in the preferences (no text, removed when the pause ends, early or on time). Private
 * input turned on by hand has no end and is never ended here; every switch of private input by hand removes the end
 * (forget), so a pause never ends private input that was turned on again for good. A clock set back never stretches the pause
 * beyond an hour from now (expire caps it); a clock set forward ends it early, by as much as the clock moved.
 */
final class LearnPause {
    static final String PREF="privateUntil";
    static final long HOUR=3_600_000L;
    private LearnPause(){}
    /** Private input for an hour from now; already private for good, it stays so. */
    static void start(SharedPreferences prefs,long now){
        if(prefs.getBoolean("private",false)&&until(prefs)==0)return;
        prefs.edit().putLong(PREF,now+HOUR).putBoolean("private",true).apply();
    }
    /** Ends the pause now; private input goes off with it. */
    static void stop(SharedPreferences prefs){prefs.edit().remove(PREF).putBoolean("private",false).apply();}
    /** When the running pause ends, or 0 with none (also once private input was turned off by hand). */
    static long until(SharedPreferences prefs){
        if(!prefs.getBoolean("private",false)){if(prefs.contains(PREF))prefs.edit().remove(PREF).apply();return 0;}
        return Math.max(0,prefs.getLong(PREF,0));
    }
    /** Private input switched by hand, either way: no pause end stays behind. */
    static void forget(SharedPreferences prefs){if(prefs.contains(PREF))prefs.edit().remove(PREF).apply();}
    /** Ends a pause whose hour has passed; true if it did, and private input is off now. An end more than an hour ahead (the
     *  clock was set back) comes down to an hour from now. */
    static boolean expire(SharedPreferences prefs,long now){
        long end=until(prefs);if(end==0)return false;
        if(end-now>HOUR){prefs.edit().putLong(PREF,now+HOUR).apply();return false;}
        if(now<end)return false;
        stop(prefs);return true;
    }
    /** Private input as it stands now: a pause whose hour has passed is ended first (for readers outside the keyboard). */
    static boolean privateNow(SharedPreferences prefs){expire(prefs,System.currentTimeMillis());return prefs.getBoolean("private",false);}
}
