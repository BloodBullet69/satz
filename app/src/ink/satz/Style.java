package ink.satz;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;

final class Style {
    // Keyboard palette of 0.8.5: the built-in design "satz-schwarz" (KeyboardTheme.builtIn) and the dictation strip.
    // The keyboard paints with its chosen design (KeyboardTheme); new app UI uses the token roles below via Theme / Kit.
    static final int BLACK=0xff000000, KEY=0xff232627, CTRL=0xff333837, INK=0xfff0f3f1, MUTED=0xffb3bdb8, ACCENT=0xffb0dfca,DARK=0xff12281f;
    /** The small yellow dot on the strip's Settings sign while "Neu in Satz" is unread (maintainer's choice of 2026-12-08: 5 dp,
     *  ringed in the strip's fill). Same in every design: it says "something new", not part of the design's palette. */
    /** The lock of private input and of the learning pause (maintainer's choice of 2026-12-11): gold, a darker gold on light designs. */
    static final int PRIVATE_GOLD=0xffffc83d,PRIVATE_GOLD_ON_LIGHT=0xffa07400;
    static final int NEWS_DOT=0xffffc83d;static final float NEWS_DOT_DP=5,NEWS_RING_DP=1.5f,NEWS_OFFSET_DP=8;

    // ---------------------------------------------------------------------------------------------
    // Satz Design System 1.0 tokens (source of truth: DESIGN_TOKENS.json in the Satz design package; see docs/design/DESIGN_HANDOFF.md).
    // UI code uses roles (theme(c).textSecondary, Type.ROW_TITLE, CARD_PAD …), never raw hex or dp values.
    // ---------------------------------------------------------------------------------------------

    /** Color roles for one theme. "satz" is the default; "matrix" swaps text colors, hairlines and fonts. */
    static final class Theme {
        final String name;final boolean monoText;
        final int background,surface,surfacePressed,surfaceRaised,surfaceHigh,surfaceAccent;
        final int outline,outlineStrong,outlineAccent,outlineEmphasis;
        final int textPrimary,textSecondary,textTertiary,textOnAccent;
        final int accent,accentStrong,accentHighlight,accentMuted,accentDim,accentContainer;
        final int positive,positiveText,info,warning,negative;
        final int track,chartGrid,chipBackground,heatGlow,sampleDot,keyCenter;
        Theme(boolean matrix){
            name=matrix?"matrix":"satz";monoText=matrix;
            background=0xff000000;surface=0xff151515;surfacePressed=0xff1e1e1e;surfaceRaised=0xff222222;surfaceHigh=0xff292929;surfaceAccent=0xff1b1723;
            outline=matrix?0xff1c2620:0xff292929;outlineStrong=0xff333333;outlineAccent=0xff3a3049;outlineEmphasis=0xff444444;
            textPrimary=matrix?0xffb8ffca:0xffeeeeee;textSecondary=matrix?0xff7fad8a:0xffaaaaaa;textTertiary=matrix?0xff5e8569:0xff858585;textOnAccent=0xff000000;
            accent=0xffbca9ef;accentStrong=0xffb4a1e4;accentHighlight=0xffc5b0f4;accentMuted=0xff65577f;accentDim=0xff3f3a4c;accentContainer=0xff2b2438;
            positive=0xff8ed0ac;positiveText=0xffa2d8b6;info=0xff93b9e7;warning=0xffe0bb88;negative=0xffec9d96;
            track=0xff292929;chartGrid=0xff292929;chipBackground=matrix?0xff121a14:0xff292929;heatGlow=0xff9b83c9;sampleDot=0xffe4d5fa;keyCenter=0xffeeeeee;
        }
        /** Feature hues for data contexts (DESIGN_SYSTEM 2): engine/touch, correction, prediction, dictation/keyboard. */
        int engine(){return accent;} int correction(){return positive;} int prediction(){return info;} int dictation(){return warning;}
    }
    static final Theme SATZ=new Theme(false),MATRIX=new Theme(true);
    /** Active app theme. Internal preference "uiTheme" ("satz" | "matrix"); there is no user-facing switch yet. */
    static Theme theme(Context c){
        return "matrix".equals(c.getSharedPreferences("preferences",Context.MODE_PRIVATE).getString("uiTheme","satz"))?MATRIX:SATZ;
    }

    // Spacing (dp, 4dp grid; GRID_GAP 10 is the measured exception)
    static final int SCREEN_H=16,SCREEN_TOP=24,TITLE_TO_CONTENT=16,GRID_GAP=10,SECTION_GAP=24,OVERLINE_TO_CARD=10,
        CARD_PAD=20,TILE_PAD=16,ROW_PAD_V=16,ROW_PAD_H=16,ICON_TO_TEXT=16,INLINE_GAP=8,STACK_TIGHT=4,FOOTER_TOP=16;
    // Radii (dp)
    static final int R_CARD=24,R_INNER=14,R_TILE=12,R_SMALL=8,R_FULL=999;
    // Sizes (dp)
    static final int ICON_INLINE=20,ICON_SMALL=16,ICON_TILE_GLYPH=22,ICON_ACTION=24,CHEVRON=18,ICON_TILE=40,ICON_TILE_HERO=48,
        ICON_TILE_HERO_GLYPH=26,ROUND_BUTTON=56,STATUS_DOT=6,PILL_H=28,BUTTON_H=48,BUTTON_PAD_H=20,BUTTON_PAD_V=8,ROW_MIN=72,TOUCH_MIN=48;
    // Filter chips (design browser, layers of "Advanced keys") and the keyboard picture on "Advanced keys" (dp): a row of
    // keys, the board's inner margin, the changed-key dot's distance from the bottom, the picked key's ring, a sign button.
    static final int CHIP_H=36,CHIP_PAD_H=12,PICTURE_KEY_ROW=44,PICTURE_PAD_H=2,PICTURE_PAD_V=4,PICTURE_DOT_INSET=5,
        PICTURE_RING=2,PICTURE_RING_R=6,SIGN_BUTTON=44,
        // Label sizes on the picture (sp, as Board draws letters, signs and control keys).
        PICTURE_LETTER=22,PICTURE_SIGN=18,PICTURE_CONTROL=14;
    // Data visualisation
    static final float LINE_STROKE=2.5f,SPARK_STROKE=2f,AREA_ALPHA=.09f,GRID_STROKE=1f,BAR_H=6f,WAVE_BAR=4f,WAVE_GAP=4f,
        SAMPLE_DOT=2f,SAMPLE_ALPHA=.75f,KEY_CORNER=.22f,
        KEY_GAP=4f,SELECT_STROKE=1.5f;   // chart key gap (also the tap slack around a key) and selected-key outline, dp
    static final float[] GRID_DASH={4,6};
    static final int MIN_SAMPLES_PER_KEY=30;
    /** Typing portrait: how far a key cap has gone towards accentMuted when it reaches MIN_SAMPLES_PER_KEY and lights up. */
    static final float PORTRAIT_WARM=.4f;
    // Motion (ms)
    static final int MS_INSTANT=90,MS_SHORT=180,MS_MEDIUM=300,MS_LONG=600,MS_AMBIENT=2000,MS_STAGGER=40,STAGGER_MAX=6;
    static final float PRESS_SCALE=.98f,ENTER_OFFSET=8f,BACK_OFFSET=12f;
    /** Opacity of the lead icon and the trailing control of a row that cannot be used right now (Kit.disable). */
    static final float DISABLED_ALPHA=.38f;
    /** Compact top bar that takes over once the large screen title has scrolled away (dp). */
    static final int TOP_BAR=56,BAR_FADE=20;
    /** Widest a screen's content grows (dp, plus SCREEN_H on each side): on a tablet or a fold screen the column stands in the
     *  middle, so a row's title and its switch stay together. Phones are narrower and keep the full width. */
    static final int CONTENT_MAX=640;
    /** Tint of the keyboard's dictation glyph, as Board draws it on CTRL; the dictation page shows the key with it. */
    static final int VOICE_INK=0xffe6e3ff;
    /** Height of the keyboard's strip above the keys, as Board draws it; the toolbar page mirrors it in its preview. */
    static final int STRIP_H=42;
    /** Fill of the keyboard's strip and margin of a cell on it (dp), as Board draws them, for the same preview. */
    static final int STRIP_FILL=0xff252827,STRIP_CELL=2;
    /** Surface of the keyboard's dictation key in designs without a voice of their own: gradient, edge, corner and inset inside its cell (dp). */
    static final int[] VOICE_FILL={0xff625d90,0xff363956,0xff29494d};
    static final int VOICE_EDGE=0xff747192,R_VOICE=22,VOICE_INSET_H=2,VOICE_INSET_V=3;
    /** Strip designs (StripStyle, the maintainer's choice of 2026-12-11): the light voice key and "Done" (fixed, as the dictation bar's stop key),
     *  the capsule's inset and the hairline's inset under a black strip (dp). */
    static final int VOICE_LIGHT=0xffe6e6ea,VOICE_LIGHT_INK=0xff101213,VOICE_LIGHT_INSET_H=4,VOICE_LIGHT_INSET_V=6,VOICE_LIGHT_SIGN=20,VOICE_QUIET_SIGN=22;
    static final int STRIP_CAPSULE_INSET=6,STRIP_CAPSULE_PAD=12,STRIP_CAPSULE_GAP=4,STRIP_LINE_INSET=14,STRIP_EDIT_DOT=4,STRIP_EDIT_DOT_BOTTOM=5,DONE_INSET_V=7,DONE_PAD=8;
    /** Label of a sign under a hovering stylus (Board.hover): delay (ms), text (sp), padding, corner, lift and gap above the sign (dp). */
    // Design page: position dots under the big picture and the one-time guide over it (dp, sp).
    static final int DESIGN_DOT=6,DESIGN_DOT_GAP=6,COACH_STROKE=2,COACH_TEXT_SP=12,COACH_PAD_H=10,COACH_PAD_V=5,COACH_GAP=6,COACH_ARROW=14,COACH_DIM=0xa6000000;
    static final int HOVER_TIP_MS=500,HOVER_TIP_SP=13,HOVER_TIP_PAD_H=10,HOVER_TIP_PAD_V=6,HOVER_TIP_RADIUS=8,HOVER_TIP_ELEVATION=4,HOVER_TIP_GAP=6;
    static final float STRIP_EDIT_OFF_ALPHA=.42f,STRIP_LINE_ALPHA=.14f,STRIP_CAPSULE_EDGE_ALPHA=.2f;
    /**
     * Charakter effects on the keyboard's paint layer (EffectLayer, DECISIONS 2026-12-04): square pixels with a soft edge,
     * as in the dictation strip. Pixel and halo (dp), the grid rings snap to (dp), the halo's share of the pixel's opacity,
     * the longest a large moment lasts (ms), and gold for an unlocked strand (the warning hue of the app).
     */
    static final float FX_PIXEL=3f,FX_HALO=2f,FX_GRID=4f,FX_HALO_ALPHA=.3f;
    static final int FX_MOMENT_MAX=700,FX_GOLD=0xffe0bb88;
    /** Stepper (Kit.stepper): height of the rail's touch band, rail pixel, its grid, a stop and the thumb (dp). */
    static final int MILESTONE_UNIT_DROP=3,MILESTONE_LADDER_GAP=16,MILESTONE_EDGE=2,MILESTONE_STATUS_GAP=12;
    static final int STEPPER_GAP=12,STEPPER_H=40,STEPPER_PIXEL=3,STEPPER_GRID=7,STEPPER_STOP=7,STEPPER_THUMB=14;
    /** Gap between a row's bare lead icon, or a lead view of its own (Kit.lead), and its title (dp). */
    static final int LEAD_GAP=14;
    /** Dialog card (6.26): widest it gets on a tablet or in landscape, and the height of one of its rows. */
    static final int DIALOG_W=480,DIALOG_ROW=56;
    /** Opacity from which the compact bar takes touches and is read by screen readers; below it the page under it does. */
    static final float BAR_ACTIVE=.5f;
    /** Status strip height, step marker, sparkline of a trend row (width, height) and the column of a percentage (dp). */
    static final int STATUS_STRIP=52,STEP_MARK=28,TREND_W=120,TREND_H=44,SHARE_W=44;
    /** Screen title sizes (sp): the largest that fits on one line is used. */
    static final int[] TITLE_STEPS={30,26,24};
    /** Words a period needs before the engine's effect is shown as a percentage (display threshold, not a tuned value). */
    static final int MIN_EFFECT_WORDS=100;
    /** Decelerating curve for everything that enters (cards, pages, chart marks); DESIGN_TOKENS motion.easing.decelerate. */
    static android.view.animation.Interpolator enter(){return new android.view.animation.PathInterpolator(0f,0f,0f,1f);}
    /** Standard curve for values that move between two states; DESIGN_TOKENS motion.easing.standard. */
    static android.view.animation.Interpolator move(){return new android.view.animation.PathInterpolator(.2f,0f,0f,1f);}
    /** True when the system "Remove animations" setting is on: show end states immediately. */
    static boolean reducedMotion(Context c){
        return android.provider.Settings.Global.getFloat(c.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)==0f;
    }

    /** Typography roles (size/lineHeight sp, weight, display = technical voice in JetBrains Mono). */
    enum Type {
        SCREEN_TITLE(30,36,700,true,-.01f),BAR_TITLE(16,20,700,true,0),HERO_TITLE(24,30,700,true,-.01f),METRIC_HERO(44,48,700,true,-.02f),METRIC_LARGE(32,36,700,true,-.01f),
        METRIC_MEDIUM(24,28,700,true,0),WORD_LARGE(26,32,700,true,0),SENTENCE(20,28,500,true,0),WORD(15,20,500,true,0),SECTION_TITLE(15,20,700,false,0),ROW_TITLE(15,20,600,false,0),
        BODY(14,20,400,false,0),BODY_SMALL(13,18,400,false,0),LABEL(13,16,500,false,0),DATA_SMALL(13,16,500,true,0),
        AXIS(12,16,400,true,0),OVERLINE(12,16,500,true,.06f);
        final int size,lineHeight,weight;final boolean display;final float tracking;
        Type(int size,int lineHeight,int weight,boolean display,float tracking){this.size=size;this.lineHeight=lineHeight;this.weight=weight;this.display=display;this.tracking=tracking;}
    }
    private static final Typeface[] MONO=new Typeface[3];
    /** JetBrains Mono (OFL 1.1) from assets/fonts; falls back to the system monospace if an asset is missing. */
    static Typeface mono(Context c,int weight){
        int i=weight>=700?2:weight>=500?1:0;
        if(MONO[i]==null){
            String file=new String[]{"regular","medium","bold"}[i];
            try{MONO[i]=Typeface.createFromAsset(c.getAssets(),"fonts/jetbrains_mono_"+file+".ttf");}
            catch(RuntimeException missing){MONO[i]=Typeface.create(Typeface.MONOSPACE,weight,false);}
        }
        return MONO[i];
    }
    private static final Typeface[] SANS=new Typeface[4];
    /** Inter 4.1 (OFL 1.1) from assets/fonts, so every device draws the same sans instead of the OEM system font.
     *  Static Regular/Medium/SemiBold/Bold cuts, loaded lazily like mono(); falls back to the system sans if an asset is missing. */
    static Typeface sans(Context c,int weight){
        int i=weight>=700?3:weight>=600?2:weight>=500?1:0;
        if(SANS[i]==null){
            String file=new String[]{"regular","medium","semibold","bold"}[i];
            try{SANS[i]=Typeface.createFromAsset(c.getAssets(),"fonts/inter_"+file+".ttf");}
            catch(RuntimeException missing){SANS[i]=Typeface.create(Typeface.DEFAULT,new int[]{400,500,600,700}[i],false);}
        }
        return SANS[i];
    }
    static Typeface typeface(Context c,Type t){
        return t.display||theme(c).monoText?mono(c,t.weight):sans(c,t.weight);
    }
    /** Applies a typography role. Large metrics fall back to METRIC_MEDIUM above 130 % font scale. */
    static void type(TextView v,Type t){
        Context c=v.getContext();
        float scale=c.getResources().getConfiguration().fontScale;
        if(t==Type.METRIC_HERO&&scale>1.3f)t=Type.METRIC_LARGE;else if(t==Type.METRIC_LARGE&&scale>1.3f)t=Type.METRIC_MEDIUM;
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,t.size);v.setTypeface(typeface(c,t));v.setLetterSpacing(t.tracking);
        v.setLineHeight(Math.round(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,t.lineHeight,c.getResources().getDisplayMetrics())));
        v.setIncludeFontPadding(false);v.setAllCaps(t==Type.OVERLINE);if(!t.display)v.setFontFeatureSettings("tnum");
        // Large font (e.g. 200 %): a long German word ("Spracherkennung") can be wider than its line. Break it at a
        // syllable with a hyphen instead of between two arbitrary letters. Words, numbers and data are never split.
        // Before Android 13 TextView hyphenates by default, so the technical voice opts out explicitly.
        if(!HYPHENATE.contains(t))v.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        else if(scale>1.3f)v.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
    }
    /** Interface voices that may hyphenate at large font sizes (not the technical voice of words, numbers and data). */
    private static final java.util.EnumSet<Type> HYPHENATE=java.util.EnumSet.of(Type.SCREEN_TITLE,Type.BAR_TITLE,Type.HERO_TITLE,Type.SECTION_TITLE,
        Type.ROW_TITLE,Type.BODY,Type.BODY_SMALL,Type.LABEL);
    static TextView text(Context c,CharSequence s,Type t,int color){
        TextView v=new TextView(c);v.setText(s);v.setTextColor(color);type(v,t);v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);return v;
    }
    /** Ripple background with the 6 % white pressed overlay used on cards and rows. */
    static Drawable pressable(Context c,int color,int radiusDp){
        GradientDrawable shape=bg(color,radiusDp,c);
        return new RippleDrawable(ColorStateList.valueOf(0x10ffffff),shape,radiusDp>0?bg(0xffffffff,radiusDp,c):new ColorDrawable(0xffffffff));
    }
    /** Press feedback scale (0.98, 90 ms) for standalone cards and tiles; skipped with reduced motion. */
    static void pressScale(View v){
        if(reducedMotion(v.getContext()))return;
        android.animation.StateListAnimator s=new android.animation.StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed},scale(v,PRESS_SCALE));
        s.addState(new int[0],scale(v,1f));
        v.setStateListAnimator(s);
    }
    /** Light tick for a deliberate change of state (switch, selection); follows the system's touch feedback setting. */
    static void tick(View v){v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
    private static android.animation.Animator scale(View v,float to){
        android.animation.AnimatorSet set=new android.animation.AnimatorSet();
        set.playTogether(android.animation.ObjectAnimator.ofFloat(v,"scaleX",to),android.animation.ObjectAnimator.ofFloat(v,"scaleY",to));
        set.setDuration(MS_INSTANT);return set;
    }
    static int dp(Context c,float d){return Math.round(c.getResources().getDisplayMetrics().density*d);}
    static GradientDrawable bg(int color,float radius,Context c){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(c,radius));return b;}
    static void button(View v,int color,int radius){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x407ca392),bg(color,radius,v.getContext()),null));v.setClickable(true);v.setFocusable(true);
    }
    static TextView label(Context c,String text,float size,int color){
        TextView v=new TextView(c);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);v.setIncludeFontPadding(false);return v;
    }
    static LinearLayout col(Context c){LinearLayout r=new LinearLayout(c);r.setOrientation(1);return r;}
    static LinearLayout row(Context c){LinearLayout r=new LinearLayout(c);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    static class Icon extends View {
        private static final Path VOICE_MARK=new Path();
        private static final Path VOICE_ECHO=new Path();
        static {
            VOICE_MARK.moveTo(1,13);VOICE_MARK.cubicTo(4,13,4,8,6,8);
            VOICE_MARK.cubicTo(8,8,8,19,10,19);VOICE_MARK.cubicTo(12,19,11,4,14,4);
            VOICE_MARK.cubicTo(16,4,16,15,18,15);VOICE_MARK.cubicTo(20,15,20,10,23,10);
            VOICE_ECHO.moveTo(1,15);VOICE_ECHO.cubicTo(6,15,6,21,10,21);
            VOICE_ECHO.cubicTo(14,21,16,7,19,7);VOICE_ECHO.cubicTo(21,7,22,9,23,9);
        }
        final String type;int tint;final Paint p=new Paint(1);
        /** Size of the sign (dp); 22 as always, the light voice key draws its microphone at 20. */
        float size=22;
        /** A dot at the sign's upper right (NEWS_DOT), ringed in ring; 0 for none. */
        int badge,badgeRing;
        /** How full the Private lock is drawn, 0 to 1; null for an empty lock. */
        java.util.function.DoubleSupplier fill;
        Icon(Context c,String type,int tint){super(c);this.type=type;this.tint=tint;setContentDescription(type);}
        void line(Canvas c,float...xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
        @Override public void onDraw(Canvas c){
            super.onDraw(c);float size=dp(getContext(),this.size);c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);
            p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
            switch(type){
            case "Microphone":{
                p.setAlpha(126);p.setStrokeWidth(1.25f);c.drawPath(VOICE_ECHO,p);
                p.setAlpha(255);p.setStrokeWidth(1.85f);c.drawPath(VOICE_MARK,p);break;
            }
            case "Tools":for(int x:new int[]{4,14})for(int y:new int[]{4,14})c.drawRoundRect(x,y,x+6,y+6,1.5f,1.5f,p);break;
            case "Clipboard":c.drawRoundRect(5,5,19,21,2,2,p);c.drawRoundRect(9,3,15,7,1,1,p);line(c,9,12,15,12);line(c,9,16,13,16);break;
            case "Emoji":c.drawCircle(12,12,8.5f,p);c.drawPoint(9,10,p);c.drawPoint(15,10,p);c.drawArc(7.5f,9,16.5f,17,20,140,false,p);break;
            case "Snippets":line(c,13,3,5,14,11,14,10,21,19,10,13,10,14,3);break;
            case "Layout":c.drawRoundRect(2,5,22,19,2,2,p);for(int x=6;x<21;x+=4)c.drawPoint(x,9,p);line(c,7,14,17,14);break;
            case "Settings":for(int y:new int[]{6,12,18}){int x=y==12?15:9;line(c,3,y,x-3,y);line(c,x+3,y,21,y);c.drawCircle(x,y,2.4f,p);}break;
            case "Shift":line(c,3,12,12,3,21,12,16,12,16,19,8,19,8,12,3,12);if(isSelected())line(c,8,23,16,23);break;
            case "Delete":line(c,2,12,8,5,22,5,22,19,8,19,2,12);line(c,11,9,17,15);line(c,17,9,11,15);break;
            case "Enter":line(c,21,5,21,14,4,14,9,9);line(c,4,14,9,19);break;
            case "Dismiss":line(c,8,8,16,16);line(c,16,8,8,16);break;
            case "Back":line(c,15,4,7,12,15,20);break;
            case "Undo":{Path a=new Path();a.arcTo(3,3,21,21,180,-270,true);a.arcTo(2.29f,3,21.79f,22.5f,269.8f,-43.9f,false);a.lineTo(3,8);c.drawPath(a,p);line(c,3,3,3,8,8,8);break;} // Lucide rotate-ccw, for text actions (#320)
            case "Cursor":line(c,2,12,22,12);line(c,6,8,2,12,6,16);line(c,18,8,22,12,18,16);break;
            case "Redo":{Path a=new Path();a.arcTo(3,3,21,21,0,270,true);a.arcTo(2.21f,3,21.71f,22.5f,-89.8f,43.9f,false);a.lineTo(21,8);c.drawPath(a,p);line(c,21,3,21,8,16,8);break;} // Lucide rotate-cw, Undo mirrored
            case "Private":{
                // Private input fills the lock's body; a learning pause fills it by the part of its hour still to run, emptying
                // as the pause runs out (maintainer's choice of 2026-12-11). Redrawn every half minute while it sinks.
                double part=fill==null?0:Math.max(0,Math.min(1,fill.getAsDouble()));
                if(part>0){p.setStyle(Paint.Style.FILL);c.save();c.clipRect(0,21-11*(float)part,24,24);c.drawRoundRect(5,10,19,21,2,2,p);c.restore();p.setStyle(Paint.Style.STROKE);}
                if(part>0&&part<1)postInvalidateDelayed(30_000);
                c.drawRoundRect(5,10,19,21,2,2,p);c.drawArc(8,3,16,15,180,180,false,p);break;
            }
            case "Search":c.drawCircle(10,10,6,p);line(c,15,15,21,21);break;
            case "Calendar":c.drawRoundRect(3,4,21,22,2,2,p);line(c,8,2,8,6);line(c,16,2,16,6);line(c,3,10,21,10);break;
            case "Calculator":c.drawRoundRect(4,2,20,22,2,2,p);line(c,8,6,16,6);for(int y:new int[]{11,15,19})for(int x:new int[]{8,12,16})c.drawPoint(x,y,p);break;
            case "Mic":c.drawRoundRect(9,2,15,15,3,3,p);c.drawArc(5,5,19,19,0,180,false,p);line(c,19,10,19,12);line(c,5,10,5,12);line(c,12,19,12,22);break; // Lucide mic
            case "Design":{ // Lucide palette
                Path a=new Path();a.moveTo(12,22);a.arcTo(2,2,22,22,90,180,false);a.arcTo(2,2,22,20,270,90,false);a.arcTo(12,6,22,16,0,90,false);a.lineTo(14.75f,16);
                a.arcTo(13,16,16.5f,19.5f,-90,-126.87f,false);a.lineTo(13.65f,19.2f);a.arcTo(10.5f,18.5f,14,22,-36.87f,126.87f,false);a.close();c.drawPath(a,p);
                p.setStyle(Paint.Style.FILL);for(float[] d:new float[][]{{13.5f,6.5f},{17.5f,10.5f},{6.5f,12.5f},{8.5f,7.5f}})c.drawCircle(d[0],d[1],1.35f,p);p.setStyle(Paint.Style.STROKE);break;
            }
            case "Spellcheck":line(c,6,16,12,4,18,16);line(c,8,12,16,12);line(c,16,20,18,22,22,18);break; // Lucide spell-check (DRAFT A1)
            case "Info":c.drawCircle(12,12,9,p);c.drawPoint(12,8,p);line(c,12,11,12,17);break;
            default:line(c,5,12,19,12);
            }
            c.restore();
            if(badge!=0){
                float cx=getWidth()/2f+dp(getContext(),NEWS_OFFSET_DP),cy=getHeight()/2f-dp(getContext(),NEWS_OFFSET_DP),r=dp(getContext(),NEWS_DOT_DP)/2f;
                p.setStyle(Paint.Style.FILL);p.setAlpha(255);p.setColor(badgeRing);c.drawCircle(cx,cy,r+dp(getContext(),NEWS_RING_DP),p);p.setColor(badge);c.drawCircle(cx,cy,r,p);
            }
        }
    }
}

