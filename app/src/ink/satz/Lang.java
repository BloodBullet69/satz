package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;
import java.util.Locale;

/**
 * Typing languages (maintainer, 05.12.2026): German and English together, as Satz always worked, or English only.
 * English only takes German words out of suggestions and corrections (Predictor.ENGLISH_MIN) and shows the app and the
 * keyboard in English whatever the system language is. Pref languages; without it both languages, so nothing changes for
 * anyone who does not choose.
 */
final class Lang {
    static final String PREF="languages",BOTH="de-en",ENGLISH="en";
    private Lang(){}
    static boolean englishOnly(SharedPreferences prefs){return prefs!=null&&ENGLISH.equals(prefs.getString(PREF,BOTH));}
    static boolean englishOnly(Context c){return englishOnly(c.getSharedPreferences("preferences",Context.MODE_PRIVATE));}
    /** The language the texts of this context are shown in (for dates and numbers next to them). */
    static Locale locale(Context c){return c.getResources().getConfiguration().getLocales().get(0);}

    /**
     * The resources a window or service of Satz shows its texts with: its own, or with English only the same ones with the
     * language set to English. Every other part of the configuration (orientation, dark mode, font scale) follows the
     * system: the English copy is made again whenever the system's configuration changes. Used by overriding
     * getResources(), so getString() and every view built on that context follow a change of the switch at its next draw.
     */
    static final class Texts {
        private SharedPreferences prefs;private Configuration from;private Resources english;private volatile boolean only;
        /** Keeps the mode up to date without a lookup on each call (held here: SharedPreferences keeps listeners weakly). */
        private final SharedPreferences.OnSharedPreferenceChangeListener watch=(p,key)->{if(key==null||PREF.equals(key))only=englishOnly(p);};
        Resources of(Context c,Resources system){
            if(prefs==null){prefs=c.getSharedPreferences("preferences",Context.MODE_PRIVATE);prefs.registerOnSharedPreferenceChangeListener(watch);only=englishOnly(prefs);}
            if(!only)return system;
            Configuration now=system.getConfiguration();
            if(english==null||!now.equals(from)){
                from=new Configuration(now);Configuration shown=new Configuration(now);shown.setLocales(new LocaleList(Locale.ENGLISH));
                english=c.createConfigurationContext(shown).getResources();
            }
            return english;
        }
    }
}
