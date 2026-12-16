package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Keyboard designs (Design Stufe 2): the keyboard paints itself from a design file in assets/themes, format 1
 * (catalog.json and one file per design). A design only changes how the keys are painted, never a size, a touch area or
 * a touch profile. Every file is checked when it is read: wrong structure, an unknown format or text that fails the
 * contrast rules leaves it out, and with no usable file at all the keyboard keeps "satz-schwarz", whose values also
 * stand here in the code (the keyboard of 0.8.5).
 *
 * A design is held as three building blocks, so that a later step can mix them (FORMAT.md, "Bausteine mischen"):
 * the colour world (Palette), the form (Form) and the type (Font). Look puts one of each together with a chosen accent.
 */
final class KeyboardTheme {
    private KeyboardTheme(){}
    /** Key classes of the format (keys.<klasse>). */
    enum Part {LETTER,PUNCT,MODIFIER,SWITCH,SPACE,ACTION}
    static final String DEFAULT="satz-schwarz",ASSETS="themes/";
    /** Stand-ins for "accent" and "onAccent" in a palette until a Look resolves them (fully transparent, never a real colour of a file). */
    private static final int REF_ACCENT=0x00acce01,REF_ON_ACCENT=0x00acce02;

    static final class Accent {
        final String id;final int color,on;
        Accent(String id,int color,int on){this.id=id;this.color=color;this.on=on;}
    }
    /** Background behind strip and keys: solid, linear, layers (with radial layers on top). */
    static final class Backdrop {
        final String type;final int color,angle;final int[] colors;final float centerX,centerY,radius;final Backdrop[] layers;
        Backdrop(String type,int color,int angle,int[] colors,float cx,float cy,float radius,Backdrop[] layers){
            this.type=type;this.color=color;this.angle=angle;this.colors=colors;centerX=cx;centerY=cy;this.radius=radius;this.layers=layers;
        }
        static Backdrop solid(int color){return new Backdrop("solid",color,0,null,0,0,0,null);}
        /** Every opaque colour the background can show (the worst cases for contrast, as tools/themes.py counts them). */
        List<Integer> colours(){
            List<Integer> out=new ArrayList<>();
            if(type.equals("solid")){out.add(over(color,0xff000000));return out;}
            if(type.equals("linear")){for(int c:colors)out.add(over(c,0xff000000));return out;}
            out.addAll(layers[0].colours());
            for(int i=1;i<layers.length;i++){
                Backdrop l=layers[i];int[] cs=l.type.equals("solid")?new int[]{l.color}:l.colors;List<Integer> next=new ArrayList<>(out);
                for(int c:cs)for(int base:out)next.add(over(c,base));out=next;
            }
            return out;
        }
        /** One colour standing for the whole background (the first it shows). */
        int base(){return colours().get(0);}
        /** Solid backgrounds stay a plain colour (as the keyboard of 0.8.5 set it); the others are drawn to the view's size. */
        Drawable drawable(){return type.equals("solid")?new ColorDrawable(color):new Paint(this);}
        private static final class Paint extends Drawable {
            private final Backdrop b;private final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG|android.graphics.Paint.DITHER_FLAG);
            Paint(Backdrop b){this.b=b;}
            @Override public void draw(Canvas c){Rect r=getBounds();if(b.layers==null)layer(c,b,r);else for(Backdrop l:b.layers)layer(c,l,r);}
            private void layer(Canvas c,Backdrop l,Rect r){
                p.setShader(null);
                switch(l.type){
                case "solid":p.setColor(l.color);break;
                case "linear":{
                    // CSS: 0 deg points up, 90 deg to the right; the gradient line runs through the centre and just reaches the corners.
                    double a=Math.toRadians(l.angle);float dx=(float)Math.sin(a),dy=(float)-Math.cos(a);
                    float half=(float)(Math.abs(r.width()*Math.sin(a))+Math.abs(r.height()*Math.cos(a)))/2;
                    float[] stops=new float[l.colors.length];for(int i=0;i<stops.length;i++)stops[i]=i/(float)(stops.length-1);
                    p.setColor(0xff000000);p.setShader(new LinearGradient(r.exactCenterX()-dx*half,r.exactCenterY()-dy*half,r.exactCenterX()+dx*half,r.exactCenterY()+dy*half,l.colors,stops,Shader.TileMode.CLAMP));break;
                }
                case "radial":{
                    float radius=Math.max(1,l.radius*r.width());
                    p.setColor(0xff000000);p.setShader(new RadialGradient(r.left+l.centerX*r.width(),r.top+l.centerY*r.height(),radius,l.colors,null,Shader.TileMode.CLAMP));break;
                }
                default:return;
                }
                c.drawRect(r,p);
            }
            @Override public void setAlpha(int alpha){}
            @Override public void setColorFilter(ColorFilter f){}
            @Override public int getOpacity(){return PixelFormat.OPAQUE;}
        }
    }

    /** Colour world: background and every colour of keys, strip, popups and panels. */
    static final class Palette {
        final boolean dark;final Backdrop background;
        final int[] fill=new int[6],text=new int[6],border=new int[6],edge=new int[6];final boolean[] hasFill=new boolean[6],hasBorder=new boolean[6],hasEdge=new boolean[6];
        int hint,active,stripFill,stripText,stripMuted,stripPrimary,popupFill,popupText,panelKey,panelControl,panelText,panelMuted,pressed;
        int[] voiceFill=Style.VOICE_FILL.clone();int voiceEdge=Style.VOICE_EDGE,voiceInk=Style.VOICE_INK;
        Accent accent;final List<Accent> options=new ArrayList<>();
        Palette(boolean dark,Backdrop background){this.dark=dark;this.background=background;}
    }
    /** Form: sizes in dp and which parts each key class paints. */
    static final class Form {
        float radius,pillRadius,gapH,gapV,pillInsetH,pillInsetV,borderWidth,edgeHeight;boolean hintTop;
        final boolean[] pill=new boolean[6],fill=new boolean[6],border=new boolean[6],edge=new boolean[6];
    }
    /** Type: family and the factor on the key labels (22/17/14/12 sp), not on the strip. */
    static final class Font {
        final String family;final float scale;
        Font(String family,float scale){this.family=family;this.scale=scale;}
        /** Null for the plain system font, so a key keeps the typeface it had before designs existed. */
        Typeface typeface(Context c){
            switch(family){
            case "system-light":return Typeface.create(Typeface.DEFAULT,300,false);
            case "system-medium":return Typeface.create(Typeface.DEFAULT,500,false);
            case "serif":return Typeface.SERIF;
            case "mono":return Style.mono(c,400);
            default:return null;
            }
        }
    }
    /** One design file: name, description, group, pair and its three building blocks. */
    static final class Design {
        final String id,group,pair;final String[] name,description;final Palette palette;final Form form;final Font font;
        Design(String id,String group,String pair,String[] name,String[] description,Palette palette,Form form,Font font){
            this.id=id;this.group=group;this.pair=pair;this.name=name;this.description=description;this.palette=palette;this.form=form;this.font=font;
        }
        boolean dark(){return palette.dark;}
        String name(Context c){return german(c)?name[0]:name[1];}
        String description(Context c){return german(c)?description[0]:description[1];}
        private static boolean german(Context c){return "de".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());}
    }

    // ---- the catalogue ----------------------------------------------------------------------------

    private static List<Design> catalogue;private static String defaultId=DEFAULT;
    /** The designs offered, in the order of catalog.json; never empty (satz-schwarz from the code at least). */
    static synchronized List<Design> all(Context c){
        if(catalogue!=null)return catalogue;
        List<Design> list=new ArrayList<>();
        try{
            JSONObject catalog=new JSONObject(read(c,ASSETS+"catalog.json"));
            if(catalog.optInt("format")==1){
                JSONArray order=catalog.getJSONArray("order");
                for(int i=0;i<order.length();i++){
                    String id=order.getString(i);
                    try{Design d=parse(new JSONObject(read(c,ASSETS+id+".json")));if(d.id.equals(id)&&readable(d)==null)list.add(d);}
                    catch(IOException|JSONException|RuntimeException broken){} // left out; the others stay
                }
                String wanted=catalog.optString("default",DEFAULT);for(Design d:list)if(d.id.equals(wanted))defaultId=wanted;
            }
        }catch(IOException|JSONException|RuntimeException missing){}
        boolean original=false;for(Design d:list)original|=d.id.equals(DEFAULT);
        if(!original)list.add(0,builtIn());
        // A pair needs both sides; one whose other side is missing simply does not follow the system.
        List<Design> out=new ArrayList<>();for(Design d:list){
            boolean paired=false;if(d.pair!=null)for(Design o:list)paired|=o.id.equals(d.pair)&&d.id.equals(o.pair)&&o.dark()!=d.dark();
            out.add(paired||d.pair==null?d:new Design(d.id,d.group,null,d.name,d.description,d.palette,d.form,d.font));
        }
        if(defaultId.equals(DEFAULT)||find(out,defaultId)==null)defaultId=DEFAULT;
        return catalogue=Collections.unmodifiableList(out);
    }
    private static Design find(List<Design> list,String id){for(Design d:list)if(d.id.equals(id))return d;return null;}
    static Design design(Context c,String id){Design d=find(all(c),id);return d!=null?d:find(all(c),defaultId);}
    private static String read(Context c,String path)throws IOException{
        try(InputStream in=c.getAssets().open(path)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))>0)out.write(buffer,0,n);
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }

    // ---- the chosen design ------------------------------------------------------------------------

    /** Preferences: the chosen design (id), its accent (option id) and whether a pair follows the system's dark mode. */
    static final String PREF_THEME="theme",PREF_ACCENT="themeAccent",PREF_SYSTEM="themeSystem";
    /** The design the keyboard shows now: the chosen one, or the other side of its pair when it follows the system. */
    /** True when the system's dark mode is the one this design is made for, so "switch with the system" shows it. */
    static boolean follows(Context c,Design d){
        return ((c.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES)==d.dark();
    }
    static Design shown(Context c,SharedPreferences prefs){
        String chosen=prefs.getString(PREF_THEME,defaultId(c));
        if(CUSTOM.equals(chosen))return mix(c,prefs).design;
        return paired(c,prefs,design(c,chosen));
    }
    /** The design or, where the setting follows the system and the system shows the other brightness, its partner. */
    private static Design paired(Context c,SharedPreferences prefs,Design d){
        if(d.pair!=null&&prefs.getBoolean(PREF_SYSTEM,false)){
            if(!follows(c,d)){Design other=find(all(c),d.pair);if(other!=null)d=other;}
        }
        return d;
    }
    static String defaultId(Context c){all(c);return defaultId;}
    /**
     * The accent of a design: the stored option, else the colour of the accent setting from before designs (sage, ice,
     * apricot, lavender keep their id), else the design's first.
     */
    static Accent accent(Design d,SharedPreferences prefs){
        if(d.palette.options.isEmpty())return d.palette.accent;
        String id=prefs.getString(PREF_ACCENT,null);
        if(id==null){int legacy=prefs.getInt("accent",Style.ACCENT);for(Accent a:DEFAULT_OPTIONS)if(a.color==legacy)id=a.id;}
        for(Accent a:d.palette.options)if(a.id.equals(id))return a;
        return d.palette.options.get(0);
    }
    /** The accent options of satz-schwarz, as the accent setting of 0.8.5 offered them. */
    private static final List<Accent> DEFAULT_OPTIONS=Arrays.asList(new Accent("sage",Style.ACCENT,Style.DARK),new Accent("ice",0xffadd9ef,Style.DARK),
        new Accent("apricot",0xfff0c2a2,Style.DARK),new Accent("lavender",0xffd0bfee,Style.DARK),
        // Added with 0.11.3 (maintainer, 2026-12-15); the first four are the accent setting of 0.8.5.
        new Accent("neutral",0xffececee,Style.DARK),new Accent("gold",0xffead79a,Style.DARK),new Accent("rose",0xfff2b9c8,Style.DARK),new Accent("coral",0xfff5a38f,Style.DARK));
    /** Saves a chosen accent; the old integer setting follows, so a downgrade keeps the colour. */
    static void chooseAccent(SharedPreferences prefs,Design d,Accent a){
        SharedPreferences.Editor e=prefs.edit().putString(PREF_ACCENT,a.id);
        for(Accent o:DEFAULT_OPTIONS)if(o.id.equals(a.id))e.putInt("accent",o.color);
        e.apply();
    }
    // ---- a design of one's own: building blocks of several designs (FORMAT.md, "Bausteine mischen") ----

    /** Id of the mixed design in PREF_THEME, and where each of its building blocks comes from (ids of designs). */
    /** Every setting of the mixed design begins with this (the keyboard draws again when one changes). */
    static final String MIX_PREFS="mix";
    static final String CUSTOM="eigenes",PREF_MIX_BACK="mixBackground",PREF_MIX_KEYS="mixKeys",PREF_MIX_FORM="mixForm",PREF_MIX_FONT="mixFont",PREF_MIX_ACCENT="mixAccent";
    /**
     * A mixed design and what became of the wishes. The background's design also gives strip, popups, panels and the
     * dictation key, since those stand on the background. Key colours, form and type are taken as wished. Where a key
     * class would not read on that background, it gets a plate: its own fill is painted even if the form leaves it out,
     * and if that is not enough, the background its colours were made for is laid under it. Its design reads there, so
     * every key stays readable. An accent that does not stand out gives way to the background's own.
     */
    static final class Mix {
        final Design design;final Design back,keys,form;final Font font;final Accent accent;
        /** Key classes that got a plate to stay readable, and whether the accent is the wished one. */
        final boolean[] plated=new boolean[6];final boolean accentKept;
        Mix(Design design,Design back,Design keys,Design form,Font font,Accent accent,boolean[] plated,boolean accentKept){
            this.design=design;this.back=back;this.keys=keys;this.form=form;this.font=font;this.accent=accent;System.arraycopy(plated,0,this.plated,0,6);this.accentKept=accentKept;
        }
        boolean anyPlated(){for(boolean k:plated)if(k)return true;return false;}
    }
    /** The accents a mix can take: every design's own, each named "design" or "design:option". */
    static Accent mixAccent(Context c,String key){
        if(key==null)return null;int cut=key.indexOf(':');Design d=find(all(c),cut<0?key:key.substring(0,cut));if(d==null)return null;
        if(cut<0)return d.palette.options.isEmpty()?d.palette.accent:d.palette.options.get(0);
        for(Accent a:d.palette.options)if(a.id.equals(key.substring(cut+1)))return a;
        return null;
    }
    /** Mixes kept under a name (MixPage): a JSON list in one setting, at most MIX_SAVED_MAX. The one being worked on stays in the five settings above. */
    static final String PREF_MIX_SAVED="mixSaved";static final int MIX_SAVED_MAX=12,MIX_NAME_MAX=24;
    static final class Saved {
        final String name,back,keys,form,font,accent;
        Saved(String name,String back,String keys,String form,String font,String accent){this.name=name;this.back=back;this.keys=keys;this.form=form;this.font=font;this.accent=accent;}
        boolean same(Saved o){return back.equals(o.back)&&keys.equals(o.keys)&&form.equals(o.form)&&font.equals(o.font)&&accent.equals(o.accent);}
    }
    /** The kept mixes; a list that cannot be read counts as empty, an entry that cannot be read is left out. */
    static List<Saved> saved(SharedPreferences prefs){
        List<Saved> out=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(prefs.getString(PREF_MIX_SAVED,"[]"));
            for(int i=0;i<a.length()&&out.size()<MIX_SAVED_MAX;i++){
                JSONObject o=a.optJSONObject(i);if(o==null)continue;String name=o.optString("name","").trim();if(name.isEmpty())continue;
                out.add(new Saved(name.length()>MIX_NAME_MAX?name.substring(0,MIX_NAME_MAX):name,o.optString("back"),o.optString("keys"),o.optString("form"),o.optString("font"),o.optString("accent")));
            }
        }catch(JSONException unreadable){}
        return out;
    }
    static void keep(SharedPreferences prefs,List<Saved> list){
        JSONArray a=new JSONArray();
        try{for(Saved s:list)a.put(new JSONObject().put("name",s.name).put("back",s.back).put("keys",s.keys).put("form",s.form).put("font",s.font).put("accent",s.accent));}catch(JSONException never){}
        prefs.edit().putString(PREF_MIX_SAVED,a.toString()).apply();
    }
    /** The mix being worked on, as its five origins. */
    static Saved working(Context c,SharedPreferences prefs,String name){
        Mix m=mix(c,prefs);String accent=prefs.getString(PREF_MIX_ACCENT,null);
        if(!prefs.contains(PREF_MIX_BACK))accent=m.back.palette.options.isEmpty()?m.back.id:m.back.id+":"+m.accent.id;
        return new Saved(name,m.back.id,m.keys.id,m.form.id,m.font.family,accent==null?m.back.id:accent);
    }
    static Mix mix(Context c,Saved s){return mix(design(c,s.back),design(c,s.keys),design(c,s.form),font(s.font,design(c,s.form).font),mixAccent(c,s.accent));}
    /** Makes a kept mix the one being worked on, and the keyboard's design. */
    static void use(SharedPreferences prefs,Saved s){
        prefs.edit().putString(PREF_MIX_BACK,s.back).putString(PREF_MIX_KEYS,s.keys).putString(PREF_MIX_FORM,s.form).putString(PREF_MIX_FONT,s.font).putString(PREF_MIX_ACCENT,s.accent).putString(PREF_THEME,CUSTOM).apply();
    }
    private static Mix mixed;private static String mixedKey;
    static synchronized Mix mix(Context c,SharedPreferences prefs){
        // Before the first change the mix is the chosen design itself, so the page starts from what the keyboard shows.
        if(!prefs.contains(PREF_MIX_BACK)){
            String chosen=prefs.getString(PREF_THEME,defaultId(c));Design d=CUSTOM.equals(chosen)?design(c,defaultId(c)):paired(c,prefs,design(c,chosen));
            return mix(d,d,d,d.font,accent(d,prefs));
        }
        String fallback=defaultId(c),b=prefs.getString(PREF_MIX_BACK,fallback),k=prefs.getString(PREF_MIX_KEYS,b),f=prefs.getString(PREF_MIX_FORM,k),t=prefs.getString(PREF_MIX_FONT,""),a=prefs.getString(PREF_MIX_ACCENT,b);
        String key=b+"|"+k+"|"+f+"|"+t+"|"+a;
        if(mixed==null||!key.equals(mixedKey)){mixed=mix(design(c,b),design(c,k),design(c,f),font(t,design(c,f).font),mixAccent(c,a));mixedKey=key;}
        return mixed;
    }
    /** A family as the type of a mix; serif and mono run wide, so they are set a little smaller, as in the designs that use them. */
    static Font font(String family,Font fallback){
        if(fallback!=null&&family.equals(fallback.family))return fallback; // the form's own type keeps its own size (#560)
        switch(family){
        case "system":case "system-light":case "system-medium":return new Font(family,1f);
        case "serif":return new Font(family,.92f);
        case "mono":return new Font(family,.95f);
        default:return fallback;
        }
    }
    static Mix mix(Design back,Design keys,Design form,Font font,Accent wished){
        Accent own=back.palette.options.isEmpty()?back.palette.accent:back.palette.options.get(0);
        for(Accent accent:wished==null?new Accent[]{own}:new Accent[]{wished,own}){
            Palette p=blend(back.palette,keys.palette,accent);Form f=copy(form.form);boolean[] plated=new boolean[6];
            List<Integer> base=p.background.colours();
            for(Part part:Part.values()){
                int i=part.ordinal();if(part==Part.ACTION&&new Look(mixedDesign(p,f,font),accent).worstFill(part,base)<SIGN)continue; // the accent's matter, below
                if(new Look(mixedDesign(p,f,font),accent).broken(part,base)==null)continue;
                plated[i]=true;
                if(!f.fill[i]&&p.hasFill[i]){f.fill[i]=true;if(new Look(mixedDesign(p,f,font),accent).broken(part,base)==null)continue;}
                // The plate: this class's fill over the background it was made for, opaque. Of that background's colours the one the label reads best on.
                int best=0;double most=-1;
                for(int under:keys.palette.background.colours()){
                    int plate=keys.palette.hasFill[i]?over(ref(keys.palette.fill[i],accent),under):under;double c=contrast(ref(p.text[i],accent),plate);
                    if(c>most){most=c;best=plate;}
                }
                p.fill[i]=best;p.hasFill[i]=true;f.fill[i]=true;
                // Shift's lit sign may name the accent, which need not stand out on this plate: then the accent of the keys' design, else the label.
                if(part==Part.MODIFIER&&new Look(mixedDesign(p,f,font),accent).broken(part,base)!=null){
                    int kind=keys.palette.options.isEmpty()?keys.palette.accent.color:keys.palette.options.get(0).color;
                    p.active=contrast(kind,best)>=SIGN?kind:ref(p.text[i],accent);
                }
            }
            // Plates need room between them: a form without gaps (letters straight on the background) gets the usual ones.
            for(Part part:new Part[]{Part.LETTER,Part.PUNCT,Part.MODIFIER})if(plated[part.ordinal()]&&!f.pill[part.ordinal()]){f.gapH=Math.max(f.gapH,2.5f);f.gapV=Math.max(f.gapV,4f);}
            Design d=mixedDesign(p,f,font);
            if(new Look(d,accent).broken()==null)return new Mix(d,back,keys,form,font,accent,plated,accent==wished||wished==null);
        }
        return new Mix(mixedDesign(blend(back.palette,back.palette,own),back.form,font),back,keys,form,font,own,new boolean[6],false);
    }
    private static int ref(int c,Accent a){return c==REF_ACCENT?a.color:c==REF_ON_ACCENT?a.on:c;}
    private static Form copy(Form o){
        Form f=new Form();f.radius=o.radius;f.pillRadius=o.pillRadius;f.gapH=o.gapH;f.gapV=o.gapV;f.pillInsetH=o.pillInsetH;f.pillInsetV=o.pillInsetV;f.borderWidth=o.borderWidth;f.edgeHeight=o.edgeHeight;f.hintTop=o.hintTop;
        for(int i=0;i<6;i++){f.pill[i]=o.pill[i];f.fill[i]=o.fill[i];f.border[i]=o.border[i];f.edge[i]=o.edge[i];}
        return f;
    }
    private static Design mixedDesign(Palette p,Form f,Font font){
        return new Design(CUSTOM,"eigenes",null,new String[]{"Eigenes Design","Your own design"},new String[]{"Aus Bausteinen anderer Designs zusammengestellt.","Put together from building blocks of other designs."},p,f,font);
    }
    /** The background's colour world with the key colours of another. */
    private static Palette blend(Palette back,Palette keys,Accent accent){
        Palette p=new Palette(back.dark,back.background);
        for(int i=0;i<6;i++){p.fill[i]=keys.fill[i];p.text[i]=keys.text[i];p.border[i]=keys.border[i];p.edge[i]=keys.edge[i];p.hasFill[i]=keys.hasFill[i];p.hasBorder[i]=keys.hasBorder[i];p.hasEdge[i]=keys.hasEdge[i];}
        p.hint=keys.hint;p.active=keys.active;
        p.stripFill=back.stripFill;p.stripText=back.stripText;p.stripMuted=back.stripMuted;p.stripPrimary=back.stripPrimary;p.popupFill=back.popupFill;p.popupText=back.popupText;
        p.panelKey=back.panelKey;p.panelControl=back.panelControl;p.panelText=back.panelText;p.panelMuted=back.panelMuted;p.pressed=back.pressed;
        p.voiceFill=back.voiceFill.clone();p.voiceEdge=back.voiceEdge;p.voiceInk=back.voiceInk;p.accent=accent;
        return p;
    }

    private static Look cached;
    /** The look the keyboard paints with now. */
    static Look current(Context c,SharedPreferences prefs){
        Design d=shown(c,prefs);Accent a=accent(d,prefs);
        if(cached==null||cached.design!=d||cached.accent!=a)cached=new Look(d,a);
        return cached;
    }
    static Look current(Context c){return current(c,c.getSharedPreferences("preferences",Context.MODE_PRIVATE));}

    // ---- reading a file ---------------------------------------------------------------------------

    static Design parse(JSONObject t)throws JSONException{
        if(t.getInt("format")!=1)throw new JSONException("format");
        String id=t.getString("id");
        JSONObject name=t.getJSONObject("name"),description=t.getJSONObject("description");
        String scheme=t.getString("scheme");if(!scheme.equals("dark")&&!scheme.equals("light"))throw new JSONException("scheme");
        Palette p=new Palette(scheme.equals("dark"),backdrop(t.getJSONObject("background"),false));
        Form f=new Form();JSONObject keys=t.getJSONObject("keys"),shape=t.getJSONObject("shape");
        f.radius=dim(shape,"radius",28);f.pillRadius=dim(shape,"pillRadius",28);f.gapH=dim(shape,"gapH",4);f.gapV=dim(shape,"gapV",6);
        f.pillInsetH=dim(shape,"pillInsetH",4);f.pillInsetV=dim(shape,"pillInsetV",6);f.borderWidth=dim(shape,"borderWidth",2);f.edgeHeight=dim(shape,"edgeHeight",2);
        String hint=shape.optString("hint","corner");if(!hint.equals("corner")&&!hint.equals("top"))throw new JSONException("hint");f.hintTop=hint.equals("top");
        for(Part part:Part.values()){
            int i=part.ordinal();JSONObject k=keys.getJSONObject(part.name().toLowerCase(Locale.ROOT));
            String form=k.getString("shape");if(!form.equals("key")&&!form.equals("pill"))throw new JSONException("shape");f.pill[i]=form.equals("pill");
            f.fill[i]=p.hasFill[i]=!k.isNull("fill");if(p.hasFill[i])p.fill[i]=color(k.getString("fill"),true);
            p.text[i]=color(k.getString("text"),true);
            f.border[i]=p.hasBorder[i]=k.has("border");if(p.hasBorder[i])p.border[i]=color(k.getString("border"),true);
            f.edge[i]=p.hasEdge[i]=k.has("edge");if(p.hasEdge[i])p.edge[i]=color(k.getString("edge"),true);
            if((f.border[i]&&f.borderWidth<=0)||(f.edge[i]&&f.edgeHeight<=0))throw new JSONException("border or edge without size");
            if(part==Part.LETTER)p.hint=color(k.getString("hint"),false);
            if(part==Part.MODIFIER)p.active=color(k.getString("active"),true);
        }
        JSONObject accent=t.getJSONObject("accent");
        p.accent=new Accent("",color(accent.getString("color"),false),color(accent.getString("on"),false));
        JSONArray options=accent.optJSONArray("options");
        if(options!=null)for(int i=0;i<options.length();i++){JSONObject o=options.getJSONObject(i);p.options.add(new Accent(o.getString("id"),color(o.getString("color"),false),color(o.getString("on"),false)));}
        JSONObject strip=t.getJSONObject("strip"),popup=t.getJSONObject("popup"),panel=t.getJSONObject("panel");
        p.stripFill=color(strip.getString("fill"),false);p.stripText=color(strip.getString("text"),true);p.stripMuted=color(strip.getString("muted"),true);p.stripPrimary=color(strip.getString("primary"),true);
        p.popupFill=color(popup.getString("fill"),false);p.popupText=color(popup.getString("text"),false);
        p.panelKey=color(panel.getString("key"),false);p.panelControl=color(panel.getString("control"),false);p.panelText=color(panel.getString("text"),false);p.panelMuted=color(panel.getString("muted"),false);
        p.pressed=color(t.getString("pressed"),false);
        JSONObject voice=t.optJSONObject("voice");
        if(voice!=null){JSONArray v=voice.getJSONArray("fill");if(v.length()!=3)throw new JSONException("voice");for(int i=0;i<3;i++)p.voiceFill[i]=color(v.getString(i),false);p.voiceEdge=color(voice.getString("edge"),false);p.voiceInk=color(voice.getString("ink"),false);}
        JSONObject font=t.getJSONObject("font");String family=font.getString("family");
        if(!Arrays.asList("system","system-light","system-medium","serif","mono").contains(family))throw new JSONException("font");
        float scale=(float)font.getDouble("scale");if(scale<.9f||scale>1.1f)throw new JSONException("scale");
        String pair=t.optString("pair",null);
        return new Design(id,t.getString("group"),pair,new String[]{name.getString("de"),name.getString("en")},new String[]{description.getString("de"),description.getString("en")},p,f,new Font(family,scale));
    }
    private static float dim(JSONObject shape,String key,float most)throws JSONException{
        float v=(float)shape.getDouble(key);if(v<0||v>most)throw new JSONException(key);return v;
    }
    private static Backdrop backdrop(JSONObject b,boolean inner)throws JSONException{
        String type=b.getString("type");
        switch(type){
        case "solid":return Backdrop.solid(color(b.getString("color"),false));
        case "linear":{int angle=b.getInt("angle");if(angle%45!=0||angle<0||angle>315)throw new JSONException("angle");return new Backdrop(type,0,angle,colors(b.getJSONArray("colors"),2,4),0,0,0,null);}
        case "radial":if(!inner)throw new JSONException("radial");
            return new Backdrop(type,0,0,colors(b.getJSONArray("colors"),2,2),(float)b.getDouble("centerX"),(float)b.getDouble("centerY"),(float)b.getDouble("radius"),null);
        case "layers":{
            if(inner)throw new JSONException("layers");JSONArray a=b.getJSONArray("layers");if(a.length()<2||a.length()>3)throw new JSONException("layers");
            Backdrop[] layers=new Backdrop[a.length()];for(int i=0;i<layers.length;i++)layers[i]=backdrop(a.getJSONObject(i),true);
            if(layers[0].type.equals("radial"))throw new JSONException("layers");
            return new Backdrop(type,0,0,null,0,0,0,layers);
        }
        // Photos ("userImage", "image") are not offered yet: the file's own fallback stands in.
        case "userImage":case "image":if(inner)throw new JSONException(type);return backdrop(b.getJSONObject("fallback"),false);
        default:throw new JSONException("background "+type);
        }
    }
    private static int[] colors(JSONArray a,int least,int most)throws JSONException{
        if(a.length()<least||a.length()>most)throw new JSONException("colors");int[] out=new int[a.length()];for(int i=0;i<out.length;i++)out[i]=color(a.getString(i),false);return out;
    }
    static int color(String s,boolean refs)throws JSONException{
        if(refs&&s.equals("accent"))return REF_ACCENT;if(refs&&s.equals("onAccent"))return REF_ON_ACCENT;
        if(!s.matches("#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})"))throw new JSONException("colour "+s);
        long v=Long.parseLong(s.substring(1),16);return (int)(s.length()==7?v|0xff000000L:v);
    }

    /** The keyboard of 0.8.5 as a design: used when no file can be read. */
    static Design builtIn(){
        Palette p=new Palette(true,Backdrop.solid(Style.BLACK));Form f=new Form();
        f.radius=6;f.pillRadius=28;f.pillInsetH=3;f.pillInsetV=5;
        for(Part part:Part.values()){int i=part.ordinal();p.text[i]=Style.INK;}
        for(Part part:new Part[]{Part.SWITCH,Part.SPACE,Part.ACTION}){int i=part.ordinal();f.pill[i]=f.fill[i]=p.hasFill[i]=true;}
        p.fill[Part.SWITCH.ordinal()]=Style.CTRL;p.fill[Part.SPACE.ordinal()]=0xff454b48;p.fill[Part.ACTION.ordinal()]=REF_ACCENT;p.text[Part.ACTION.ordinal()]=REF_ON_ACCENT;
        p.hint=Style.MUTED;p.active=REF_ACCENT;p.stripFill=Style.STRIP_FILL;p.stripText=Style.INK;p.stripMuted=Style.MUTED;p.stripPrimary=REF_ACCENT;
        p.popupFill=Style.CTRL;p.popupText=Style.INK;p.panelKey=Style.KEY;p.panelControl=Style.CTRL;p.panelText=Style.INK;p.panelMuted=Style.MUTED;p.pressed=0x407ca392;
        p.accent=DEFAULT_OPTIONS.get(0);p.options.addAll(DEFAULT_OPTIONS);
        return new Design(DEFAULT,"schlicht",null,new String[]{"Satz Schwarz","Satz Black"},
            new String[]{"Das Original: Buchstaben direkt auf Schwarz, nur Leertaste und Aktionstaste tragen Fläche.","The original: letters straight on black, only space and action carry a surface."},p,f,new Font("system",1f));
    }

    // ---- contrast (FORMAT.md, "Kontrastregeln"; the same rules as tools/themes.py) -----------------

    static final double TEXT=4.5,SIGN=3.0;
    /** Composites a colour that may be translucent over an opaque one. */
    static int over(int top,int base){
        float a=Color.alpha(top)/255f;
        return Color.rgb(Math.round(a*Color.red(top)+(1-a)*Color.red(base)),Math.round(a*Color.green(top)+(1-a)*Color.green(base)),Math.round(a*Color.blue(top)+(1-a)*Color.blue(base)));
    }
    static double luminance(int c){return .2126*lin(Color.red(c))+.7152*lin(Color.green(c))+.0722*lin(Color.blue(c));}
    private static double lin(int v){double x=v/255d;return x<=.03928?x/12.92:Math.pow((x+.055)/1.055,2.4);}
    /** WCAG contrast of a colour on an opaque one (the colour composited first if it is translucent). */
    static double contrast(int fg,int bg){double a=luminance(over(fg,bg)),b=luminance(bg);return (Math.max(a,b)+.05)/(Math.min(a,b)+.05);}
    private static double worst(int fg,List<Integer> surfaces){double w=Double.MAX_VALUE;for(int s:surfaces)w=Math.min(w,contrast(fg,s));return w;}
    private static List<Integer> on(int fill,boolean has,List<Integer> under){if(!has)return under;List<Integer> out=new ArrayList<>();for(int b:under)out.add(over(fill,b));return out;}
    /** The first rule a design breaks with any of its accents, or null when every text and sign is readable. */
    static String readable(Design d){
        List<Accent> accents=d.palette.options.isEmpty()?Collections.singletonList(d.palette.accent):d.palette.options;
        for(Accent a:accents){String broken=new Look(d,a).broken();if(broken!=null)return broken;}
        return null;
    }

    /** One design with one accent, resolved: what Board, AlternateKeys, the strip previews and the design browser paint with. */
    static final class Look {
        final Design design;final Accent accent;final Palette p;final Form f;final Font font;
        final int hint,active,stripFill,stripText,stripMuted,stripPrimary,popupFill,popupText,panelKey,panelControl,panelText,panelMuted,pressed,onAccent,accentColor;
        /** Colour of a chosen tab in a panel (emoji groups): the accent where it reads on the panel's control, else its text. */
        final int panelChosen;
        /** The chosen sign in the accent picker: the accent where it stands out from the popup (3:1), else the popup's
         * colours swapped, which always read (popup text has 4.5:1 on its fill). */
        final int chosenFill,chosenText;
        Look(Design d,Accent a){
            design=d;accent=a;p=d.palette;f=d.form;font=d.font;accentColor=a.color;onAccent=a.on;
            hint=ref(p.hint);active=ref(p.active);stripFill=p.stripFill;stripText=ref(p.stripText);stripMuted=ref(p.stripMuted);stripPrimary=ref(p.stripPrimary);
            popupFill=p.popupFill;popupText=p.popupText;panelKey=p.panelKey;panelControl=p.panelControl;panelText=p.panelText;panelMuted=p.panelMuted;pressed=p.pressed;
            panelChosen=contrast(accentColor,over(panelControl,p.background.base()))>=TEXT?accentColor:panelText;
            boolean stands=contrast(accentColor,over(popupFill,p.background.base()))>=SIGN;
            chosenFill=stands?accentColor:over(popupText,over(popupFill,p.background.base()));chosenText=stands?onAccent:over(popupFill,p.background.base());
        }
        int ref(int c){return c==REF_ACCENT?accent.color:c==REF_ON_ACCENT?accent.on:c;}
        boolean dark(){return p.dark;}
        int text(Part part){return ref(p.text[part.ordinal()]);}
        boolean paintsFill(Part part){return f.fill[part.ordinal()];}
        /**
         * Fill of a key class. A form may ask for a part its colour world does not give (only once building blocks are
         * mixed): then it is reckoned as FORMAT.md says, 12 % of the label colour over the background.
         */
        int fill(Part part){int i=part.ordinal();return !f.fill[i]?0:p.hasFill[i]?ref(p.fill[i]):over(withAlpha(text(part),.12f),p.background.base());}
        int border(Part part){int i=part.ordinal();return !f.border[i]?0:p.hasBorder[i]?ref(p.border[i]):withAlpha(text(part),.28f);}
        int edge(Part part){int i=part.ordinal();return !f.edge[i]?0:p.hasEdge[i]?ref(p.edge[i]):0x40000000;}
        int[] voiceFill(){return p.voiceFill;}
        int voiceEdge(){return p.voiceEdge;}
        int voiceInk(){return p.voiceInk;}
        Drawable backdrop(){return p.background.drawable();}
        /** Typeface of the key labels, or null for the system font as before. */
        Typeface typeface(Context c){return font.typeface(c);}
        float scale(){return font.scale;}
        /** Insets of a key class's cap inside its cell (dp): gap for keys, pill inset for pills. */
        float insetX(Part part){return f.pill[part.ordinal()]?f.pillInsetH:f.gapH;}
        float insetY(Part part){return f.pill[part.ordinal()]?f.pillInsetV:f.gapV;}
        float radius(Part part){return f.pill[part.ordinal()]?f.pillRadius:f.radius;}

        /** The painted cap of a key class, pressable: the press ripple stays inside the cap. density = px per dp. */
        Drawable cap(Part part,float density){
            Cap face=new Cap(this,part,density,false);
            return new RippleDrawable(ColorStateList.valueOf(pressed),face,new Cap(this,part,density,true));
        }
        /** The dictation key's surface: gradient, edge, corner and inset inside its cell (as Board draws it). */
        Drawable voiceKey(Context c,boolean pressable){
            GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,voiceFill());surface.setCornerRadius(Style.dp(c,Style.R_VOICE));surface.setStroke(Style.dp(c,1),voiceEdge());
            Drawable face=pressable?new RippleDrawable(ColorStateList.valueOf(0x557fd4e0),surface,null):surface;
            return new InsetDrawable(face,Style.dp(c,Style.VOICE_INSET_H),Style.dp(c,Style.VOICE_INSET_V),Style.dp(c,Style.VOICE_INSET_H),Style.dp(c,Style.VOICE_INSET_V));
        }

        /**
         * Whether the strip's text, muted signs and accent read on the keyboard's own background, so the strip can stand on it
         * without its band (StripStyle "black"); light designs mostly cannot, and keep the band.
         */
        boolean stripOnBackground(){
            List<Integer> base=p.background.colours();
            return worst(stripText,base)>=TEXT&&worst(stripMuted,base)>=TEXT&&worst(stripPrimary,base)>=TEXT;
        }
        double worstFill(Part part,List<Integer> base){return worst(fill(part),base);}
        /** The rule one key class breaks on these background colours, or null. */
        String broken(Part part,List<Integer> base){
            List<Integer> surface=on(fill(part),paintsFill(part),base);
            if(worst(text(part),surface)<TEXT)return "keys."+part+".text";
            if(part==Part.LETTER&&worst(hint,surface)<TEXT)return "keys.letter.hint";
            if(part==Part.MODIFIER&&worst(active,surface)<SIGN)return "keys.modifier.active";
            if(part==Part.ACTION&&worst(fill(part),base)<SIGN)return "keys.action.fill";
            return null;
        }
        /** The rule this look breaks, or null (FORMAT.md, "Kontrastregeln"). */
        String broken(){
            List<Integer> base=p.background.colours();
            for(Part part:Part.values()){String broken=broken(part,base);if(broken!=null)return broken;}
            List<Integer> strip=on(stripFill,true,base);
            if(worst(stripText,strip)<TEXT||worst(stripMuted,strip)<TEXT||worst(stripPrimary,strip)<TEXT)return "strip";
            if(contrast(popupText,over(popupFill,0xff000000))<TEXT)return "popup";
            if(worst(panelText,on(panelKey,true,base))<TEXT||worst(panelText,on(panelControl,true,base))<TEXT)return "panel.text";
            List<Integer> muted=new ArrayList<>(base);muted.addAll(on(panelKey,true,base));if(worst(panelMuted,muted)<TEXT)return "panel.muted";
            List<Integer> voice=new ArrayList<>();for(int c:voiceFill())voice.addAll(on(c,true,strip));if(worst(voiceInk(),voice)<SIGN)return "voice.ink";
            if(contrast(onAccent,over(accentColor,0xff000000))<TEXT)return "accent.on";
            return null;
        }
    }
    static int withAlpha(int color,float alpha){return (Math.round(alpha*255)<<24)|(color&0xffffff);}
    /** Device pixels for a size in dp: whole sizes round as Style.dp does (so satz-schwarz stays pixel for pixel as before), parts stay exact. */
    static float px(float density,float dp){return dp==Math.rint(dp)?Math.round(density*dp):density*dp;}

    /**
     * A key's cap inside its cell: fill, border (inside the cap) and the edge under it, with the rounding of its class.
     * As a mask it is the plain cap shape, so the press ripple never spills into the gaps.
     */
    static final class Cap extends Drawable {
        private final float insetX,insetY,radius,border,edge;private final int fill,stroke,edgeColor;private final boolean mask;
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);private final RectF r=new RectF();
        Cap(Look look,Part part,float density,boolean mask){
            this.mask=mask;insetX=px(density,look.insetX(part));insetY=px(density,look.insetY(part));radius=px(density,look.radius(part));
            fill=look.paintsFill(part)?look.fill(part):0;stroke=look.border(part);border=stroke==0?0:px(density,look.f.borderWidth);
            edgeColor=look.edge(part);edge=edgeColor==0?0:px(density,look.f.edgeHeight);
        }
        /** Where the cap stands inside a cell of this size (for labels placed on the cap, such as the second sign). */
        void cap(Rect bounds,RectF out){out.set(bounds.left+insetX,bounds.top+insetY,bounds.right-insetX,bounds.bottom-insetY);}
        float corner(RectF cap){return Math.min(radius,Math.min(cap.width(),cap.height())/2);}
        @Override public void draw(Canvas c){
            cap(getBounds(),r);if(r.width()<=0||r.height()<=0)return;float rr=corner(r);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            if(mask){paint.setColor(0xffffffff);c.drawRoundRect(r,rr,rr,paint);return;}
            if(edge>0){paint.setColor(edgeColor);r.offset(0,edge);c.drawRoundRect(r,rr,rr,paint);r.offset(0,-edge);}
            if(fill!=0){paint.setColor(fill);c.drawRoundRect(r,rr,rr,paint);}
            if(border>0){
                paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(border);paint.setColor(stroke);
                r.inset(border/2,border/2);float br=Math.max(0,rr-border/2);c.drawRoundRect(r,br,br,paint);
            }
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
