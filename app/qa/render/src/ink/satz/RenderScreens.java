package ink.satz;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.Bundle;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Desktop render of the real Settings screens and the typing practice (Robolectric native graphics: real framework code, real Skia).
 * Not an emulator: no system bars, no insets, no real device fonts scale. Evidence level R, never E.
 * Fixture data is SYNTHETIC and lives only here. See README.md next to render.sh.
 * System properties: render.pages (comma list of page names or "all"), render.state (empty|few|filled), render.out (dir),
 * render.locale (de|en), render.height (dp, default 2400), render.font (font scale, default 1), render.motion (1 keeps animations running).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderScreens {
    static final String[] ALL={"Keyboard","Intelligence","Learning activity","Diagnostics","Touch accuracy","Prediction and learning","Keys and appearance","Dictation","Privacy","About","What's new","Toolbar","Design","Own design","Advanced keys","Keys: language","Keys: size","Keys: typing","Keys: feel","Charakter","Milestones","Swipe trail","Strip design","Learned words","Learned corrections","Personal dictionary","Text shortcuts","Personal details","Setup"};

    /** The typing practice in four moments: a sentence waiting, being typed (with one mistake when filled), typed completely, and the daily goal reached. */
    static final String[] PRACTICE={"Practice","Practice typing","Practice ready","Practice done"};

    @Test public void render()throws Exception{
        FakeKeyStore.install();
        String state=System.getProperty("render.state","empty"),outDir=System.getProperty("render.out","out/png"),pagesArg=System.getProperty("render.pages","all");
        String locale=System.getProperty("render.locale","de");
        Locale.setDefault(Locale.forLanguageTag(locale.equals("de")?"de-DE":"en-US"));
        // -Drender.width=<dp> renders a wider screen (a tablet: 1280 with -Drender.sw=800), smallest width as Android counts it.
        String sw=System.getProperty("render.sw","");
        RuntimeEnvironment.setQualifiers(locale+(sw.isEmpty()?"":"-sw"+sw+"dp")+"-w"+System.getProperty("render.width","411")+"dp-h"+System.getProperty("render.height","2400")+"dp-420dpi");
        RuntimeEnvironment.setFontScale(Float.parseFloat(System.getProperty("render.font","1")));
        Context app=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=app.getSharedPreferences("preferences",0);
        prefs.edit().putBoolean("setupSeen",true).commit();
        android.provider.Settings.Global.putFloat(app.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,"1".equals(System.getProperty("render.motion","0"))?1f:0f);
        boolean filled=state.equals("filled");
        if(filled)Fixtures.fill(app,prefs);else if(state.equals("few"))Fixtures.few(app,prefs);
        else if(!state.equals("empty"))throw new IllegalArgumentException("unknown state \""+state+"\", use empty, few or filled");
        for(String key:System.getProperty("render.off","").split(","))if(!key.isEmpty())prefs.edit().putBoolean(key,false).commit();
        for(String key:System.getProperty("render.on","").split(","))if(!key.isEmpty())prefs.edit().putBoolean(key,true).commit();
        // A running learning pause (#323): -Drender.pause=true
        if(Boolean.getBoolean("render.pause")){LearnPause.start(prefs,System.currentTimeMillis());prefs.edit().commit();}
        for(String pair:System.getProperty("render.ints","").split(","))if(pair.contains("="))prefs.edit().putInt(pair.substring(0,pair.indexOf('=')),Integer.parseInt(pair.substring(pair.indexOf('=')+1))).commit();
        // A stand-in recording, so pages that draw the dictation key show it without the speech model (render.voice=1).
        if("1".equals(System.getProperty("render.voice"))){try{java.io.File f=VoiceDraft.file(app);f.getParentFile().mkdirs();new java.io.FileOutputStream(f).close();}catch(java.io.IOException e){throw new AssertionError(e);}}
        // Setup past its first two steps: Satz is the keyboard in use (render.ime=selected).
        if("selected".equals(System.getProperty("render.ime")))android.provider.Settings.Secure.putString(app.getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,app.getPackageName()+"/ink.satz.SatzIME");
        // String settings before the pages are drawn, "key=value" separated by "&&" (the symbol order holds a single "&"; "hintKeys=q1w2&&numpad=calc").
        for(String pair:System.getProperty("render.prefs","").split("&&")){int eq=pair.indexOf('=');if(eq>0)prefs.edit().putString(pair.substring(0,eq),pair.substring(eq+1)).commit();}
        idle();
        List<String> known=new ArrayList<>(Arrays.asList(ALL));known.addAll(Arrays.asList(PRACTICE));
        // A build variant's page (SATZ_VARIANT=<name>) and values for a settings file of its own: -Drender.store=<file>:on=true,form=1,list=a+b
        if(Variant.PAGE!=null)known.add(Variant.PAGE.name());
        String store=System.getProperty("render.store","");int colon=store.indexOf(':');
        for(String pair:colon<0?new String[0]:store.substring(colon+1).split(",")){
            int eq=pair.indexOf('=');if(eq<0)continue;
            String key=pair.substring(0,eq),value=pair.substring(eq+1);SharedPreferences.Editor edit=app.getSharedPreferences(store.substring(0,colon),0).edit();
            if(value.equals("true")||value.equals("false"))edit.putBoolean(key,value.equals("true"));else if(value.matches("\\d+"))edit.putInt(key,Integer.parseInt(value));
            else edit.putStringSet(key,new java.util.HashSet<>(Arrays.asList(value.split("\\+"))));
            edit.commit();
        }
        // Packages the render environment reports as installed: -Drender.installed=<package>=<label>+<package>=<label>
        for(String pair:System.getProperty("render.installed","").split("\\+")){
            int eq=pair.indexOf('=');if(eq<0)continue;
            android.content.pm.PackageInfo info=new android.content.pm.PackageInfo();info.packageName=pair.substring(0,eq);info.applicationInfo=new android.content.pm.ApplicationInfo();
            info.applicationInfo.packageName=info.packageName;info.applicationInfo.name=pair.substring(eq+1);info.applicationInfo.nonLocalizedLabel=info.applicationInfo.name;
            org.robolectric.Shadows.shadowOf(app.getPackageManager()).installPackage(info);
        }
        String[] pages=pagesArg.equals("all")?known.toArray(new String[0]):pagesArg.split(",");
        for(String page:pages)if(!known.contains(page))throw new IllegalArgumentException("unknown page \""+page+"\", use one of "+known);
        new File(outDir).mkdirs();
        for(String page:pages){
            if(Arrays.asList(PRACTICE).contains(page)){practice(prefs,page,filled,new File(outDir,state+"-"+page.toLowerCase(Locale.ROOT).replace(' ','-')+".png"));continue;}
            Bundle saved=new Bundle();saved.putString("page",page);
            // In front like on a phone: pages redraw for new data only while their window has the focus.
            ActivityController<Settings> c=Robolectric.buildActivity(Settings.class).create(saved).start().resume().visible().windowFocusChanged(true);
            idle();
            Settings a=c.get();
            // A search typed into the page's first text field (the word search of "Learned words"), to see a filtered list.
            String typed=System.getProperty("render.type");EditText field=typed==null?null:firstField(a.getWindow().getDecorView());
            if(field!=null){field.setText(typed);idle();a.getWindow().getDecorView().requestLayout();idle();}
            // Taps on labels, one after the other ("Layout" or "Personal dictionary>Add word"): each goes to the dialog that is open, else to the page.
            String taps=System.getProperty("render.tap");
            if(taps!=null)for(String label:taps.split(">")){
                android.app.Dialog open=dialog();View target=labelled(open!=null?open.getWindow().getDecorView():a.getWindow().getDecorView(),label);
                if(target==null)throw new IllegalArgumentException("nothing to tap for \""+label+"\" on "+page);
                while(!target.hasOnClickListeners()&&target.getParent() instanceof View)target=(View)target.getParent();
                target.performClick();idle();
            }
            String name=state+"-"+page.toLowerCase(Locale.ROOT).replace(' ','-')+(taps==null?"":"-"+taps.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+","-"));
            File f=new File(outDir,name+".png");
            shoot(a,dialog(),f);
            System.out.println("rendered "+f);
            android.app.Dialog left=dialog();if(left!=null)left.dismiss();
            c.pause().stop().destroy();idle();
        }
    }
    /** The sentence the practice shows, which with the fixture's slips and taps comes from the day's focus. */
    private static String shown(PracticeActivity page)throws Exception{java.lang.reflect.Field f=PracticeActivity.class.getDeclaredField("prompt");f.setAccessible(true);return (String)f.get(page);}
    /** Opens the practice at a fixed place of today's set: sentence 4 (filled) or 1 (empty), or after the tenth. */
    static void practice(SharedPreferences prefs,String page,boolean filled,File f)throws Exception{
        int index=page.equals("Practice done")?10:filled?3:0;
        prefs.edit().putLong("practiceDay",Vault.day()).putInt("practiceIndex",index).putInt("practiceLimit",10).commit();
        ActivityController<PracticeActivity> c=Robolectric.buildActivity(PracticeActivity.class).create().start().resume().visible().windowFocusChanged(true);
        idle();
        if(page.equals("Practice ready")){
            EditText input=edit(c.get().getWindow().getDecorView());input.requestFocus();input.setText(shown(c.get()));input.setSelection(input.length());idle();
        }
        if(page.equals("Practice typing")){
            EditText input=edit(c.get().getWindow().getDecorView());String[] words=shown(c.get()).split(" ");
            // Filled: two words right, the third with two letters swapped and finished. Empty: the second word half typed.
            String third=words[2].length()>3?words[2].substring(0,1)+words[2].charAt(2)+words[2].charAt(1)+words[2].substring(3):words[2]+"x";
            input.requestFocus();input.setText(filled?words[0]+" "+words[1]+" "+third+" ":words[0]+" "+words[1].substring(0,Math.max(1,words[1].length()/2)));input.setSelection(input.length());
            idle();
        }
        shoot(c.get(),null,f);System.out.println("rendered "+f);
        c.pause().stop().destroy();idle();
    }
    private static EditText edit(View v){
        if(v instanceof EditText)return (EditText)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){EditText e=edit(((ViewGroup)v).getChildAt(i));if(e!=null)return e;}
        return null;
    }
    static EditText firstField(View v){
        if(v instanceof EditText)return (EditText)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){EditText e=firstField(((ViewGroup)v).getChildAt(i));if(e!=null)return e;}
        return null;
    }
    static void idle(){
        for(int i=0;i<8;i++){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));try{Thread.sleep(40);}catch(InterruptedException e){}}
    }
    /** The dialog in front, if one is showing. */
    static android.app.Dialog dialog(){
        android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();return d!=null&&d.isShowing()?d:null;
    }
    /** First view with this label, found the way the emulator checks find it: a text that starts with it, or the same description. */
    static View labelled(View v,String label){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(label))return v;
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=labelled(((ViewGroup)v).getChildAt(i),label);if(found!=null)return found;}
        return null;
    }
    static void copy(Window window,Bitmap into)throws Exception{
        int[] result={-1};
        android.os.HandlerThread t=new android.os.HandlerThread("copy");t.start();
        PixelCopy.request(window,into,r->{synchronized(result){result[0]=r;result.notifyAll();}},new android.os.Handler(t.getLooper()));
        for(int i=0;i<200&&result[0]<0;i++){Shadows.shadowOf(Looper.getMainLooper()).idle();synchronized(result){if(result[0]<0)result.wait(25);}}
        t.quitSafely();
        if(result[0]!=PixelCopy.SUCCESS)throw new IllegalStateException("PixelCopy "+result[0]);
    }
    /**
     * The page cut to its content. With a dialog open, the picture is one screen high (render.screen dp, default 891): the page
     * darkened by the dialog's dim amount, and the dialog's own window placed by its gravity. The window manager's part
     * (dimming, placing) is rebuilt here, the dialog itself is drawn by the framework.
     */
    static void shoot(Activity a,android.app.Dialog dialog,File f)throws Exception{
        View decor=a.getWindow().getDecorView();
        int w=decor.getWidth(),h=decor.getHeight();
        ViewGroup content=a.findViewById(android.R.id.content);
        View root=content.getChildCount()>0?content.getChildAt(0):content;
        if(!(root instanceof ScrollView)&&root instanceof ViewGroup&&((ViewGroup)root).getChildCount()>0&&((ViewGroup)root).getChildAt(0) instanceof ScrollView)root=((ViewGroup)root).getChildAt(0);
        int bottom=h;
        if(root instanceof ScrollView&&((ScrollView)root).getChildCount()>0){
            ViewGroup body=(ViewGroup)((ScrollView)root).getChildAt(0);
            int last=0;for(int i=0;i<body.getChildCount();i++)last=Math.max(last,body.getChildAt(i).getBottom());
            bottom=Math.min(h,root.getPaddingTop()+last+body.getPaddingBottom()+root.getPaddingBottom());
        }
        float density=a.getResources().getDisplayMetrics().density;
        int min=Math.round(density*Integer.getInteger("render.min",760));
        Bitmap full=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        if("software".equals(System.getProperty("render.mode"))){Canvas cv=new Canvas(full);cv.drawColor(Color.BLACK);decor.draw(cv);}
        else copy(a.getWindow(),full);
        Bitmap cut;
        if(dialog==null)cut=Bitmap.createBitmap(full,0,0,w,Math.max(Math.min(h,min),bottom));
        else{
            int screen=Math.min(h,Math.round(density*Integer.getInteger("render.screen",891)));
            cut=Bitmap.createBitmap(full,0,0,w,screen).copy(Bitmap.Config.ARGB_8888,true);Canvas cv=new Canvas(cut);
            Window dw=dialog.getWindow();WindowManager.LayoutParams lp=dw.getAttributes();View dd=dw.getDecorView();
            if((lp.flags&WindowManager.LayoutParams.FLAG_DIM_BEHIND)!=0)cv.drawColor(Color.argb(Math.round(255*lp.dimAmount),0,0,0));
            int dwid=dd.getWidth(),dhei=Math.min(dd.getHeight(),screen);
            Bitmap own=Bitmap.createBitmap(Math.max(dd.getWidth(),1),Math.max(dd.getHeight(),1),Bitmap.Config.ARGB_8888);copy(dw,own);
            Rect place=new Rect();Gravity.apply(lp.gravity==0?Gravity.CENTER:lp.gravity,dwid,dhei,new Rect(0,0,w,screen),lp.x,lp.y,place);
            cv.drawBitmap(own,new Rect(0,0,dwid,dhei),place,null);
            System.out.println("dialog "+dwid+"x"+dd.getHeight()+" at "+place+" dim "+lp.dimAmount);
        }
        try(OutputStream o=new FileOutputStream(f)){cut.compress(Bitmap.CompressFormat.PNG,100,o);}
    }
}
