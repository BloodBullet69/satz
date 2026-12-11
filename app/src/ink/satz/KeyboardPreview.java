package ink.satz;

import android.content.Context;
import android.graphics.Outline;
import android.view.*;
import android.widget.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * A keyboard in one design, at any width: the design browser's large picture and its tiles. It is built from the
 * keyboard's own pieces (the caps of KeyboardTheme, AlternateKeys.KeyFace, Style.Icon, the dictation key) laid out at
 * the keyboard's size (Board: 46 dp rows, 35 dp number row, the weights of LetterGeometry) and then drawn smaller, so a
 * tile always looks like the keyboard it chooses. The suggestions are fixed sample words, never anything typed.
 * Not touchable and silent for screen readers; the tile around it carries the name.
 */
final class KeyboardPreview extends ViewGroup {
    /** Width the keyboard is laid out at before it is scaled to the view (dp), as in the design previews. */
    static final int LAYOUT_W=400;
    private final Stage board;
    /**
     * The drawn keyboard, which can carry an effect layer (EffectLayer) for the page "Design" to show what a Charakter
     * level does. Without one it draws exactly as before.
     */
    static final class Stage extends LinearLayout {
        EffectLayer fx;
        Stage(Context c){super(c);setOrientation(VERTICAL);}
        @Override protected void dispatchDraw(android.graphics.Canvas canvas){super.dispatchDraw(canvas);if(fx!=null)fx.draw(canvas);}
    }
    /** The drawn keyboard, for an effect layer; its first child is the strip, then the rows of keys. */
    Stage stage(){return board;}
    KeyboardPreview(Context c,KeyboardTheme.Look look){this(c,look,StripStyle.of(c.getSharedPreferences("preferences",Context.MODE_PRIVATE)),false,false);}
    /**
     * The keyboard with a given strip design (page "Strip design"): with words in the strip, or with the tools (tools), and
     * the whole keyboard or the strip alone (stripOnly).
     */
    KeyboardPreview(Context c,KeyboardTheme.Look look,StripStyle style,boolean tools,boolean stripOnly){
        super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        board=build(c,look,style,tools,stripOnly);addView(board);
    }
    /** Where the strip sits in this picture (px of the picture), for the Design page's gestures and guide. */
    android.graphics.RectF stripArea(){View st=board.getChildAt(0);float k=board.getScaleX();return new android.graphics.RectF(st.getLeft()*k,st.getTop()*k,st.getRight()*k,st.getBottom()*k);}
    /** Where the dictation key sits in this picture, or null without one. */
    android.graphics.RectF micArea(){
        ViewGroup st=(ViewGroup)board.getChildAt(0);float k=board.getScaleX();
        for(int i=0;i<st.getChildCount();i++){View v=st.getChildAt(i);if("Microphone".equals(KeyNames.id(v)))return new android.graphics.RectF((st.getLeft()+v.getLeft())*k,(st.getTop()+v.getTop())*k,(st.getLeft()+v.getRight())*k,(st.getTop()+v.getBottom())*k);}
        return null;
    }
    /** Rounds the picture's corners (dp). */
    void corners(int radiusDp){
        int r=dp(getContext(),radiusDp);
        setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),r);}});setClipToOutline(true);
    }
    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w),layout=dp(getContext(),LAYOUT_W);
        board.measure(MeasureSpec.makeMeasureSpec(layout,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
        float scale=width/(float)layout;board.setPivotX(0);board.setPivotY(0);board.setScaleX(scale);board.setScaleY(scale);
        setMeasuredDimension(width,Math.round(board.getMeasuredHeight()*scale));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){board.layout(0,0,board.getMeasuredWidth(),board.getMeasuredHeight());}
    @Override public boolean onInterceptTouchEvent(MotionEvent e){return true;}
    @Override public boolean onTouchEvent(MotionEvent e){return false;}

    private static Stage build(Context c,KeyboardTheme.Look look,StripStyle style,boolean tools,boolean stripOnly){
        float density=c.getResources().getDisplayMetrics().density;
        Stage root=new Stage(c);root.setBackground(look.backdrop());root.setPadding(dp(c,2),0,dp(c,2),dp(c,3));root.setClipToPadding(false);
        // Strip: tools sign, three sample words, dictation key, as Board lays out an ordinary text field.
        LinearLayout strip=row(c);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(c,STRIP_H));sp.leftMargin=sp.rightMargin=-dp(c,2);
        // The strip design (StripStyle) as Board draws it; without one, the band as always.
        String back=style.back(!tools,look);
        strip.setPadding(dp(c,2+StripStyle.capsulePad(back)),0,dp(c,2),0);strip.setBackgroundColor(look.stripFill);root.addView(strip,sp);
        cell(c,strip,new Icon(c,"Tools",StripStyle.knobTint(back,look)),.68f);
        android.content.SharedPreferences chosen=c.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        if(tools){
            for(String name:chosen.getString("tools",Board.TOOLS).split(","))if(!name.isEmpty()&&!(name.equals("Layout")&&Lang.englishOnly(chosen)))cell(c,strip,new Icon(c,name,look.stripMuted),1);
            cell(c,strip,new Icon(c,"Settings",look.stripMuted),1);
        }else{
            String[] words=c.getResources().getStringArray(R.array.design_sample_words);
            for(int i=0;i<3&&i<words.length;i++){
                TextView w=label(c,words[i],16,style.word(i==0,look));w.setSingleLine(true);
                if(i==0&&style.bright)w.setTypeface(android.graphics.Typeface.create(w.getTypeface(),600,false));cell(c,strip,w,2);
                if(back.equals(StripStyle.CAPSULE))Board.fitText(w,16,4); // the capsule leaves less room; at large type a word shrinks rather than losing its end
            }
        }
        // The dictation key only where the keyboard shows one too, that is once the speech model is there.
        if(VoiceModel.available(c)||VoiceDraft.file(c).exists())cell(c,strip,StripStyle.voicePreview(c,style.voice,look),.95f);
        if(!back.equals(StripStyle.BAND))strip.setBackground(style.surface(c,back,look,strip));
        if(stripOnly){root.setPadding(dp(c,2),0,dp(c,2),0);return root;}
        // Number row and letters in the layout and typing language the keyboard has (as Board and SatzIME.de()), then the bottom row.
        android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        boolean english=Lang.englishOnly(prefs),german=!english&&prefs.getString("layout","QWERTZ").equals("QWERTZ");
        LinearLayout r=keys(c,root,35);for(char ch:"1234567890".toCharArray())letter(c,look,r,String.valueOf(ch),"",17);
        LetterGeometry g=LetterGeometry.of(german,false);
        r=keys(c,root,46);for(char ch:g.top.letters.toCharArray())letter(c,look,r,ch,german,english);
        r=keys(c,root,46);spacer(c,r,g.middle.sideWeight);for(char ch:g.middle.letters.toCharArray())letter(c,look,r,ch,german,english);spacer(c,r,g.middle.sideWeight);
        r=keys(c,root,46);sign(c,look,r,"Shift",KeyboardTheme.Part.MODIFIER,g.bottom.sideWeight,look.text(KeyboardTheme.Part.MODIFIER));
        for(char ch:g.bottom.letters.toCharArray())letter(c,look,r,ch,german,english);
        sign(c,look,r,"Delete",KeyboardTheme.Part.MODIFIER,LetterGeometry.CONTROL_WEIGHT,look.text(KeyboardTheme.Part.MODIFIER));
        r=keys(c,root,46);
        text(c,look,r,"?123",KeyboardTheme.Part.SWITCH,1.4f,14);text(c,look,r,",",KeyboardTheme.Part.PUNCT,.8f,22);
        sign(c,look,r,"Emoji",KeyboardTheme.Part.PUNCT,.9f,look.text(KeyboardTheme.Part.PUNCT));text(c,look,r,english?"EN":german?"DE · EN":"EN · DE",KeyboardTheme.Part.SPACE,4.2f,12);
        text(c,look,r,".",KeyboardTheme.Part.PUNCT,.8f,22);sign(c,look,r,"Enter",KeyboardTheme.Part.ACTION,1.4f,look.text(KeyboardTheme.Part.ACTION));
        return root;
    }
    private static void cell(Context c,LinearLayout strip,View v,float w){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,w);lp.setMargins(dp(c,2),dp(c,2),dp(c,2),dp(c,2));strip.addView(v,lp);
    }
    private static LinearLayout keys(Context c,LinearLayout root,int h){LinearLayout r=row(c);root.addView(r,-1,dp(c,h));return r;}
    private static void spacer(Context c,LinearLayout r,float w){if(w>0)r.addView(new View(c),new LinearLayout.LayoutParams(0,1,w));}
    private static void key(Context c,KeyboardTheme.Look look,LinearLayout r,View v,KeyboardTheme.Part part,float w){
        v.setBackground(look.cap(part,c.getResources().getDisplayMetrics().density));r.addView(v,new LinearLayout.LayoutParams(0,-1,w));
    }
    private static void letter(Context c,KeyboardTheme.Look look,LinearLayout r,char ch,boolean german,boolean english){
        String s=String.valueOf(ch),hint=AlternateKeys.symbol(s,german),options=AlternateKeys.options(s,hint,false,false);
        if(english)options=AlternateKeys.withoutUmlauts(options);
        letter(c,look,r,s,options.isEmpty()?"":options.substring(0,1),22);
    }
    private static void letter(Context c,KeyboardTheme.Look look,LinearLayout r,String s,String hint,int size){
        key(c,look,r,new AlternateKeys.KeyFace(c,look,s,hint,size),KeyboardTheme.Part.LETTER,LetterGeometry.LETTER_WEIGHT);
    }
    private static void text(Context c,KeyboardTheme.Look look,LinearLayout r,String s,KeyboardTheme.Part part,float w,int size){
        TextView v=label(c,s,size*look.scale(),look.text(part));v.setSingleLine(true);
        android.graphics.Typeface face=look.typeface(c);if(face!=null)v.setTypeface(face);key(c,look,r,v,part,w);
    }
    private static void sign(Context c,KeyboardTheme.Look look,LinearLayout r,String name,KeyboardTheme.Part part,float w,int tint){
        key(c,look,r,new Icon(c,name,tint),part,w);
    }
}
