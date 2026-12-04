package ink.satz;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import java.util.Random;
import static ink.satz.Style.*;

/**
 * The paint layer of "Charakter" (Lively and Playful): small square pixels with a soft edge, drawn over strip and keys
 * after they have drawn themselves (Board's surface calls draw from dispatchDraw). It only paints: no view, no size, no
 * touch area and no text changes. Effects are small state records with a fixed life in fixed-size pools; while one is
 * alive the host asks for the next frame, and when the last one is gone nothing runs (no animator, no timer).
 * In Classic the keyboard has no layer at all.
 *
 * Strength follows rule 7 of the concept: few pixels, low opacity, back to black after about half a second.
 */
final class EffectLayer {
    private final ViewGroup host;private final float d;private final Paint paint=new Paint();private final Random random;
    private int ink=0xffffffff,accent=0xffbca9ef,shade=0xff000000;
    /** Unlocks from completed milestone strands (Charakter.Unlock), switched on by the writer. */
    boolean gold,tail,doubleRing,cross,colorWaves,ember;
    /** The rhythm whose heat the glow line under the strip shows; null without the part "Glut". */
    Charakter.Rhythm heat;

    // Pixels: position, velocity, gravity (px, px/s, px/s²), start, life (ms), opacity, colour, flat (no fade).
    static final int MAX=160;
    private final float[] x=new float[MAX],y=new float[MAX],vx=new float[MAX],vy=new float[MAX],g=new float[MAX],a=new float[MAX];
    private final long[] t0=new long[MAX];private final int[] life=new int[MAX],color=new int[MAX];private final boolean[] flat=new boolean[MAX];private int n;
    // Rings: centre, final radius, start, life, number of pixels, opacity, all in the accent.
    static final int RINGS=8;
    private final float[] rx=new float[RINGS],ry=new float[RINGS],rr=new float[RINGS],ra=new float[RINGS];private final long[] rt=new long[RINGS];
    private final int[] rl=new int[RINGS],rn=new int[RINGS];private final boolean[] rc=new boolean[RINGS];private int rings;
    // Key shades: a rectangle over a key or the whole keyboard, lit (ink) or dimmed (shade), start, rise, hold, fall (ms).
    static final int SHADES=64;
    private final Rect[] sr=new Rect[SHADES];private final long[] st=new long[SHADES];private final int[] sIn=new int[SHADES],sHold=new int[SHADES],sOut=new int[SHADES];
    private final float[] sa=new float[SHADES];private final boolean[] sLit=new boolean[SHADES];private int shades;
    private boolean asked;

    EffectLayer(ViewGroup host){this(host,new Random());}
    EffectLayer(ViewGroup host,Random random){
        this.host=host;this.random=random;d=host.getResources().getDisplayMetrics().density;
        for(int i=0;i<SHADES;i++)sr[i]=new Rect();paint.setAntiAlias(false);
    }
    /** Colours from the design: ink for pixels, its accent, and the shade a dimmed key takes. */
    void colors(int ink,int accent,boolean dark){this.ink=ink;this.accent=accent;shade=dark?0xff000000:0xffffffff;}
    private int accent(){return gold?FX_GOLD:accent;}
    static long now(){return SystemClock.uptimeMillis();}
    boolean idle(){return n==0&&rings==0&&shades==0&&(heat==null||heat.heat(now())==0);}
    /** Everything off at once, the heat line too (it would keep asking for frames); the next effect sets heat again. */
    void clear(){n=0;rings=0;shades=0;heat=null;host.invalidate();}
    /** For the checks: the shades now waiting or showing, as {start, end, alpha·1000, top}. */
    long[][] shadeTimes(){long[][] out=new long[shades][];for(int i=0;i<shades;i++)out[i]=new long[]{st[i],st[i]+sIn[i]+sHold[i]+sOut[i],Math.round(sa[i]*1000),sr[i].top};return out;}

    // ---- what the keyboard reports ----------------------------------------------------------------

    /** A key landed: it glows on in a few pixels (warmer and longer with heat) and sends a faint ring over its neighbours. */
    void key(View key,boolean glow,boolean wave){
        Rect r=rect(key);if(r==null)return;long t=now();float h=heat==null?0:heat.heat(t);
        if(glow){
            int count=4+Math.round(h*4);float step=FX_GRID*d,inset=4*d;
            for(int i=0;i<count;i++){
                float px,py;
                if(cross){int arm=i%4,k=1+i/4;px=r.exactCenterX()+(arm==0?k:arm==1?-k:0)*step;py=r.exactCenterY()+(arm==2?k:arm==3?-k:0)*step;}
                else{px=r.left+inset+(int)(random.nextFloat()*Math.max(1,(r.width()-2*inset)/step))*step;py=r.top+inset+(int)(random.nextFloat()*Math.max(1,(r.height()-2*inset)/step))*step;}
                pixel(px,py,0,0,0,t,Math.round((260+random.nextFloat()*200)*(1+h*.9f)),.38f+h*.12f,random.nextFloat()<.15f+h*.35f?accent():ink,false);
            }
        }
        if(wave)ring(r.exactCenterX(),r.exactCenterY(),32,420,10,.2f,0,colorWaves);
        ask();
    }
    /** Period: a pale ring over the keys around it. Exclamation: a short stroke upwards. Question: a small rising arc. */
    void punctuation(char c,View key){
        Rect r=rect(key);if(r==null)return;long t=now();float cx=r.exactCenterX(),cy=r.exactCenterY();
        if(c=='.'){ring(cx,cy,140,620,32,.3f,0,false);if(doubleRing)ring(cx,cy,90,520,22,.22f,120,false);}
        else if(c=='!')for(int i=0;i<10;i++)pixel(cx-2*d+(i%2)*4*d,cy,(random.nextFloat()-.5f)*14*d,(-380-random.nextFloat()*140)*d,900*d,t+i*12,420+Math.round(random.nextFloat()*140),.5f,i%5==0?accent():ink,false);
        else if(c=='?')for(int i=0;i<11;i++){double angle=-Math.PI/2+(i/10.0-.5)*1.5;pixel(cx,cy,(float)Math.cos(angle)*220*d,(float)Math.sin(angle)*220*d,520*d,t+Math.abs(i-5)*16,560,.45f,i%5==0?accent():ink,false);}
        ask();
    }
    /** Sending lifts off: Lively a short stroke from the action key, Playful a loose pale row rising over the keyboard. */
    void send(View action,boolean big){
        Rect r=rect(action);if(r==null)return;long t=now();
        if(big){
            int w=host.getWidth(),h=host.getHeight();float gap=13*d;
            for(float px=6*d;px<w;px+=gap)pixel(px,h-4*d,0,(-560-random.nextFloat()*160)*d,0,t+Math.round(Math.abs(px-r.left)/d*.5f),460,.4f,((int)(px/gap))%5==0?accent():ink,false);
        }else for(int i=0;i<10;i++)pixel(r.exactCenterX(),r.top,0,-520*d,0,t+i*12,300,.6f,ink,false);
        ask();
    }
    /** After a correction at the space bar a short spark flies from the space bar to the strip, where the word was replaced. */
    void spark(View space){
        Rect r=rect(space),s=strip();if(r==null||s==null)return;long t=now();int count=tail?10:6;
        for(int i=0;i<count;i++){float off=(i-count/2f)*(tail?3:5)*d;fly(r.exactCenterX()+off,r.top+6*d,s.exactCenterX()+off*1.6f,s.exactCenterY(),260,t+i*(tail?14:20),i%3==0?accent():ink);}
        ask();
    }
    /** Deleting: a few pixels are drawn from the strip into the delete key. */
    void sog(View delete){
        Rect r=rect(delete),s=strip();if(r==null||s==null)return;long t=now();
        for(int i=0;i<3;i++)fly(s.exactCenterX()+(random.nextFloat()-.5f)*60*d,s.exactCenterY()+(random.nextFloat()-.5f)*8*d,r.exactCenterX(),r.exactCenterY(),260,t+i*18,ink);
        ask();
    }
    /** Holding and sliding on the space bar: a short trail of pixels behind the finger (screen x of the finger). */
    void trail(View space,float rawX){
        Rect r=rect(space);if(r==null)return;int[] at=new int[2];host.getLocationOnScreen(at);
        float px=Math.max(r.left+4*d,Math.min(r.right-6*d,rawX-at[0]));
        pixel(Math.round(px/(FX_GRID*d))*FX_GRID*d,r.top+r.height()*.5f,0,0,0,now(),320,.45f,random.nextFloat()<.25f?accent():ink,false);
        ask();
    }
    /** A word or emoji from the short list (Charakter.Trigger). */
    void trigger(Charakter.Trigger which){
        int w=host.getWidth(),h=host.getHeight();long t=now();if(w<=0)return;
        switch(which){
            case RAIN:for(int i=0;i<26;i++)pixel(random.nextFloat()*w,(40+random.nextFloat()*10)*d,0,(70+random.nextFloat()*50)*d,300*d,t+random.nextInt(500),600+random.nextInt(150),.45f,i%7==0?accent():ink,false);break;
            case CONFETTI:for(int i=0;i<30;i++){double angle=random.nextDouble()*Math.PI*2;float v=(90+random.nextFloat()*190)*d;
                pixel(w/2f,22*d,(float)Math.cos(angle)*v,(float)Math.sin(angle)*v-140*d,700*d,t,600+random.nextInt(150),.6f,i%4==2?accent():ink,false);}break;
            case LAUGH:{ // keys hop: pairs of pixels bounce off the top edge of a few keys (keys themselves never move)
                java.util.List<Rect> keys=keys();for(int i=0;i<Math.min(12,keys.size());i++){Rect k=keys.get(random.nextInt(keys.size()));
                    long at=t+random.nextInt(260);pixel(k.exactCenterX()-2*d,k.top+2*d,0,-120*d,900*d,at,280,.45f,ink,false);pixel(k.exactCenterX()+2*d,k.top+2*d,0,-120*d,900*d,at,280,.45f,i%3==0?accent():ink,false);}
                break;}
            // Big moments stay within FX_MOMENT_MAX and leave the strip alone, so the next word is never typed in the dark.
            case HUSH:shade(new Rect(0,stripBottom(),w,h),t,150,350,200,.16f,false);break;
            case NIGHT:{java.util.List<Rect> keys=keys();java.util.Collections.shuffle(keys,random);int step=Math.min(30,300/Math.max(1,keys.size()));
                for(int i=0;i<keys.size();i++)shade(keys.get(i),t+i*step,100,140,160,.18f,false);break;}
            case HEART:heart(w/2f,h/2f,t);heart(w/2f,h/2f,t+360);break;
        }
        ask();
    }
    /** Light runs over the keys from the bottom row up: soft for waking, strong for a milestone. */
    void wave(boolean strong){
        long t=now();java.util.List<Rect> keys=keys();if(keys.isEmpty())return;int top=Integer.MAX_VALUE,bottom=0;
        for(Rect k:keys){top=Math.min(top,k.top);bottom=Math.max(bottom,k.top);}
        for(Rect k:keys){
            int fromBottom=(bottom-k.top)/Math.max(1,keys.get(0).height());
            shade(k,t+fromBottom*(strong?50:38)+Math.round(k.left/d/10)*4,60,strong?140:60,strong?120:80,strong?.1f:.06f,true);
        }
        ask();
    }
    /** A milestone reached: one large moment, a wave over all keys and a ring from the space bar. */
    void milestone(View space){
        wave(true);Rect r=rect(space);if(r!=null)ring(r.exactCenterX(),r.exactCenterY(),300,FX_MOMENT_MAX,48,.4f,0,false);ask();
    }

    // ---- drawing ------------------------------------------------------------------------------------

    void draw(Canvas c){
        asked=false;long t=now();boolean alive=false;
        for(int i=0;i<shades;){
            long age=t-st[i];int total=sIn[i]+sHold[i]+sOut[i];
            if(age>total){remove(i,true);continue;}
            alive=true;
            if(age>=0){float k=age<sIn[i]?age/(float)sIn[i]:age<sIn[i]+sHold[i]?1:1-(age-sIn[i]-sHold[i])/(float)sOut[i];
                paint.setColor(sLit[i]?ink:shade);paint.setAlpha(Math.round(255*sa[i]*k));c.drawRect(sr[i],paint);}
            i++;
        }
        for(int i=0;i<n;){
            long age=t-t0[i];
            if(age>life[i]){remove(i,false);continue;}
            alive=true;
            if(age>=0){float k=age/(float)life[i],s=age/1000f;
                px(c,x[i]+vx[i]*s,y[i]+vy[i]*s+.5f*g[i]*s*s,flat[i]?a[i]:a[i]*(1-k)*(1-k*.3f),color[i]);}
            i++;
        }
        for(int i=0;i<rings;){
            long age=t-rt[i];
            if(age>rl[i]){removeRing(i);continue;}
            alive=true;
            if(age>=0){float k=age/(float)rl[i],e=1-(1-k)*(1-k)*(1-k),r=rr[i]*e,grid=FX_GRID*d;
                for(int j=0;j<rn[i];j++){double angle=j*Math.PI*2/rn[i];
                    px(c,Math.round((rx[i]+(float)Math.cos(angle)*r)/grid)*grid,Math.round((ry[i]+(float)Math.sin(angle)*r)/grid)*grid,ra[i]*(1-k),rc[i]||j%9==0?accent():ink);}}
            i++;
        }
        if(heat!=null){
            float h=heat.heat(t);Rect s=strip();
            if(h>0&&s!=null){alive=true;int count=(int)(host.getWidth()*h/(6*d));
                for(int i=0;i<count;i++)px(c,3*d+i*6*d,s.bottom-2*d,.14f+.3f*h,i>count*.6f||ember?accent():ink,2*d);}
        }
        if(alive)ask();
    }
    private void ask(){if(!asked){asked=true;host.postInvalidateOnAnimation();}}
    private void px(Canvas c,float px,float py,float alpha,int col){px(c,px,py,alpha,col,FX_PIXEL*d);}
    private void px(Canvas c,float px,float py,float alpha,int col,float size){
        if(alpha<=0)return;float halo=FX_HALO*d*(size/(FX_PIXEL*d));paint.setColor(col);
        paint.setAlpha(Math.round(255*alpha*FX_HALO_ALPHA));c.drawRect(px-halo,py-halo,px+size+halo,py+size+halo,paint);
        paint.setAlpha(Math.round(255*alpha));c.drawRect(px,py,px+size,py+size,paint);
    }

    // ---- pools --------------------------------------------------------------------------------------

    private void pixel(float px,float py,float pvx,float pvy,float pg,long start,int ms,float alpha,int col,boolean isFlat){
        if(n>=MAX)return;   // the budget is full: a new pixel waits for the next effect rather than adding cost
        x[n]=px;y[n]=py;vx[n]=pvx;vy[n]=pvy;g[n]=pg;t0[n]=start;life[n]=ms;a[n]=alpha;color[n]=col;flat[n]=isFlat;n++;
    }
    private void fly(float x0,float y0,float x1,float y1,int ms,long start,int col){pixel(x0,y0,(x1-x0)/ms*1000,(y1-y0)/ms*1000,0,start,ms,.6f,col,true);}
    private void ring(float cx,float cy,float radiusDp,int ms,int count,float alpha,int delay,boolean colored){
        if(rings>=RINGS)return;rx[rings]=cx;ry[rings]=cy;rr[rings]=radiusDp*d;rt[rings]=now()+delay;rl[rings]=Math.min(ms,FX_MOMENT_MAX);rn[rings]=count;ra[rings]=alpha;rc[rings]=colored;rings++;
    }
    private int stripBottom(){return host.getChildCount()>0?host.getChildAt(0).getBottom():0;}
    private void shade(Rect r,long start,int in,int hold,int out,float alpha,boolean lit){
        if(shades>=SHADES)return;hold=Math.max(0,Math.min(hold,FX_MOMENT_MAX-in-out));sr[shades].set(r);st[shades]=start;sIn[shades]=in;sHold[shades]=hold;sOut[shades]=out;sa[shades]=alpha;sLit[shades]=lit;shades++;
    }
    private void heart(float cx,float cy,long start){
        String[] rows={".##.##.","#######","#######",".#####.","..###..","...#..."};float grid=FX_GRID*d;
        for(int r=0;r<rows.length;r++)for(int k=0;k<rows[r].length();k++)if(rows[r].charAt(k)=='#')
            pixel(cx+(k-3)*grid,cy+(r-3)*grid,0,0,0,start,340,.45f,accent(),false);
    }
    private void remove(int i,boolean shadeRow){
        if(shadeRow){int last=--shades;Rect keep=sr[i];sr[i]=sr[last];sr[last]=keep;st[i]=st[last];sIn[i]=sIn[last];sHold[i]=sHold[last];sOut[i]=sOut[last];sa[i]=sa[last];sLit[i]=sLit[last];return;}
        int last=--n;x[i]=x[last];y[i]=y[last];vx[i]=vx[last];vy[i]=vy[last];g[i]=g[last];t0[i]=t0[last];life[i]=life[last];a[i]=a[last];color[i]=color[last];flat[i]=flat[last];
    }
    private void removeRing(int i){int last=--rings;rx[i]=rx[last];ry[i]=ry[last];rr[i]=rr[last];rt[i]=rt[last];rl[i]=rl[last];rn[i]=rn[last];ra[i]=ra[last];rc[i]=rc[last];}

    // ---- where things are ---------------------------------------------------------------------------

    /** A view's bounds in the host's coordinates, or null when it is not laid out inside the host. */
    private Rect rect(View v){
        if(v==null||v.getWidth()<=0)return null;int left=v.getLeft(),top=v.getTop();
        // Walked by hand: offsetDescendantRectToMyCoords also subtracts the view's own scroll, which a single-line
        // TextView (space, period) uses to centre its text.
        for(android.view.ViewParent p=v.getParent();p!=host;p=p.getParent()){
            if(!(p instanceof View))return null;View g=(View)p;left+=g.getLeft()-g.getScrollX();top+=g.getTop()-g.getScrollY();
        }
        return new Rect(left,top,left+v.getWidth(),top+v.getHeight());
    }
    /** The strip is the host's first child (Board adds it first). */
    private Rect strip(){return host.getChildCount()==0?null:rect(host.getChildAt(0));}
    /** The keys of the typing rows (every row after the strip: views with a cap), in the host's coordinates. */
    private java.util.List<Rect> keys(){
        java.util.List<Rect> out=new java.util.ArrayList<>();
        for(int i=1;i<host.getChildCount();i++){View row=host.getChildAt(i);if(!(row instanceof ViewGroup))continue;ViewGroup g=(ViewGroup)row;
            for(int k=0;k<g.getChildCount();k++){View key=g.getChildAt(k);if(key.getWidth()>0&&key.getBackground()!=null){Rect r=rect(key);if(r!=null)out.add(r);}}}
        return out;
    }
}
