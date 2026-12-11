package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Learning pause (#323), desktop check R: private input with an end time, which turns itself off once the hour has passed
 * and leaves no end time behind.
 *   SATZ_RENDER_CLASS=ink.satz.CheckLearnPause render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckLearnPause {
    private static final long H=3_600_000L,T0=1_765_400_000_000L;
    private SharedPreferences prefs(){SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("check",Context.MODE_PRIVATE);p.edit().clear().commit();return p;}
    @Test public void hourThenLearningAgain(){
        SharedPreferences p=prefs();
        LearnPause.start(p,T0);
        assertTrue(p.getBoolean("private",false));assertEquals(T0+H,LearnPause.until(p));
        assertFalse(LearnPause.expire(p,T0+H-1));assertTrue(p.getBoolean("private",false));
        assertTrue(LearnPause.expire(p,T0+H));
        assertFalse(p.getBoolean("private",false));assertEquals(0,LearnPause.until(p));assertFalse(p.contains(LearnPause.PREF));
    }
    @Test public void endedByHand(){
        SharedPreferences p=prefs();LearnPause.start(p,T0);
        // Private input turned off by hand: the end time is gone, nothing turns on or off later.
        p.edit().putBoolean("private",false).commit();
        assertEquals(0,LearnPause.until(p));assertFalse(LearnPause.expire(p,T0+2*H));assertFalse(p.getBoolean("private",false));
        assertFalse(p.contains(LearnPause.PREF));
        // Then on again by hand: private until turned off, the old hour does not end it.
        p.edit().putBoolean("private",true).commit();
        assertFalse(LearnPause.expire(p,T0+3*H));assertTrue(p.getBoolean("private",false));
    }
    @Test public void stop(){
        SharedPreferences p=prefs();LearnPause.start(p,T0);LearnPause.stop(p);
        assertFalse(p.getBoolean("private",false));assertFalse(p.contains(LearnPause.PREF));
    }
    @Test public void permanentPrivateIsNotEnded(){
        SharedPreferences p=prefs();p.edit().putBoolean("private",true).commit();
        assertEquals(0,LearnPause.until(p));assertFalse(LearnPause.expire(p,T0));assertTrue(p.getBoolean("private",false));
        // Starting a pause while private input is on for good keeps it on for good.
        LearnPause.start(p,T0);assertEquals(0,LearnPause.until(p));assertTrue(p.getBoolean("private",false));
    }
    @Test public void clockBack(){
        SharedPreferences p=prefs();LearnPause.start(p,T0);
        // The clock set back by a day: the pause does not stretch; it ends an hour after the first look at the new time (review B2).
        assertFalse(LearnPause.expire(p,T0-24*H));assertTrue(p.getBoolean("private",false));assertEquals(T0-23*H,LearnPause.until(p));
        assertTrue(LearnPause.expire(p,T0-23*H));assertFalse(p.getBoolean("private",false));
    }
    @Test public void offAndOnByHandWithoutALookBetween(){
        // Review B1: switched off and on again by hand (Settings) with nothing reading in between; it stays private for good.
        SharedPreferences p=prefs();LearnPause.start(p,T0);
        LearnPause.forget(p);p.edit().putBoolean("private",false).commit();
        LearnPause.forget(p);p.edit().putBoolean("private",true).commit();
        assertEquals(0,LearnPause.until(p));assertFalse(LearnPause.expire(p,T0+2*H));assertTrue(p.getBoolean("private",false));
    }
    @Test public void readersOutsideTheKeyboardSeeTheEnd(){
        // Review B3: autofill, practice and insights read private input through privateNow, which ends a pause that ran out.
        SharedPreferences p=prefs();LearnPause.start(p,System.currentTimeMillis()-H-1);
        assertFalse(LearnPause.privateNow(p));assertFalse(p.contains(LearnPause.PREF));
        LearnPause.start(p,System.currentTimeMillis());assertTrue(LearnPause.privateNow(p));
    }
}
