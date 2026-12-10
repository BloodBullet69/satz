package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import ink.satz.Style.Type;
import ink.satz.keyboard.R;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static ink.satz.Style.*;

/**
 * "Neu in Satz" (maintainer, 07.12. and 08.12.2026): after a real update the app shows, once, what changed, on a dialog
 * card when it is opened; under About the whole list stays readable. The texts are written for each release into
 * assets/whatsnew.txt by the rule in docs/releases/README.md and checked by scripts/release/check_whatsnew.py.
 *
 * An update is told from a new installation by the package's install and update times: a new installation (also after
 * an uninstall) has both equal and shows nothing. The last version whose news were closed is kept as its versionCode
 * (pref whatsNewSeen). A version marked quiet in the file is listed under About but opens no card.
 */
final class WhatsNew {
    static final String FILE="whatsnew.txt",SEEN="whatsNewSeen",FROM="whatsNewFrom",PAGE="What's new";
    static final int NEW=0,BETTER=1,FIXED=2;
    /** At most this many versions stand on the card after an update that skipped some; the rest are on the page. */
    static final int CARD_VERSIONS=3;
    private WhatsNew(){}

    static final class Line{
        final int kind;final String lead,text;
        /** A main novelty (kind written "neu!" in the file): it stands out from the small things and fixes. */
        final boolean major;
        Line(int kind,String lead,String text){this(kind,lead,text,false);}
        Line(int kind,String lead,String text,boolean major){this.kind=kind;this.lead=lead;this.text=text;this.major=major;}
    }
    static final class Version{
        final String name;final long code;final boolean quiet;final List<Line> lines=new ArrayList<>();
        Version(String name,long code,boolean quiet){this.name=name;this.code=code;this.quiet=quiet;}
    }

    /** Every version in the file, newest first, in the language the app shows its texts in. Empty when the file is missing or unreadable. */
    static List<Version> all(Context c){
        boolean german="de".equals(c.getString(R.string.whatsnew_lang));List<Version> out=new ArrayList<>();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getAssets().open(FILE),StandardCharsets.UTF_8))){
            Version v=null;
            for(String raw;(raw=in.readLine())!=null;){
                String line=raw.trim();if(line.isEmpty()||line.startsWith("#"))continue;
                if(line.startsWith("==")){
                    String[] head=line.substring(2).trim().split("\\s+");v=null;
                    if(head.length<2)continue;
                    try{v=new Version(head[0],Long.parseLong(head[1]),head.length>2&&head[2].equals("leise"));out.add(v);}catch(NumberFormatException ignored){}
                    continue;
                }
                String[] part=line.split("\\|",-1);if(v==null||part.length!=3)continue;
                String tag=part[0].trim();boolean major=tag.endsWith("!");if(major)tag=tag.substring(0,tag.length()-1).trim();
                int kind=kind(tag);String text=part[german?1:2].trim();if(kind<0||text.isEmpty())continue;
                major&=kind==NEW;   // only something new can be a main novelty
                int colon=text.indexOf(": ");
                v.lines.add(colon>0?new Line(kind,text.substring(0,colon),text.substring(colon+2),major):new Line(kind,null,text,major));
            }
        }catch(IOException missing){return new ArrayList<>();}
        out.removeIf(v->v.lines.isEmpty());
        return out;
    }
    private static int kind(String s){return s.equals("neu")?NEW:s.equals("besser")?BETTER:s.equals("behoben")?FIXED:-1;}

    /** The installed versionCode, or -1 when the package cannot be read. */
    static long installed(Context c){if(installedCode<0){PackageInfo p=info(c);installedCode=p==null?-1:p.getLongVersionCode();}return installedCode;}
    /** Read once per process: an update ends the process, so the installed version cannot change under it. */
    static long installedCode=-1;
    private static PackageInfo info(Context c){try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0);}catch(PackageManager.NameNotFoundException e){return null;}}

    /**
     * The last version whose news count as read. On the first call after a new installation that is the installed
     * version (and is written down, so the next update is recognised). After the first update from a version without
     * this feature everything before the installed version counts as read; that starting point is written down apart
     * (pref whatsNewFrom), not as read, so a card that was not closed still shows after a later update (#299).
     */
    static long seen(Context c,SharedPreferences prefs){
        if(prefs.contains(SEEN))return prefs.getInt(SEEN,0);
        if(prefs.contains(FROM))return prefs.getInt(FROM,0);
        PackageInfo p=info(c);if(p==null)return Long.MAX_VALUE;
        long now=p.getLongVersionCode();
        if(p.lastUpdateTime<=p.firstInstallTime){prefs.edit().putInt(SEEN,(int)now).apply();return now;}
        prefs.edit().putInt(FROM,(int)(now-1)).apply();return now-1;
    }
    /** The versions this installation has not shown yet, newest first; quiet ones are left out. */
    static List<Version> pending(Context c,SharedPreferences prefs){
        long seen=seen(c,prefs),now=installed(c);List<Version> out=new ArrayList<>();
        if(now<=seen)return out;
        for(Version v:all(c))if(v.code>seen&&v.code<=now&&!v.quiet)out.add(v);
        return out;
    }
    /** True while an update brought news that were not closed yet (for a sign elsewhere, without reading the file each time). */
    static boolean unread(Context c,SharedPreferences prefs){return prefs!=null&&installed(c)>seen(c,prefs)&&!pending(c,prefs).isEmpty();}
    /** The news up to the installed version count as read. */
    static void markSeen(Context c,SharedPreferences prefs){long now=installed(c);if(now>0)prefs.edit().putInt(SEEN,(int)now).apply();}

    // ---- drawing ------------------------------------------------------------------------------

    private static final int[] KIND_LABELS={R.string.whatsnew_new,R.string.whatsnew_better,R.string.whatsnew_fixed};

    /** One line: the name of the thing in the row title's weight and colour, then its sentence in secondary text. */
    static CharSequence line(Context c,Line l,Style.Theme t){
        SpannableStringBuilder s=new SpannableStringBuilder();
        if(l.lead!=null){
            s.append(l.lead).append(": ");
            s.setSpan(new TypefaceSpan(Style.typeface(c,Type.ROW_TITLE)),0,s.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(t.textPrimary),0,s.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s.append(l.text);
    }
    /** A main novelty: the name in the accent colour and the row title's weight, then its sentence in primary text. */
    static CharSequence majorLine(Context c,Line l,Style.Theme t){
        SpannableStringBuilder s=new SpannableStringBuilder();
        if(l.lead!=null){
            s.append(l.lead).append(": ");
            s.setSpan(new TypefaceSpan(Style.typeface(c,Type.ROW_TITLE)),0,s.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(t.accent),0,s.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s.append(l.text);
    }
    /** The lines of one version, grouped by kind under a small label (New, Improved, Fixed), in that order. */
    static void lines(Kit ui,ViewGroup parent,Version v){
        Context c=parent.getContext();boolean first=true;
        // Main novelties come first, each on its own tonal block: accent name, primary sentence, the usual "New" label
        // (the label, not the colour alone, says what it is). The small things follow under their kind.
        for(Line l:v.lines)if(l.major){
            LinearLayout block=ui.column();block.setBackground(bg(ui.t.accentContainer,R_INNER,c));
            int pad=ui.d(INLINE_GAP*2);block.setPadding(pad,pad,pad,pad);
            ui.add(block,ui.text(c.getString(R.string.whatsnew_new),Type.OVERLINE,ui.t.accent),0);
            ui.add(block,ui.text(majorLine(c,l,ui.t),Type.BODY,ui.t.textPrimary),STACK_TIGHT);
            ui.add(parent,block,first?0:INLINE_GAP);first=false;
        }
        for(int kind=NEW;kind<=FIXED;kind++){
            boolean any=false;
            for(Line l:v.lines)if(l.kind==kind&&!l.major){
                if(!any){TextView label=ui.text(c.getString(KIND_LABELS[kind]),Type.OVERLINE,ui.t.textTertiary);ui.add(parent,label,first?0:TITLE_TO_CONTENT);any=true;first=false;}
                ui.add(parent,ui.text(line(c,l,ui.t),Type.BODY,ui.t.textSecondary),INLINE_GAP);
            }
        }
    }

    /**
     * The card after an update: the news of the versions not shown yet (the newest few), "All versions" and OK. Every way
     * of closing it by hand (OK, Back, a tap beside it, All versions) counts as read; a card taken down with its window
     * (the window ends) does not, so it comes again at the next opening.
     */
    static Kit.Ask show(Kit ui,SharedPreferences prefs,List<Version> pending,Runnable allVersions){
        Context c=ui.c;int shown=Math.min(CARD_VERSIONS,pending.size());
        // One version names itself in the title; several stand each under their number below a plain title.
        Kit.Ask ask=ui.ask(shown>1?c.getString(R.string.whatsnew_title):c.getString(R.string.whatsnew_title_version,pending.get(0).name),null);
        LinearLayout box=ask.inset();
        for(int i=0;i<shown;i++){
            Version v=pending.get(i);
            if(shown>1){TextView name=ui.text(c.getString(R.string.whatsnew_version,v.name),Type.ROW_TITLE,ui.t.textPrimary);ui.add(box,name,i==0?0:TITLE_TO_CONTENT);}
            LinearLayout group=ui.column();ui.add(box,group,shown>1?INLINE_GAP:0);lines(ui,group,v);
        }
        ask.dialog.setOnCancelListener(d->markSeen(c,prefs));
        ask.action(c.getString(R.string.whatsnew_all),Kit.QUIET,()->{markSeen(c,prefs);allVersions.run();});
        ask.action(c.getString(R.string.whatsnew_ok),Kit.PRIMARY,()->markSeen(c,prefs));
        return ask.show();
    }

    /** The page under About: every version, newest first, each on a card of its own under its number. */
    static void page(Kit ui,ViewGroup body){
        Context c=body.getContext();List<Version> all=all(c);
        if(all.isEmpty()){ui.emptyState(ui.card(body),R.drawable.ic_lucide_sparkles,null,c.getString(R.string.whatsnew_empty));return;}
        long now=installed(c);
        for(Version v:all){
            ui.sectionLabel(body,c.getString(R.string.whatsnew_version,v.name),v.code==now?c.getString(R.string.whatsnew_installed):null);
            lines(ui,ui.card(body),v);
        }
    }
}
