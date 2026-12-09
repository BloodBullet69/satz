package ink.satz;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import ink.satz.keyboard.R;
import java.util.*;
import java.util.regex.*;
import static ink.satz.Style.*;

/** Prompted local practice. Only confirmed single-edit pairs enter the encrypted store. */
public final class PracticeActivity extends Activity {
    /** English only shows every text in English (Lang). */
    private final Lang.Texts texts=new Lang.Texts();
    @Override public android.content.res.Resources getResources(){return texts.of(this,super.getResources());}
    private static final Pattern WORD=Pattern.compile("[\\p{L}]+");
    /** Sentences of the daily goal: one segment of the rail each. */
    private static final int DAILY=PracticeSet.DAILY;
    private static final class Draft {
        long day;int index;String text="";final Map<String,String> errors=new LinkedHashMap<>();
        /** The day's weak spots, fixed when the day starts; null until the Vault has loaded. */
        PracticeSet.Focus focus;
        /** Vault.focusGeneration when focus was read: a clear since then makes it stale (#298). */
        long focusFrom=-1;
    }
    /**
     * The day's focus for as long as the process lives, so closing and reopening practice keeps the day's sentences.
     * Touch histograms grow with every tap; after the process ends the focus is read anew and its keys may differ.
     * Clearing slips, touch data or learned words also reads it anew (#298).
     */
    private static PracticeSet.Focus dayFocus;private static long dayFocusDay=-1,dayFocusFrom=-1;
    private Draft draft;private int practiceLimit;private String prompt;private SharedPreferences prefs;
    private Kit ui;private LinearLayout body;private Kit.Sheet sheet;private Charts.StepRail rail;private EditText input;private TextView message,counter,check;private Vault vault;
    /** Whether the typed line matches the sentence, so the check button is the next step. */
    private boolean ready;
    private boolean capture(){return prefs.getBoolean("learn",true)&&!prefs.getBoolean("private",false);}
    private static java.lang.ref.WeakReference<PracticeActivity> activePractice=new java.lang.ref.WeakReference<>(null);
    private final Map<Integer,TouchSample> touches=new HashMap<>();
    private long touchGeneration;
    private final SharedPreferences.OnSharedPreferenceChangeListener touchSettings=(p,key)->{
        if("learn".equals(key)||"private".equals(key)||"touchPersonal".equals(key))touches.clear();
    };
    /** Picks the day's focus once the Vault has loaded, and shows it at once unless the writer is in the middle of a sentence. */
    private final Runnable vaultLoaded=()->{
        if(draft==null||draft.focus!=null||!vault.ready)return;
        refocus();
        // A sentence begun without the focus stays; later sentences come from the focused list (they may repeat one sentence).
        if(input!=null&&input.length()==0){draw();focus();}
    };
    private static final class TouchSample {
        final String profile,letter;final double shift;final int bin;
        TouchSample(String profile,String letter,double shift,int bin){this.profile=profile;this.letter=letter;this.shift=shift;this.bin=bin;}
    }
    static void recordTap(TouchTap tap,double dx,int step){
        PracticeActivity page=activePractice.get();
        if(page==null||page.input==null||!page.input.hasFocus()||!page.capture()||!page.prefs.getBoolean("touchPersonal",false))return;
        page.refreshTouchGeneration();
        Editable text=page.input.getText();
        int pos=text.length();
        if(pos>=page.prompt.length()||page.input.getSelectionStart()!=pos||page.input.getSelectionEnd()!=pos||
                page.touches.containsKey(pos)||!page.prompt.regionMatches(true,0,text.toString(),0,pos))return;
        String target=String.valueOf(Character.toLowerCase(page.prompt.charAt(pos)));
        double offset=dx;
        if(!target.equals(tap.physical)){
            if(!target.equals(tap.neighbor))return;
            offset-=step;
        }
        if(Math.abs(offset)<=.75)page.touches.put(pos,new TouchSample(tap.profile,target,offset,tap.binFor(target)));
    }
    private void refreshTouchGeneration(){
        long generation=vault.touchGeneration();
        if(touchGeneration!=generation){touchGeneration=generation;touches.clear();}
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=getSharedPreferences("preferences",MODE_PRIVATE);vault=Vault.get(this);
        prefs.registerOnSharedPreferenceChangeListener(touchSettings);vault.listeners.add(vaultLoaded);
        draft=(Draft)getLastNonConfigurationInstance();if(draft==null)draft=new Draft();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        startDay();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        if(input!=null)draft.text=input.getText().toString();return draft;
    }
    @Override public void onResume(){super.onResume();activePractice=new java.lang.ref.WeakReference<>(this);if(draft!=null&&draft.day!=Vault.day())startDay();else dropStaleFocus();}
    /**
     * The focus came from data that was cleared since, or learning is off now (#298): the next sentences come without it.
     * A sentence already begun stays as it is; the focus is read anew once the field is empty again (next sentence or reopen).
     */
    private void dropStaleFocus(){if(staleFocus()&&(input==null||input.length()==0)){refocus();draw();focus();}}
    private boolean staleFocus(){
        return draft!=null&&draft.focus!=null&&!draft.focus.targets.isEmpty()&&vault.ready&&(!capture()||draft.focusFrom!=vault.focusGeneration());
    }
    private void refocus(){draft.focus=focusFor(draft.day);draft.focusFrom=vault.focusGeneration();}
    @Override public void onPause(){if(activePractice.get()==this)activePractice.clear();touches.clear();super.onPause();}
    @Override public void onDestroy(){prefs.unregisterOnSharedPreferenceChangeListener(touchSettings);vault.listeners.remove(vaultLoaded);super.onDestroy();}
    /** Weak spots only while personal learning is on: practice then aims at what Satz learned, otherwise it stays mixed. */
    private PracticeSet.Focus focusFor(long day){
        boolean english=Lang.englishOnly(prefs);
        if(!capture())return PracticeSet.Focus.none(english);
        long from=vault.focusGeneration();
        if(dayFocusDay!=day||dayFocus.english!=english||dayFocusFrom!=from){dayFocus=vault.practiceFocus(day,english);dayFocusDay=day;dayFocusFrom=from;}
        return dayFocus;
    }
    private PracticeSet.Focus focus(boolean known){return draft.focus!=null&&draft.focus.english==Lang.englishOnly(prefs)?draft.focus:known?null:PracticeSet.Focus.none(Lang.englishOnly(prefs));}
    private void startDay(){
        long day=Vault.day();int index=prefs.getLong("practiceDay",-1)==day?prefs.getInt("practiceIndex",0):0;
        if(draft.day!=day||draft.index!=index){
            PracticeSet.Focus kept=draft.day==day?draft.focus:null;long keptFrom=draft.focusFrom;
            draft=new Draft();draft.day=day;draft.index=index;draft.focus=kept;draft.focusFrom=keptFrom;
        }
        // The focus stays as it was when the day's practice began, so the day's sentences do not change under the writer.
        if(draft.focus==null&&vault.ready)refocus();
        practiceLimit=prefs.getLong("practiceDay",-1)==day?Math.max(10,prefs.getInt("practiceLimit",10)):10;draw();
    }
    private void draw(){
        touches.clear();ready=false;
        ui=new Kit(this);body=ui.screen(this);body.setFocusableInTouchMode(true);
        ui.topBar(body,getString(R.string.home_practice),getString(R.string.home_back_description),this::finish,0,null,null);
        rail=ui.add(body,new Charts.StepRail(this,DAILY,draft.index),TITLE_TO_CONTENT);
        if(draft.index>=practiceLimit){
            input=null;sheet=null;message=null;counter=null;check=null;
            LinearLayout done=ui.heroCard(body);TextView title=ui.text(getString(R.string.practice_goal_done),Type.HERO_TITLE,ui.t.textPrimary);title.setAccessibilityHeading(true);done.addView(title);
            ui.paragraph(done,draft.index==10?getString(R.string.practice_done_ten):getString(R.string.practice_done_count,draft.index));
            ui.primaryButton(body,getString(R.string.practice_finish),this::finish);
            ui.tonalButton(body,getString(R.string.practice_more),()->{
                if(Vault.day()!=draft.day){startDay();return;}
                practiceLimit=draft.index+10;
                prefs.edit().putLong("practiceDay",draft.day).putInt("practiceLimit",practiceLimit).apply();
                draw();focus();
            });
            return;
        }
        counter=ui.add(body,ui.text("",Type.LABEL,ui.t.textSecondary),INLINE_GAP);
        focusLine();
        sheet=ui.sheet(body,getString(R.string.practice_hint));input=sheet.line;
        input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        // Still a one-line field for the keyboard (action key, no line breaks), but shown wrapped like the sentence above it.
        input.setHorizontallyScrolling(false);input.setMaxLines(Integer.MAX_VALUE);
        input.setPrivateImeOptions("ink.satz.practice");
        input.setImeOptions(EditorInfo.IME_ACTION_NEXT|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v,id,event)->{if(id!=EditorInfo.IME_ACTION_NEXT)return false;check();return true;});
        input.setText(draft.text);input.setSelection(input.length());
        message=ui.add(body,ui.text("",Type.BODY,ui.t.textSecondary),INLINE_GAP);message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        check=ui.tonalButton(body,getString(R.string.practice_check),this::check);
        ui.privacyFooter(body,getString(capture()?R.string.practice_note_learning:R.string.practice_note_off));
        show(false);
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence old,int start,int count,int after){
                if(count>0)inspect(old.toString(),true);
            }
            public void onTextChanged(CharSequence s,int start,int before,int count){
                if(count==1&&start+1==s.length()&&!Character.isLetter(s.charAt(start)))inspect(s.toString(),false);
            }
            public void afterTextChanged(Editable s){
                if(message!=null)proof(s);
            }
        });
    }
    /** Puts the current sentence on the sheet: counter, rail, the sentence itself and the proof of what is typed already. */
    private void show(boolean advanced){
        PracticeSet.Focus focus=focus(false);
        prompt=PracticeSet.prompt(draft.day,draft.index,focus);
        PracticeSet.Target aim=draft.index<DAILY?PracticeSet.aims(draft.day,focus).get(prompt):null;
        counter.setText(draft.index>=DAILY?getString(R.string.practice_extra,draft.index-DAILY+1):
            aim==null?getString(R.string.practice_step,draft.index+1,DAILY):getString(R.string.practice_step_aim,draft.index+1,DAILY,name(aim)));
        rail.set(draft.index,advanced);sheet.model(prompt);proof(input.getText());
    }
    /**
     * What today's practice aims at, from the writer's own data, or an honest note that the sentences are mixed.
     * Nothing while the Vault loads, and nothing extra with learning off (the footer says so).
     */
    private void focusLine(){
        PracticeSet.Focus focus=focus(true);
        if(focus==null||focus.isEmpty()&&!capture())return;
        if(focus.isEmpty()){ui.add(body,ui.text(getString(R.string.practice_focus_none),Type.LABEL,ui.t.textSecondary),STACK_TIGHT);return;}
        ViewGroup line=ui.add(body,ui.legend(INLINE_GAP),INLINE_GAP);
        line.addView(ui.text(getString(R.string.practice_focus),Type.LABEL,ui.t.textSecondary));
        List<String> names=new ArrayList<>();
        for(PracticeSet.Target target:focus.targets){String name=name(target);names.add(name);line.addView(ui.pill(name));}
        line.setFocusable(true);line.setContentDescription(getString(R.string.practice_focus)+": "+String.join(", ",names));
        for(int i=0;i<line.getChildCount();i++)line.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    /** A weak spot in words: "e for r" (e typed for r), "missing h", "extra m", "key ü". */
    private String name(PracticeSet.Target target){
        if(target.kind==PracticeSet.Target.Kind.KEY)return getString(R.string.practice_focus_key,target.pattern);
        int arrow=target.pattern.indexOf('>');String typed=target.pattern.substring(0,arrow),meant=target.pattern.substring(arrow+1);
        return typed.isEmpty()?getString(R.string.practice_focus_missing,meant):meant.isEmpty()?getString(R.string.practice_focus_extra,typed):
            getString(R.string.practice_focus_swap,typed,meant);
    }
    /** Lights what is typed correctly so far, marks the first word that differs and says how to go on. */
    private void proof(Editable s){
        Matcher typed=WORD.matcher(s),goal=WORD.matcher(prompt);int lit=0;
        while(typed.find()&&goal.find()){
            if(typed.group().equalsIgnoreCase(goal.group())){lit=goal.end();continue;}
            if(typed.end()==s.length()&&Predictor.norm(goal.group()).startsWith(Predictor.norm(typed.group()))){
                if(goal.group().regionMatches(true,0,typed.group(),0,typed.group().length()))lit=goal.start()+typed.group().length();
                break;
            }
            sheet.proof(lit,typed.start(),typed.end());arm(false);
            message.setTextColor(ui.t.textSecondary);message.setText(getString(R.string.practice_word_differs,typed.group(),goal.group()));return;
        }
        boolean complete=practiceWords(s.toString()).equals(practiceWords(prompt));
        sheet.proof(complete?prompt.length():lit,-1,-1);arm(complete);
        message.setTextColor(complete?ui.t.positiveText:ui.t.textSecondary);message.setText(complete?getString(R.string.practice_ready):"");
    }
    private void arm(boolean complete){if(ready!=complete){ready=complete;ui.arm(check,complete);}}
    private void say(String text){message.setTextColor(ui.t.textSecondary);message.setText(text);}
    private void focus(){
        if(input==null)return;
        input.requestFocus();input.post(()->{if(input!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input,InputMethodManager.SHOW_IMPLICIT);});
    }
    /** Moves on to the next sentence in place: the keyboard stays up and only the sheet changes. */
    private void advance(){
        touches.clear();input.setText("");draft.errors.clear();
        if(staleFocus()){refocus();draw();focus();return;}   // the next sentence without the cleared focus (#298)
        tick(check);show(true);
        if(!reducedMotion(this)){
            sheet.model.setAlpha(0);sheet.model.setTranslationY(dp(this,ENTER_OFFSET));
            sheet.model.animate().alpha(1).translationY(0).setDuration(MS_MEDIUM).setInterpolator(enter()).start();
        }
        focus();
    }
    private void inspect(String text,boolean includeLast){
        if(!capture()||text.length()>256)return;
        Matcher typed=WORD.matcher(text),goal=WORD.matcher(prompt);
        while(typed.find()&&goal.find()){
            if(!includeLast&&typed.end()==text.length())return;
            String wrong=Predictor.norm(typed.group()),right=Predictor.norm(goal.group());
            if(!wrong.equals(right)){
                if(typed.end()==text.length()&&right.startsWith(wrong))return;
                if(!PracticeSet.signature(wrong,right).isEmpty())draft.errors.put(wrong,right);
                return;
            }
        }
    }
    private void check(){
        if(Vault.day()!=draft.day){startDay();return;}
        String typed=input.getText().toString().trim();String target=prompt;
        if(!practiceWords(target).equals(practiceWords(typed))){
            inspect(typed,true);
            Matcher actual=WORD.matcher(input.getText()),expected=WORD.matcher(target);
            while(expected.find()){
                if(!actual.find()){say(getString(R.string.practice_continue_with,expected.group()));input.requestFocus();return;}
                if(actual.group().equalsIgnoreCase(expected.group()))continue;
                input.requestFocus();input.setSelection(actual.start(),actual.end());
                say(getString(R.string.practice_replace,expected.group()));return;
            }
            if(actual.find()){input.requestFocus();input.setSelection(actual.start(),input.length());}
            say(getString(R.string.practice_remove_extra));return;
        }
        if(capture()&&!vault.ready){say(getString(R.string.practice_storage));return;}
        if(capture())for(Map.Entry<String,String> pair:draft.errors.entrySet())vault.confirmExercise(pair.getKey(),pair.getValue(),draft.day,prompt.hashCode());
        if(capture()&&prefs.getBoolean("touchPersonal",false)){
            refreshTouchGeneration();
            Map<String,double[]> totals=new HashMap<>();
            for(TouchSample sample:touches.values()){
                double[] totalsForKey=totals.computeIfAbsent(sample.profile+"/"+sample.letter,k->new double[2]);
                totalsForKey[0]++;totalsForKey[1]+=sample.shift;
                if(sample.bin>=0)vault.recordTouchBin(sample.profile,sample.letter,sample.bin);
            }
            vault.confirmTouches(totals,prompt.hashCode());
        }
        draft.index++;draft.text="";draft.errors.clear();
        prefs.edit().putLong("practiceDay",draft.day).putInt("practiceIndex",draft.index).putInt("practiceLimit",practiceLimit).apply();
        vault.flush();if(draft.index>=practiceLimit)draw();else advance();
    }
    private static List<String> practiceWords(String text){
        ArrayList<String> words=new ArrayList<>();Matcher m=WORD.matcher(text);
        while(m.find())words.add(Predictor.norm(m.group()));return words;
    }
}

