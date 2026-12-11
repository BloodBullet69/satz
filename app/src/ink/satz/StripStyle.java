package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;

/**
 * How the strip is drawn (page "Strip design", the maintainer's choice of 2026-12-11, DECISIONS.md): what it stands on while tools and
 * while words show (the band as always, the keyboard's own black, or a capsule as in the dictation bar), a hairline under a
 * black strip, the first word in the accent or brighter, and the dictation key (as always, light or quiet). Four presets set
 * all of them; changing one by hand makes the choice "custom". Without any of these prefs the strip gets the default preset (Black).
 * Only the painting changes, never sizes, touch areas or what the strip holds.
 */
final class StripStyle {
    static final String STYLE="stripStyle",TOOLS="stripToolsBack",WORDS="stripWordsBack",LINE="stripLine",LEAD="stripLead",VOICE="voiceKey";
    static final String BAND="band",BLACK="black",CAPSULE="capsule",CUSTOM="custom";
    /** The presets in the order of the page: Classic (the band as up to 0.10.2), Black (draft A, the default), Capsule (draft B), Plain (draft C). */
    static final String[] PRESETS={"classic","black","capsule","plain"};
    /** Per preset: tools back, words back, line, lead, voice key. */
    private static final String[][] SETS={
        {BAND,BAND,"off","accent","classic"},{BLACK,BLACK,"on","accent","quiet"},{CAPSULE,CAPSULE,"off","accent","light"},{BLACK,BLACK,"off","bright","quiet"}};
    /** The preset a strip without any of these prefs gets: Black with the hairline and the quiet microphone (maintainer, 2026-12-11,
     * after trying 0.10.2), for new and existing users alike; Classic keeps the band as before. */
    static final int DEFAULT=1;
    static final String[] KEYS={TOOLS,WORDS,LINE,LEAD,VOICE};
    /** The values each building block can take, in the order of the page. */
    static final String[][] VALUES={{BAND,BLACK,CAPSULE},{BAND,BLACK,CAPSULE},{"off","on"},{"accent","bright"},{"classic","light","quiet"}};

    final String toolsBack,wordsBack,voice;final boolean line,bright;
    private StripStyle(String[] v){toolsBack=v[0];wordsBack=v[1];line=v[2].equals("on");bright=v[3].equals("bright");voice=v[4];}
    static StripStyle of(SharedPreferences p){return new StripStyle(values(p));}
    /** The five building blocks as stored, each falling back to the default preset (an unknown value too). */
    static String[] values(SharedPreferences p){
        String[] v=new String[KEYS.length];
        for(int i=0;i<KEYS.length;i++){String d=SETS[DEFAULT][i],x=p.getString(KEYS[i],d);v[i]=java.util.Arrays.asList(VALUES[i]).contains(x)?x:d;}
        return v;
    }
    /** The preset the building blocks match, or -1 when they were mixed by hand. */
    static int preset(SharedPreferences p){
        String[] v=values(p);for(int i=0;i<SETS.length;i++)if(java.util.Arrays.equals(SETS[i],v))return i;return -1;
    }
    /** Sets a preset: all building blocks at once. */
    static void preset(SharedPreferences.Editor e,int i){for(int k=0;k<KEYS.length;k++)e.putString(KEYS[k],SETS[i][k]);e.putString(STYLE,PRESETS[i]);}
    /** Sets one building block; the choice becomes the preset it now matches, or "custom". */
    static void set(SharedPreferences p,String key,String value){
        SharedPreferences.Editor e=p.edit();e.putString(key,value);e.apply();
        int i=preset(p);p.edit().putString(STYLE,i<0?CUSTOM:PRESETS[i]).apply();
    }

    /** What the strip stands on with tools (words=false) or words showing; black falls back to the band where it would not read. */
    String back(boolean words,KeyboardTheme.Look look){String b=words?wordsBack:toolsBack;return b.equals(BLACK)&&!look.stripOnBackground()?BAND:b;}
    /** Whether this choice asks for black somewhere this design cannot give it (the page says so). */
    boolean blackRefused(KeyboardTheme.Look look){return (toolsBack.equals(BLACK)||wordsBack.equals(BLACK))&&!look.stripOnBackground();}
    /** Colour of the menu sign: the accent on the band and in the capsule, muted on black. */
    static int knobTint(String back,KeyboardTheme.Look look){return back.equals(BLACK)?look.stripMuted:look.stripPrimary;}
    /** Colour of a suggested word: the first in the accent as always, or brighter with the others muted. */
    int word(boolean lead,KeyboardTheme.Look look){return bright?(lead?look.stripText:look.stripMuted):(lead?look.stripPrimary:look.stripText);}

    /**
     * The strip's background for a back: the band's colour, nothing (the keyboard's background shows) with or without the
     * hairline, or the capsule, which ends before the dictation key (the strip's last child named "Microphone").
     */
    Drawable surface(Context c,String back,KeyboardTheme.Look look,ViewGroup strip){
        switch(back){
            case BLACK:return line?new Line(c,look):null;
            case CAPSULE:return new Capsule(c,capsuleFill(look),capsuleEdge(look),strip);
            default:return new ColorDrawable(look.stripFill);
        }
    }
    /** Left padding the strip's content gets inside a capsule (dp), added to the strip's own. */
    static int capsulePad(String back){return back.equals(CAPSULE)?Style.STRIP_CAPSULE_PAD:0;}
    /** A half of a split strip: the band, nothing, or its own capsule. */
    static Drawable half(Context c,String back,KeyboardTheme.Look look){
        if(back.equals(BLACK))return null;if(!back.equals(CAPSULE))return new ColorDrawable(look.stripFill);
        GradientDrawable pill=new GradientDrawable();pill.setColor(capsuleFill(look));pill.setCornerRadius(Style.dp(c,Style.R_VOICE));
        if(capsuleEdge(look)!=0)pill.setStroke(Math.max(1,Style.dp(c,1)),capsuleEdge(look));
        int v=Style.dp(c,Style.STRIP_CAPSULE_INSET);return new InsetDrawable(pill,0,v,0,v);
    }

    /**
     * The capsule's colour: the strip's band where it stands out from the keyboard's background. Where the two are nearly the
     * same (light designs), the band is lightened, or else darkened by its own text colour, in steps of 4 %, taking the first
     * that shows and keeps the strip's text, muted signs and accent at 4.5:1 (review of #365); where none does, the band.
     */
    /** Contrast the capsule keeps to the background it stands on (a surface, not text). */
    static final double CAPSULE_SHOWS=1.12;
    static int capsuleFill(KeyboardTheme.Look look){
        int base=look.p.background.base(),fill=KeyboardTheme.over(look.stripFill,base);
        if(KeyboardTheme.contrast(fill,base)>=CAPSULE_SHOWS)return look.stripFill;
        for(int toward:new int[]{android.graphics.Color.WHITE,look.stripText})
            for(float a=.08f;a<=.25f;a+=.04f){int mixed=KeyboardTheme.over(KeyboardTheme.withAlpha(toward,a),fill);if(KeyboardTheme.contrast(mixed,base)>=CAPSULE_SHOWS&&reads(look,mixed))return mixed;}
        return look.stripFill;
    }
    /** A fine edge for a capsule whose fill hardly shows on the background (very light designs), else 0. */
    static int capsuleEdge(KeyboardTheme.Look look){
        int base=look.p.background.base();
        return KeyboardTheme.contrast(KeyboardTheme.over(capsuleFill(look),base),base)>=CAPSULE_SHOWS?0:KeyboardTheme.withAlpha(look.stripText,Style.STRIP_CAPSULE_EDGE_ALPHA);
    }
    /** Whether the strip's text, muted signs and accent read on a surface (4.5:1). */
    static boolean reads(KeyboardTheme.Look look,int surface){
        for(int fg:new int[]{look.stripText,look.stripMuted,look.stripPrimary})if(KeyboardTheme.contrast(fg,surface)<KeyboardTheme.TEXT)return false;return true;
    }
    /** The light key's colours (voice key "light" and "Done"): light on dark designs as the dictation bar's stop key, swapped on light ones. */
    static int pill(KeyboardTheme.Look look){return look.dark()?Style.VOICE_LIGHT:Style.VOICE_LIGHT_INK;}
    static int pillInk(KeyboardTheme.Look look){return look.dark()?Style.VOICE_LIGHT_INK:Style.VOICE_LIGHT;}
    /** The dictation key's sign for a voice style: the wave as always, or Lucide mic for light and quiet. */
    static Style.Icon voiceSign(Context c,String voice,KeyboardTheme.Look look){
        switch(voice){
            case "light":{Style.Icon v=new Style.Icon(c,"Mic",pillInk(look));v.size=Style.VOICE_LIGHT_SIGN;return v;}
            case "quiet":{Style.Icon v=new Style.Icon(c,"Mic",look.stripPrimary);v.size=Style.VOICE_QUIET_SIGN;return v;}
            default:return new Style.Icon(c,"Microphone",look.voiceInk());
        }
    }
    /** The surface under the dictation key: today's gradient, the light capsule, or none (quiet: the ripple of the other tools). */
    static Drawable voiceSurface(Context c,String voice,KeyboardTheme.Look look,boolean pressable){
        if(voice.equals("light"))return light(c,look,pressable,Style.VOICE_LIGHT_INSET_V);
        if(voice.equals("quiet"))return null;
        return look.voiceKey(c,pressable);
    }
    /** The light capsule of the voice key and of "Done" (pill colours above). */
    static Drawable light(Context c,KeyboardTheme.Look look,boolean pressable,int insetV){
        GradientDrawable d=new GradientDrawable();d.setColor(pill(look));d.setCornerRadius(Style.dp(c,Style.R_VOICE));
        Drawable face=pressable?new RippleDrawable(ColorStateList.valueOf(KeyboardTheme.withAlpha(pillInk(look),.2f)),d,null):d;
        int h=Style.dp(c,Style.VOICE_LIGHT_INSET_H),v=Style.dp(c,insetV);return new InsetDrawable(face,h,v,h,v);
    }
    /** The voice key as the previews draw it (not pressable). */
    static View voicePreview(Context c,String voice,KeyboardTheme.Look look){
        Style.Icon v=voiceSign(c,voice,look);Drawable d=voiceSurface(c,voice,look,false);if(d!=null)v.setBackground(d);KeyNames.name(v,"Microphone");return v;
    }

    /** Nothing but a hairline at the bottom, inset at both ends. */
    static final class Line extends Drawable{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int inset,height;
        Line(Context c,KeyboardTheme.Look look){p.setColor(KeyboardTheme.withAlpha(look.stripText,Style.STRIP_LINE_ALPHA));inset=Style.dp(c,Style.STRIP_LINE_INSET);height=Math.max(1,Style.dp(c,1));}
        @Override public void draw(Canvas c){android.graphics.Rect b=getBounds();c.drawRect(b.left+inset,b.bottom-height,b.right-inset,b.bottom,p);}
        @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    /** One capsule from the strip's left to the dictation key (or near the right edge), as the dictation bar's. */
    private static final class Capsule extends Drawable{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG),edge=new Paint(Paint.ANTI_ALIAS_FLAG);private final ViewGroup strip;private final int inset,gap;
        Capsule(Context c,int fill,int edgeColor,ViewGroup strip){
            p.setColor(fill);this.strip=strip;inset=Style.dp(c,Style.STRIP_CAPSULE_INSET);gap=Style.dp(c,Style.STRIP_CAPSULE_GAP);
            edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(Math.max(1,Style.dp(c,1)));edge.setColor(edgeColor);
        }
        @Override public void draw(Canvas c){
            android.graphics.Rect b=getBounds();int n=strip.getChildCount();View last=n==0?null:strip.getChildAt(n-1);
            float left=strip.getPaddingLeft()-Style.dp(strip.getContext(),Style.STRIP_CAPSULE_PAD)+inset,top=b.top+inset,bottom=b.bottom-inset;
            float right=last!=null&&(KeyNames.id(last).equals("Microphone")||KeyNames.id(last).equals("Edit done"))?last.getLeft()-gap:b.right-strip.getPaddingRight()-inset;
            if(right<=left||bottom<=top)return;float r=(bottom-top)/2;c.drawRoundRect(left,top,right,bottom,r,r,p);
            if(edge.getColor()!=0){float h=edge.getStrokeWidth()/2;c.drawRoundRect(left+h,top+h,right-h,bottom-h,r-h,r-h,edge);}
        }
        @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
