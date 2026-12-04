package ink.satz;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import ink.satz.keyboard.R;
import java.util.*;
import static ink.satz.Style.*;

/**
 * Native chart views for the Satz design system (DESIGN_SYSTEM.md section 7). No chart library.
 * Every chart draws only the data it is given; pass real, locally recorded values (section 9) and add a caption
 * with what / period / sample via Kit.caption. All sizes come from Style tokens.
 */
final class Charts {
    private Charts(){}

    static float dp(View v,float d){return v.getResources().getDisplayMetrics().density*d;}

    /** Letter rows as the board lays them out (LetterGeometry): each row spans the full width and divides it by its own
     *  total weight (letters plus the side weights of insets, Shift and Delete), so the bottom row's keys are as wide as
     *  on the keyboard. Key height is 1.3 × a top-row key width for every row. */
    static final class Layout {
        final String[] rows;final float[] offsets,totals;final float units;
        Layout(String[] rows,float[] offsets,float[] totals){this.rows=rows;this.offsets=offsets;this.totals=totals;units=totals[0];}
        static Layout of(boolean german,boolean dedicatedUmlauts){
            LetterGeometry g=LetterGeometry.of(german,dedicatedUmlauts);LetterGeometry.Row[] r={g.top,g.middle,g.bottom};
            String[] rows=new String[3];float[] offsets=new float[3],totals=new float[3];
            for(int i=0;i<3;i++){rows[i]=r[i].letters;offsets[i]=r[i].sideWeight;totals[i]=r[i].totalWeight();}
            return new Layout(rows,offsets,totals);
        }
        /** Key height for a chart of the given width. */
        float keyHeight(float width){return width/units*1.3f;}
        /** Chart height for the three rows separated by rowGap. */
        int height(float width,float rowGap){return Math.round(keyHeight(width)*3+rowGap*2);}
        /** Rectangle of key i in row for a chart of the given width; gap is the horizontal space between keys. */
        RectF key(int row,int i,float width,float gap,float rowGap){
            float unit=width/totals[row],kh=keyHeight(width),left=(offsets[row]+i)*unit,top=row*(kh+rowGap);
            return new RectF(left+gap/2,top,left+unit-gap/2,top+kh);
        }
        int letters(){int n=0;for(String r:rows)n+=r.length();return n;}
    }

    /** Shared key-cap drawing: surfaceRaised fill, 1dp outlineStrong, radius 0.22 × key width. */
    static void drawKey(Canvas c,Paint fill,Paint stroke,RectF r,Theme t){
        float radius=KEY_CORNER*r.width();fill.setColor(t.surfaceRaised);c.drawRoundRect(r,radius,radius,fill);c.drawRoundRect(r,radius,radius,stroke);
    }

    // =============================================================================================
    /**
     * Key offset map (DESIGN_SYSTEM 7): the real learned horizontal touch offset per key for one keyboard profile.
     * Data = Vault.touchKeys() for the chosen profile. Marker 6dp at the offset with a dashed line to the key-centre
     * ring; applied offsets (what the keyboard uses) in positive, keys still calibrating in textTertiary at their raw
     * mean. Key fill steps with the sample count (legend "Samples", see fillFor). Only the measured axis (x) is shown.
     * Offsets are drawn enlarged by {@link #ENLARGE} (state it in the caption). Keys with no data show the bare key.
     */
    static final class KeyOffsetMap extends View {
        static final float ENLARGE=3f;
        /** Lower bounds of the "Samples" fill steps. */
        static final int[] SAMPLE_STEPS={1,12,24,48};
        final Theme t;Layout layout;final Map<String,Vault.TouchKey> keys=new HashMap<>();
        final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),stroke=new Paint(Paint.ANTI_ALIAS_FLAG),ink=new Paint(Paint.ANTI_ALIAS_FLAG),
            dash=new Paint(Paint.ANTI_ALIAS_FLAG),ring=new Paint(Paint.ANTI_ALIAS_FLAG);
        KeyOffsetMap(Context c,Layout layout,List<Vault.TouchKey> data){
            super(c);t=theme(c);this.layout=layout;
            for(Vault.TouchKey k:data)keys.put(k.letter.toLowerCase(Locale.ROOT),k);
            stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeWidth(dp(this,1));stroke.setColor(t.outlineStrong);
            ink.setTextAlign(Paint.Align.CENTER);ink.setTypeface(mono(c,500));
            dash.setStyle(Paint.Style.STROKE);dash.setStrokeWidth(dp(this,1.5f));dash.setPathEffect(new DashPathEffect(new float[]{dp(this,2.5f),dp(this,2.5f)},0));
            ring.setStyle(Paint.Style.STROKE);ring.setStrokeWidth(dp(this,1.5f));ring.setColor(t.keyCenter);
            setContentDescription(describe());
        }
        private String describe(){
            int applied=0,calibrating=0;for(Vault.TouchKey k:keys.values()){if(k.bias!=0)applied++;else calibrating++;}
            return getContext().getResources().getQuantityString(R.plurals.offset_map_description,applied+calibrating,applied+calibrating,applied,calibrating);
        }
        /** Key fill stepped by sample count (surfaceRaised → accentDim). */
        static int fillFor(Theme t,int count){
            if(count<SAMPLE_STEPS[0])return t.surfaceRaised;
            float f=count<SAMPLE_STEPS[1]?.25f:count<SAMPLE_STEPS[2]?.5f:count<SAMPLE_STEPS[3]?.75f:1f;return blend(t.surfaceRaised,t.accentDim,f);
        }
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w);setMeasuredDimension(width,layout.height(width,dp(this,8)));
        }
        @Override protected void onDraw(Canvas c){
            float unit=getWidth()/layout.units,gap=dp(this,4),rowGap=dp(this,8);
            ink.setTextSize(unit*.42f);
            for(int row=0;row<layout.rows.length;row++){
                String letters=layout.rows[row];
                for(int i=0;i<letters.length();i++){
                    String letter=String.valueOf(letters.charAt(i));
                    RectF r=layout.key(row,i,getWidth(),gap,rowGap);
                    Vault.TouchKey k=keys.get(letter);
                    float radius=KEY_CORNER*r.width();fill.setColor(fillFor(t,k==null?0:k.count));c.drawRoundRect(r,radius,radius,fill);c.drawRoundRect(r,radius,radius,stroke);
                    float cx=r.centerX(),markY=r.top+r.height()*.76f,half=r.width()/2-dp(this,4);
                    if(k!=null){
                        boolean applied=k.bias!=0;double shown=applied?k.bias:k.mean;int color=applied?t.positive:t.textTertiary;
                        float x=cx+(float)Math.max(-half,Math.min(half,shown*ENLARGE*r.width()));
                        if(Math.abs(x-cx)>dp(this,4)){dash.setColor(color);c.drawLine(cx,markY,x,markY,dash);}
                        c.drawCircle(cx,markY,dp(this,2.5f),ring);
                        fill.setColor(color);c.drawCircle(x,markY,dp(this,3f),fill);
                    }
                    ink.setColor(k==null?t.textTertiary:t.textPrimary);
                    c.drawText(letter.toUpperCase(Locale.GERMAN),cx,r.top+r.height()*.42f-(ink.descent()+ink.ascent())/2,ink);
                }
            }
        }
    }

    // =============================================================================================
    /** Legend dot + label pairs for charts ("● Applied offset   ○ Calibrating"). hollow draws a ring. */
    static final class LegendDot extends View {
        final int color;final boolean hollow;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        LegendDot(Context c,int color,boolean hollow){super(c);this.color=color;this.hollow=hollow;}
        @Override protected void onMeasure(int w,int h){int s=Math.round(dp(this,10));setMeasuredDimension(s,s);}
        @Override protected void onDraw(Canvas c){
            p.setColor(color);p.setStyle(hollow?Paint.Style.STROKE:Paint.Style.FILL);p.setStrokeWidth(dp(this,1.5f));
            c.drawCircle(getWidth()/2f,getHeight()/2f,hollow?dp(this,3.2f):dp(this,3.5f),p);
        }
    }

    // =============================================================================================
    /**
     * Touch heatmap from aggregated touch statistics (Insights.TouchStats: 2D histogram per key, no raw points).
     * Each histogram bin becomes a soft radial glow in heatGlow, alpha 0.3–0.9 ∝ √(bin / max bin), radius 1.5 bins
     * (≤ 0.55 key widths). Keys under MIN_SAMPLES_PER_KEY draw no glow. Individual points are never drawn because no
     * raw samples exist. With null stats it draws the empty key skeleton (empty state). Density is cached per size.
     * With a listener, tapping a key that has a glow selects it (accent outline) for the single-key analysis.
     */
    static final class TouchHeatmap extends View {
        interface KeyListener{void onKey(String letter);}
        final Theme t;final Layout layout;final Insights.TouchStats stats;Bitmap cache;KeyListener listener;String selected;
        final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),stroke=new Paint(Paint.ANTI_ALIAS_FLAG),ink=new Paint(Paint.ANTI_ALIAS_FLAG),mark=new Paint(Paint.ANTI_ALIAS_FLAG);
        TouchHeatmap(Context c,Layout layout,Insights.TouchStats stats){
            super(c);t=theme(c);this.layout=layout;this.stats=stats;
            stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeWidth(dp(this,1));stroke.setColor(t.outlineStrong);ink.setTextAlign(Paint.Align.CENTER);ink.setTypeface(mono(c,500));
            mark.setStyle(Paint.Style.STROKE);mark.setStrokeWidth(dp(this,SELECT_STROKE));mark.setColor(t.accent);
            describe();
        }
        /** Spoken summary in the app language; names the key whose analysis is shown below, if one is selected. */
        private void describe(){
            if(stats==null){setContentDescription(getContext().getString(R.string.heatmap_description_empty));return;}
            int lit=0;for(Insights.KeyStats k:stats.keys.values())if(k.n>=MIN_SAMPLES_PER_KEY)lit++;
            String all=getContext().getResources().getQuantityString(R.plurals.heatmap_description,lit,Kit.number(stats.samples()),lit);
            setContentDescription(selected==null?all:getContext().getString(R.string.heatmap_description_selected,all,selected.toUpperCase(Locale.GERMAN)));
        }
        /** Keys with enough samples to draw a glow; only these can be selected. */
        boolean shows(String letter){Insights.KeyStats k=stats==null||letter==null?null:stats.keys.get(letter);return k!=null&&k.n>=MIN_SAMPLES_PER_KEY;}
        void setKeyListener(KeyListener l){listener=l;setClickable(l!=null);}
        void select(String letter){selected=letter;describe();invalidate();}
        /** The key under (x, y), including half of the gap around it, or null. */
        String keyAt(float x,float y){
            float slack=dp(this,KEY_GAP);
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                RectF r=keyRect(row,i);r.inset(-slack,-slack);if(r.contains(x,y))return String.valueOf(layout.rows[row].charAt(i));
            }
            return null;
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(listener==null)return super.onTouchEvent(e);
            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                String letter=keyAt(e.getX(),e.getY());
                if(shows(letter)&&!letter.equals(selected)){select(letter);listener.onKey(letter);}
                performClick();
            }
            return true;
        }
        @Override public boolean performClick(){return super.performClick();}
        @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);setMeasuredDimension(width,layout.height(width,dp(this,8)));}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){cache=null;}
        private RectF keyRect(int row,int i){return layout.key(row,i,getWidth(),dp(this,KEY_GAP),dp(this,8));}
        private Bitmap density(){
            Bitmap b=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);if(stats==null)return b;Canvas c=new Canvas(b);
            float max=0;for(Insights.KeyStats k:stats.keys.values())if(k.n>=MIN_SAMPLES_PER_KEY)for(float v:k.bins)max=Math.max(max,v);
            if(max<=0)return b;Paint glow=new Paint(Paint.ANTI_ALIAS_FLAG);
            int cols=Insights.KeyStats.COLS,rows=Insights.KeyStats.ROWS;float ext=Insights.KeyStats.EXTENT;
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                Insights.KeyStats k=stats.keys.get(String.valueOf(layout.rows[row].charAt(i)));if(k==null||k.n<MIN_SAMPLES_PER_KEY)continue;
                RectF r=keyRect(row,i);float bw=2*ext*r.width()/cols,bh=2*ext*r.height()/rows,rad=Math.min(1.15f*Math.max(bw,bh),.4f*r.width());
                for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
                    float v=k.bins[y*cols+x];if(v<=0)continue;
                    float a=.3f+.6f*(float)Math.sqrt(v/max),gx=r.centerX()+((x+.5f)/cols*2-1)*ext*r.width(),gy=r.centerY()+((y+.5f)/rows*2-1)*ext*r.height();
                    glow.setShader(new RadialGradient(gx,gy,rad,Color.argb(Math.round(a*a*150),Color.red(t.heatGlow),Color.green(t.heatGlow),Color.blue(t.heatGlow)),Color.TRANSPARENT,Shader.TileMode.CLAMP));
                    c.drawCircle(gx,gy,rad,glow);
                }
            }
            return b;
        }
        @Override protected void onDraw(Canvas c){
            float unit=getWidth()/layout.units;ink.setTextSize(unit*.42f);
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                RectF r=keyRect(row,i);float radius=KEY_CORNER*r.width();fill.setColor(t.surfaceRaised);c.drawRoundRect(r,radius,radius,fill);c.drawRoundRect(r,radius,radius,stroke);
            }
            if(cache==null&&getWidth()>0&&getHeight()>0)cache=density();if(cache!=null)c.drawBitmap(cache,0,0,null);
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                String letter=String.valueOf(layout.rows[row].charAt(i));RectF r=keyRect(row,i);
                if(letter.equals(selected)){float radius=KEY_CORNER*r.width();c.drawRoundRect(r,radius,radius,mark);}
                Insights.KeyStats k=stats==null?null:stats.keys.get(letter);ink.setColor(k==null?t.textTertiary:t.textPrimary);
                c.drawText(letter.toUpperCase(Locale.GERMAN),r.centerX(),r.centerY()-(ink.descent()+ink.ascent())/2,ink);
            }
        }
    }

    // =============================================================================================
    /**
     * Single-key analysis (Ref. 09): the focus key and its row neighbours drawn large. Key centre = ring (keyCenter),
     * learned centre = positive dot at (meanX, meanY), dashed positive line between them, spread = soft glow from the
     * focus key's histogram (only with ≥ MIN_SAMPLES_PER_KEY). Needs Insights.KeyStats; null → empty skeleton.
     */
    static final class KeyAnalysis extends View {
        final Theme t;final String[] letters;final Insights.KeyStats focus;
        final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),stroke=new Paint(Paint.ANTI_ALIAS_FLAG),ink=new Paint(Paint.ANTI_ALIAS_FLAG),
            ring=new Paint(Paint.ANTI_ALIAS_FLAG),dash=new Paint(Paint.ANTI_ALIAS_FLAG),glow=new Paint(Paint.ANTI_ALIAS_FLAG);
        KeyAnalysis(Context c,String[] threeLetters,Insights.KeyStats focus){
            super(c);t=theme(c);letters=threeLetters;this.focus=focus;
            stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeWidth(dp(this,1.5f));stroke.setColor(t.outlineEmphasis);ink.setTextAlign(Paint.Align.CENTER);ink.setTypeface(mono(c,400));
            ring.setStyle(Paint.Style.STROKE);ring.setStrokeWidth(dp(this,1.5f));ring.setColor(t.keyCenter);
            dash.setStyle(Paint.Style.STROKE);dash.setStrokeWidth(dp(this,2));dash.setColor(t.positive);dash.setPathEffect(new DashPathEffect(new float[]{dp(this,3),dp(this,3)},0));
            setContentDescription(focus==null?c.getString(R.string.analysis_description_empty):c.getString(R.string.analysis_description,threeLetters[1].toUpperCase(Locale.GERMAN),
                offset(c,focus.meanX,R.string.offset_left,R.string.offset_right,R.string.offset_none_h),offset(c,focus.meanY,R.string.offset_up,R.string.offset_down,R.string.offset_none_v),Kit.number(focus.n)));
        }
        /** One axis of the learned centre in words, in whole percent of the key size ("4 % rechts"); y grows downwards. */
        static String offset(Context c,float v,int negative,int positive,int none){
            long p=Math.round(Math.abs(v)*100);return p==0?c.getString(none):c.getString(v<0?negative:positive,p+" %");
        }
        @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.round(width/3f*1.15f));}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),cell=w/3f,pad=dp(this,8),kw=cell-2*pad,kh=getHeight()-2*pad;ink.setTextSize(kw*.32f);
            for(int i=0;i<3;i++){
                RectF r=new RectF(i*cell+pad,pad,i*cell+pad+kw,pad+kh);float radius=KEY_CORNER*kw;
                if(letters[i].isEmpty())continue;
                fill.setColor(t.surfaceRaised);c.drawRoundRect(r,radius,radius,fill);c.drawRoundRect(r,radius,radius,stroke);
                boolean data=i==1&&focus!=null&&focus.n>0;
                if(data&&focus.n>=MIN_SAMPLES_PER_KEY){
                    float ext=Insights.KeyStats.EXTENT,max=0;for(float v:focus.bins)max=Math.max(max,v);int cols=Insights.KeyStats.COLS,rows=Insights.KeyStats.ROWS;
                    float rad=1.6f*2*ext*kw/cols;
                    if(max>0)for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){float v=focus.bins[y*cols+x];if(v<=0)continue;
                        float a=.3f+.6f*(float)Math.sqrt(v/max),gx=r.centerX()+((x+.5f)/cols*2-1)*ext*kw,gy=r.centerY()+((y+.5f)/rows*2-1)*ext*kh;
                        glow.setShader(new RadialGradient(gx,gy,rad,Color.argb(Math.round(a*120),Color.red(t.heatGlow),Color.green(t.heatGlow),Color.blue(t.heatGlow)),Color.TRANSPARENT,Shader.TileMode.CLAMP));
                        c.drawCircle(gx,gy,rad,glow);}
                }
                ink.setColor(i==1?t.textPrimary:t.textSecondary);c.drawText(letters[i].toUpperCase(Locale.GERMAN),r.centerX(),r.centerY()-(ink.descent()+ink.ascent())/2,ink);
                if(i==1&&data){
                    c.drawCircle(r.centerX(),r.centerY(),dp(this,6),ring);
                    {
                        float lx=r.centerX()+focus.meanX*kw,ly=r.centerY()+focus.meanY*kh;
                        c.drawLine(r.centerX(),r.centerY(),lx,ly,dash);fill.setColor(t.positive);c.drawCircle(lx,ly,dp(this,6),fill);
                    }
                }
            }
        }
    }

    // =============================================================================================
    /**
     * Typing portrait, the image of the personal engine: the letter rows of the user's own keyboard, lit by where the
     * confirmed touches of everyday typing land (Insights.TouchStats: 9×7 counts per key, no raw points, no order, no
     * time). Brightness ∝ √(count / fullest bin of the whole keyboard), so much-used keys glow more than rare ones and
     * the densest spots get a light core. Keys under MIN_SAMPLES_PER_KEY stay dark; null stats draw the bare rows
     * (empty state). Not interactive: the selectable heatmap for the analysis is TouchHeatmap.
     * onAccent = drawn on the hero surface (surfaceAccent). animate = the light fades in once (MS_LONG).
     */
    static final class TypingPortrait extends View {
        final Theme t;final Layout layout;final Insights.TouchStats stats;final boolean onAccent;Bitmap cache;float reveal=1f;
        /** Mean light under each letter (premultiplied r, g, b and coverage, 0..1), in key order: decides the ink of the letter. */
        private float[][] under;
        final Paint cap=new Paint(Paint.ANTI_ALIAS_FLAG),ink=new Paint(Paint.ANTI_ALIAS_FLAG),light=new Paint(Paint.FILTER_BITMAP_FLAG);
        TypingPortrait(Context c,Layout layout,Insights.TouchStats stats,boolean onAccent,boolean animate){
            super(c);t=theme(c);this.layout=layout;this.stats=stats;this.onAccent=onAccent;
            ink.setTextAlign(Paint.Align.CENTER);ink.setTypeface(mono(c,500));ink.setShadowLayer(dp(this,3),0,0,alpha(t.background,.7f));
            int lit=0;if(stats!=null)for(Insights.KeyStats k:stats.keys.values())if(k.n>=MIN_SAMPLES_PER_KEY)lit++;
            setContentDescription(stats==null?c.getString(R.string.portrait_description_empty):c.getResources().getQuantityString(R.plurals.portrait_description,lit,Kit.number(stats.samples()),lit));
            if(animate&&stats!=null&&!reducedMotion(c)){reveal=0;addOnAttachStateChangeListener(new OnAttachStateChangeListener(){
                boolean done;public void onViewAttachedToWindow(View v){if(done)return;done=true;ValueAnimator a=ValueAnimator.ofFloat(0,1);a.setDuration(MS_LONG);a.setStartDelay(MS_SHORT);
                    a.setInterpolator(enter());a.addUpdateListener(x->{reveal=(float)x.getAnimatedValue();invalidate();});a.start();}
                public void onViewDetachedFromWindow(View v){}});}
        }
        /** Room above and below the rows, so the light of the outer rows is not cut at the view's edge. */
        private float pad(){return dp(this,10);}
        private RectF keyRect(int row,int i){RectF r=layout.key(row,i,getWidth(),dp(this,5),dp(this,6));r.offset(0,pad());return r;}
        private boolean lit(String letter){Insights.KeyStats k=stats==null?null:stats.keys.get(letter);return k!=null&&k.n>=MIN_SAMPLES_PER_KEY;}
        /**
         * Cap of a key: it warms with every touch counted on it until the key lights up. Below the threshold the cap
         * is the only thing that changes, so a new portrait answers the first sentences without showing where on a
         * key a handful of touches landed.
         */
        private int capColor(String letter){
            int base=onAccent?t.accentContainer:t.surfaceRaised;Insights.KeyStats k=stats==null?null:stats.keys.get(letter);
            return k==null||k.n<=0?base:blend(base,t.accentMuted,PORTRAIT_WARM*reveal*Math.min(1f,k.n/(float)MIN_SAMPLES_PER_KEY));
        }
        @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);setMeasuredDimension(width,layout.height(width,dp(this,6))+Math.round(2*pad()));}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){cache=null;}
        private Bitmap light(){
            Bitmap b=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);if(stats==null)return b;Canvas c=new Canvas(b);
            float max=0;for(Insights.KeyStats k:stats.keys.values())if(k.n>=MIN_SAMPLES_PER_KEY)for(float v:k.bins)max=Math.max(max,v);
            if(max<=0)return b;
            Paint glow=new Paint(Paint.ANTI_ALIAS_FLAG);glow.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            int cols=Insights.KeyStats.COLS,rows=Insights.KeyStats.ROWS;float ext=Insights.KeyStats.EXTENT;
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                String letter=String.valueOf(layout.rows[row].charAt(i));if(!lit(letter))continue;
                Insights.KeyStats k=stats.keys.get(letter);RectF r=keyRect(row,i);
                float bw=2*ext*r.width()/cols,bh=2*ext*r.height()/rows,rad=1.6f*Math.max(bw,bh),core=.5f*rad;
                for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
                    float v=k.bins[y*cols+x];if(v<=0)continue;
                    float f=(float)Math.sqrt(v/max),gx=r.centerX()+((x+.5f)/cols*2-1)*ext*r.width(),gy=r.centerY()+((y+.5f)/rows*2-1)*ext*r.height();
                    glow.setShader(new RadialGradient(gx,gy,rad,alpha(t.heatGlow,f*.34f),Color.TRANSPARENT,Shader.TileMode.CLAMP));c.drawCircle(gx,gy,rad,glow);
                    if(f>.5f){glow.setShader(new RadialGradient(gx,gy,core,alpha(t.sampleDot,(f-.5f)*.8f),Color.TRANSPARENT,Shader.TileMode.CLAMP));c.drawCircle(gx,gy,core,glow);}
                }
            }
            // What stands under each letter: a 5 × 5 grid over the glyph's box.
            float unit=getWidth()/layout.units;List<float[]> means=new ArrayList<>();
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                RectF r=keyRect(row,i);float[] m=new float[4];
                for(int y=-2;y<=2;y++)for(int x=-2;x<=2;x++){
                    int px=Math.max(0,Math.min(b.getWidth()-1,Math.round(r.centerX()+x*unit*.06f))),py=Math.max(0,Math.min(b.getHeight()-1,Math.round(r.centerY()+y*unit*.08f)));
                    int pixel=b.getPixel(px,py);float a=Color.alpha(pixel)/255f;
                    m[0]+=a*Color.red(pixel)/255f/25;m[1]+=a*Color.green(pixel)/255f/25;m[2]+=a*Color.blue(pixel)/255f/25;m[3]+=a/25;
                }
                means.add(m);
            }
            under=means.toArray(new float[0][]);
            return b;
        }
        private static float linear(float channel){return channel<=.04045f?channel/12.92f:(float)Math.pow((channel+.055f)/1.055f,2.4);}
        private static float luminance(float r,float g,float b){return .2126f*linear(r)+.7152f*linear(g)+.0722f*linear(b);}
        private static float luminance(int color){return luminance(Color.red(color)/255f,Color.green(color)/255f,Color.blue(color)/255f);}
        /**
         * Ink of a lit letter: light on a key that glows a little, dark on a key whose light would wash a light letter
         * out. Whichever has the higher contrast against the key cap with its light at the current reveal.
         */
        private boolean darkInk(int key,int capColor){
            if(under==null||key>=under.length)return false;float[] m=under[key];float keep=1-m[3]*reveal;
            float back=luminance(Math.min(1,m[0]*reveal+keep*Color.red(capColor)/255f),Math.min(1,m[1]*reveal+keep*Color.green(capColor)/255f),Math.min(1,m[2]*reveal+keep*Color.blue(capColor)/255f));
            return (back+.05f)/(luminance(t.background)+.05f)>(luminance(t.textPrimary)+.05f)/(back+.05f);
        }
        @Override protected void onDraw(Canvas c){
            float unit=getWidth()/layout.units;ink.setTextSize(unit*.38f);
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++){
                RectF r=keyRect(row,i);float radius=KEY_CORNER*r.width();cap.setColor(capColor(String.valueOf(layout.rows[row].charAt(i))));c.drawRoundRect(r,radius,radius,cap);
            }
            if(cache==null&&getWidth()>0&&getHeight()>0)cache=light();
            if(cache!=null&&reveal>0){light.setAlpha(Math.round(255*reveal));c.drawBitmap(cache,0,0,light);}
            int key=0;float halo=dp(this,3);
            for(int row=0;row<layout.rows.length;row++)for(int i=0;i<layout.rows[row].length();i++,key++){
                String letter=String.valueOf(layout.rows[row].charAt(i));RectF r=keyRect(row,i);
                Insights.KeyStats k=stats==null?null:stats.keys.get(letter);boolean dark=lit(letter)&&darkInk(key,capColor(letter));
                // Letters of untouched keys are secondary, not tertiary: on the accent container tertiary falls below 4.5:1.
                ink.setColor(dark?t.background:k!=null&&k.n>0?t.textPrimary:t.textSecondary);
                if(dark)ink.clearShadowLayer();else ink.setShadowLayer(halo,0,0,alpha(t.background,.7f));
                c.drawText(letter.toUpperCase(Locale.GERMAN),r.centerX(),r.centerY()-(ink.descent()+ink.ascent())/2,ink);
            }
        }
    }
    static int alpha(int color,float a){return Color.argb(Math.round(255*Math.max(0,Math.min(1,a))),Color.red(color),Color.green(color),Color.blue(color));}

    // =============================================================================================
    /**
     * One row of the effect comparison (Insights.Effect): a 0–100 % track with a ring at the share without learning
     * and a dot at the share with learning, joined by a bar whose length is the difference (accent when learning
     * helped, warning when it did not). The scale is always 0–100 %, so rows compare. animate = the dot travels once
     * from the ring to its place (MS_LONG). surface = the colour of the card behind it (fills the ring).
     */
    static final class EffectBar extends View {
        final Theme t;final float without,with;final int surface;float shown;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        EffectBar(Context c,float without,float with,int surface,boolean animate){
            super(c);t=theme(c);this.without=without;this.with=with;this.surface=surface;shown=with;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if(animate&&!reducedMotion(c)){shown=without;addOnAttachStateChangeListener(new OnAttachStateChangeListener(){
                boolean done;public void onViewAttachedToWindow(View v){if(done)return;done=true;ValueAnimator a=ValueAnimator.ofFloat(without,with);a.setDuration(MS_LONG);a.setStartDelay(MS_MEDIUM);
                    a.setInterpolator(move());a.addUpdateListener(x->{shown=(float)x.getAnimatedValue();invalidate();});a.start();}
                public void onViewDetachedFromWindow(View v){}});}
        }
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(dp(this,16)));}
        @Override protected void onDraw(Canvas c){
            float r=dp(this,5.5f),x0=r,x1=getWidth()-r,y=getHeight()/2f,xa=x0+(x1-x0)*without,xb=x0+(x1-x0)*shown;
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(this,2));p.setColor(t.track);c.drawLine(x0,y,x1,y,p);
            p.setStrokeWidth(dp(this,1));p.setColor(t.outlineEmphasis);for(float tick:new float[]{0,.5f,1}){float x=x0+(x1-x0)*tick;c.drawLine(x,y-dp(this,4),x,y+dp(this,4),p);}
            p.setStrokeWidth(dp(this,4));p.setColor(with>=without?t.accentStrong:t.warning);if(Math.abs(xb-xa)>1)c.drawLine(xa,y,xb,y,p);
            p.setStyle(Paint.Style.FILL);p.setColor(surface);c.drawCircle(xa,y,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(this,1.5f));p.setColor(t.textSecondary);c.drawCircle(xa,y,r-dp(this,.75f),p);
            p.setStyle(Paint.Style.FILL);p.setColor(with>=without?t.accent:t.warning);c.drawCircle(xb,y,r,p);
        }
    }

    /** Small rounded swatch for stepped legends ("Samples"). */
    static final class Swatch extends View {
        final int color;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Swatch(Context c,int color){super(c);this.color=color;}
        @Override protected void onMeasure(int w,int h){int s=Math.round(dp(this,10));setMeasuredDimension(s,s);}
        @Override protected void onDraw(Canvas c){p.setColor(color);float r=dp(this,3);c.drawRoundRect(0,0,getWidth(),getHeight(),r,r,p);}
    }

    /** Daily bars (not a line), e.g. "entries last seen per day". values ≥ 0, oldest first; empty days show a stub. */
    static final class DayBars extends View {
        final Theme t;final int[] values;final String[] labels;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG),axis=new Paint(Paint.ANTI_ALIAS_FLAG);
        DayBars(Context c,int[] values,String[] labels){
            super(c);t=theme(c);this.values=values;this.labels=labels;
            axis.setColor(t.textSecondary);axis.setTypeface(mono(c,400));axis.setTextAlign(Paint.Align.CENTER);
            axis.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,12,getResources().getDisplayMetrics()));
        }
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(dp(this,120)));}
        @Override protected void onDraw(Canvas c){
            int n=values.length;if(n==0)return;float labelH=dp(this,22),h=getHeight()-labelH,slot=getWidth()/(float)n,bw=Math.min(dp(this,18),slot*.5f);int max=1;for(int v:values)max=Math.max(max,v);
            for(int i=0;i<n;i++){
                float x=slot*i+slot/2,top=values[i]>0?h-(h-dp(this,4))*values[i]/max:h-dp(this,3);
                p.setColor(values[i]>0?t.accent:t.track);c.drawRoundRect(x-bw/2,top,x+bw/2,h,dp(this,3),dp(this,3),p);
                if(labels!=null&&i<labels.length)c.drawText(labels[i],x,getHeight()-dp(this,4),axis);
            }
        }
    }

    // =============================================================================================
    /** Line/area chart (monotone cubic, no overshoot), 2.5dp accent line, 9 % area, dashed grid, x labels. */
    static final class AreaChart extends View {
        final Theme t;final float[] values;final String[] labels;float reveal=1f;
        final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG),area=new Paint(Paint.ANTI_ALIAS_FLAG),grid=new Paint(Paint.ANTI_ALIAS_FLAG),axis=new Paint(Paint.ANTI_ALIAS_FLAG);
        AreaChart(Context c,float[] values,String[] labels){
            super(c);t=theme(c);this.values=values;this.labels=labels;
            line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(dp(this,LINE_STROKE));line.setStrokeCap(Paint.Cap.ROUND);line.setStrokeJoin(Paint.Join.ROUND);line.setColor(t.accent);
            area.setColor(t.accent);area.setAlpha(Math.round(AREA_ALPHA*255));
            grid.setStyle(Paint.Style.STROKE);grid.setStrokeWidth(dp(this,GRID_STROKE));grid.setColor(t.chartGrid);grid.setPathEffect(new DashPathEffect(new float[]{dp(this,GRID_DASH[0]),dp(this,GRID_DASH[1])},0));
            axis.setColor(t.textSecondary);axis.setTypeface(mono(c,400));axis.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,12,getResources().getDisplayMetrics()));
            if(!reducedMotion(c)){reveal=0;addOnAttachStateChangeListener(new OnAttachStateChangeListener(){
                boolean done;public void onViewAttachedToWindow(View v){if(done)return;done=true;ValueAnimator a=ValueAnimator.ofFloat(0,1);a.setDuration(MS_LONG);
                    a.setInterpolator(new android.view.animation.PathInterpolator(0,0,0,1));a.addUpdateListener(x->{reveal=(float)x.getAnimatedValue();invalidate();});a.start();}
                public void onViewDetachedFromWindow(View v){}});}
        }
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(dp(this,180)));}
        @Override protected void onDraw(Canvas c){
            float labelH=labels==null?0:dp(this,24),w=getWidth(),h=getHeight()-labelH,pad=dp(this,4);
            for(int i=1;i<=4;i++){float y=h*i/5f;c.drawLine(0,y,w,y,grid);}
            if(labels!=null)for(int i=0;i<labels.length;i++){
                axis.setTextAlign(i==0?Paint.Align.LEFT:i==labels.length-1?Paint.Align.RIGHT:Paint.Align.CENTER);
                c.drawText(labels[i],labels.length==1?0:w*i/(labels.length-1f),getHeight()-dp(this,4),axis);
            }
            if(values==null||values.length<2)return;
            float min=Float.MAX_VALUE,max=-Float.MAX_VALUE;for(float v:values){min=Math.min(min,v);max=Math.max(max,v);}
            if(max-min<1e-6f){max+=1;min-=1;}
            int n=values.length;float[] x=new float[n],y=new float[n];
            for(int i=0;i<n;i++){x[i]=w*i/(n-1f);y[i]=pad+(h-2*pad)*(1-(values[i]-min)/(max-min));}
            Path p=monotone(x,y);c.save();c.clipRect(0,0,w*reveal,getHeight());
            Path fillPath=new Path(p);fillPath.lineTo(x[n-1],h);fillPath.lineTo(x[0],h);fillPath.close();c.drawPath(fillPath,area);c.drawPath(p,line);c.restore();
        }
    }
    /** Fritsch–Carlson monotone cubic interpolation through the points. */
    static Path monotone(float[] x,float[] y){
        int n=x.length;Path p=new Path();p.moveTo(x[0],y[0]);if(n<3){for(int i=1;i<n;i++)p.lineTo(x[i],y[i]);return p;}
        float[] d=new float[n-1],m=new float[n];
        for(int i=0;i<n-1;i++)d[i]=(y[i+1]-y[i])/(x[i+1]-x[i]);
        m[0]=d[0];m[n-1]=d[n-2];for(int i=1;i<n-1;i++)m[i]=d[i-1]*d[i]<=0?0:(d[i-1]+d[i])/2;
        for(int i=0;i<n-1;i++){if(d[i]==0){m[i]=0;m[i+1]=0;continue;}float a=m[i]/d[i],b=m[i+1]/d[i],s=a*a+b*b;if(s>9){float k=3/(float)Math.sqrt(s);m[i]=k*a*d[i];m[i+1]=k*b*d[i];}}
        for(int i=0;i<n-1;i++){float h=x[i+1]-x[i];p.cubicTo(x[i]+h/3,y[i]+m[i]*h/3,x[i+1]-h/3,y[i+1]-m[i+1]*h/3,x[i+1],y[i+1]);}
        return p;
    }

    // =============================================================================================
    /** Step rail: one segment per step of a fixed sequence (the ten sentences of a practice day). Finished steps are
     *  lit in the accent, the step in work is half lit, later ones stay on the track. set(done,true) lights the step
     *  that was just finished once, from the left. Decorative: the label next to it says the same in words. */
    static final class StepRail extends View {
        final Theme t;final int total;int done;float fill=1f;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        StepRail(Context c,int total,int done){super(c);t=theme(c);this.total=total;this.done=Math.max(0,Math.min(done,total));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void set(int value,boolean animate){
            value=Math.max(0,Math.min(value,total));boolean grew=value==done+1;done=value;fill=1f;
            if(animate&&grew&&!reducedMotion(getContext())){
                fill=0;ValueAnimator a=ValueAnimator.ofFloat(0,1);a.setDuration(MS_MEDIUM);a.setInterpolator(move());
                a.addUpdateListener(x->{fill=(float)x.getAnimatedValue();invalidate();});a.start();
            }
            invalidate();
        }
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(dp(this,BAR_H)));}
        @Override protected void onDraw(Canvas c){
            float gap=dp(this,KEY_GAP),w=(getWidth()-gap*(total-1))/total,h=getHeight(),r=h/2;
            for(int i=0;i<total;i++){
                float x=i*(w+gap);boolean filling=i==done-1&&fill<1;
                p.setColor(i<done&&!filling?t.accent:i==done||filling?t.accentMuted:t.track);c.drawRoundRect(x,0,x+w,h,r,r,p);
                if(filling&&fill>0){p.setColor(t.accent);c.drawRoundRect(x,0,x+Math.max(h,w*fill),h,r,r,p);}
            }
        }
    }

    // =============================================================================================
    /** Milestone ladder (page "Milestones"): one rail of square pixels per stage, filled as far as the number has come,
     *  and a larger pixel at each stage that lights once it is reached. Gold when the strand is complete (DECISIONS
     *  2026-12-04). Decorative: the numbers under it and the row's text say the same in words. */
    static final class MilestoneLadder extends View {
        final Theme t;final float[] progress;final int reached;final boolean complete;final Paint p=new Paint();
        MilestoneLadder(Context c,float[] progress,int reached,boolean complete){super(c);t=theme(c);this.progress=progress;this.reached=reached;this.complete=complete;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(dp(this,STEPPER_THUMB)));}
        @Override protected void onDraw(Canvas c){
            int n=progress.length;float stop=dp(this,STEPPER_STOP),px=dp(this,STEPPER_PIXEL),grid=dp(this,STEPPER_GRID),cy=getHeight()/2f;
            float seg=(getWidth()-stop/2)/n;int lit=complete?FX_GOLD:t.accent;
            for(int i=0;i<n;i++){
                float from=i*seg,to=(i+1)*seg-stop/2,end=from+(to-from)*progress[i];
                for(float x=from+grid/2;x<to-grid/2+.5f;x+=grid){p.setColor(x<=end?lit:t.outlineStrong);c.drawRect(x-px/2,cy-px/2,x+px/2,cy+px/2,p);}
                float m=(i+1)*seg-stop/2;p.setColor(i<reached?lit:t.outlineStrong);
                if(i<reached){p.setAlpha(Math.round(255*FX_HALO_ALPHA));c.drawRect(m-stop/2-px,cy-stop/2-px,m+stop/2+px,cy+stop/2+px,p);p.setAlpha(255);}
                c.drawRect(m-stop/2,cy-stop/2,m+stop/2,cy+stop/2,p);
            }
        }
    }

    // =============================================================================================
    /** Sparkline: 2dp straight segments with 9 % area and a dot on the latest value, no axes. Height 56dp unless the
     *  layout gives one. All values equal draw a flat line; fewer than two values draw nothing. */
    static final class Sparkline extends View {
        final Theme t;final float[] values;final int color;final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG),area=new Paint(Paint.ANTI_ALIAS_FLAG);
        Sparkline(Context c,float[] values){this(c,values,theme(c).accent);}
        Sparkline(Context c,float[] values,int color){super(c);t=theme(c);this.values=values;this.color=color;
            line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(dp(this,SPARK_STROKE));line.setStrokeJoin(Paint.Join.ROUND);line.setStrokeCap(Paint.Cap.ROUND);line.setColor(color);
            area.setColor(color);area.setAlpha(Math.round(AREA_ALPHA*255));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onMeasure(int w,int h){
            setMeasuredDimension(MeasureSpec.getMode(w)==MeasureSpec.UNSPECIFIED?Math.round(dp(this,96)):MeasureSpec.getSize(w),MeasureSpec.getMode(h)==MeasureSpec.EXACTLY?MeasureSpec.getSize(h):Math.round(dp(this,56)));
        }
        @Override protected void onDraw(Canvas c){
            if(values==null||values.length<2)return;float end=dp(this,3),w=getWidth()-end,h=getHeight(),pad=dp(this,4);
            float min=Float.MAX_VALUE,max=-Float.MAX_VALUE;for(float v:values){min=Math.min(min,v);max=Math.max(max,v);}if(max-min<1e-6f){max+=1;min-=1;}
            Path p=new Path();float x=0,y=0;for(int i=0;i<values.length;i++){x=w*i/(values.length-1f);y=pad+(h-2*pad)*(1-(values[i]-min)/(max-min));if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}
            Path f=new Path(p);f.lineTo(w,h);f.lineTo(0,h);f.close();c.drawPath(f,area);c.drawPath(p,line);
            line.setStyle(Paint.Style.FILL);c.drawCircle(x,y,end,line);line.setStyle(Paint.Style.STROKE);
        }
    }

    // =============================================================================================
    /**
     * Waveform of real levels (0..1, e.g. RMS envelope). Capsules 4dp / gap 4dp, symmetric; bars before progress
     * in accentStrong, after in accentDim. signature=true fades opacity towards the edges (activity signature).
     * Idle (all zero) draws flat minimum bars, never fake motion. Call setLevels() for live updates.
     */
    static final class Waveform extends View {
        final Theme t;float[] levels;float progress=1f;final boolean signature;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Waveform(Context c,float[] levels,boolean signature){super(c);t=theme(c);this.levels=levels;this.signature=signature;}
        void setLevels(float[] levels,float progress){this.levels=levels;this.progress=progress;invalidate();}
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getMode(h)==MeasureSpec.EXACTLY?MeasureSpec.getSize(h):Math.round(dp(this,96)));}
        @Override protected void onDraw(Canvas c){
            float bar=dp(this,WAVE_BAR),gap=dp(this,WAVE_GAP),h=getHeight(),mid=h/2f;int count=(int)((getWidth()+gap)/(bar+gap));if(count<=0)return;
            float start=(getWidth()-(count*(bar+gap)-gap))/2f;
            for(int i=0;i<count;i++){
                float level=0;if(levels!=null&&levels.length>0){level=levels[Math.min(levels.length-1,(int)((long)i*levels.length/count))];}
                float half=Math.max(dp(this,3),Math.min(1,level)*(h/2-bar/2)); /* idle bars stay ~6dp tall */float x=start+i*(bar+gap);
                boolean played=i<count*progress;int color=played?t.accentStrong:t.accentDim;p.setColor(color);
                if(signature){float e=1-Math.abs(i-(count-1)/2f)/((count-1)/2f+1e-3f);p.setColor(blend(t.accentDim,t.accentStrong,Math.min(1,e*1.4f)));}
                c.drawRoundRect(x,mid-half,x+bar,mid+half,bar/2,bar/2,p);
            }
        }
    }
    static int blend(int a,int b,float f){
        return Color.rgb(Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*f),Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*f),Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f));
    }
}
