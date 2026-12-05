package ink.satz;

import android.content.Context;
import android.widget.LinearLayout;

/**
 * Where a build variant plugs into the settings. The normal build compiles nothing of a variant, so its page is looked
 * up by name: without the class there is no row and no page, and nothing else in the app knows the variant exists.
 */
final class Variant {
    private Variant(){}
    /** A settings page a variant brings along: its row on the home page and what it draws. */
    interface Page {
        /** Internal page name, as Settings keeps it in its trail. */
        String name();
        int icon();
        String title(Context c);
        String detail(Context c);
        void build(Settings a,Kit ui,LinearLayout body,Runnable redraw);
    }
    /** The page of the variant this build holds, or null in the normal build. */
    static final Page PAGE=load("ink.satz.VariantPage");
    private static Page load(String name){
        try{return (Page)Class.forName(name).getDeclaredConstructor().newInstance();}
        catch(ReflectiveOperationException|RuntimeException|LinkageError absent){return null;}
    }
}
