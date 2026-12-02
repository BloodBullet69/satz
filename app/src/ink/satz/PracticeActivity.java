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
    private static final Pattern WORD=Pattern.compile("[\\p{L}]+");
    /** Sentences of the daily goal: one segment of the rail each. */
    private static final int DAILY=10;
    private static final class Draft {
        long day;int index;String text="";final Map<String,String> errors=new LinkedHashMap<>();
    }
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
        prefs.registerOnSharedPreferenceChangeListener(touchSettings);
        draft=(Draft)getLastNonConfigurationInstance();if(draft==null)draft=new Draft();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        startDay();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        if(input!=null)draft.text=input.getText().toString();return draft;
    }
    @Override public void onResume(){super.onResume();activePractice=new java.lang.ref.WeakReference<>(this);if(draft!=null&&draft.day!=Vault.day())startDay();}
    @Override public void onPause(){if(activePractice.get()==this)activePractice.clear();touches.clear();super.onPause();}
    @Override public void onDestroy(){prefs.unregisterOnSharedPreferenceChangeListener(touchSettings);super.onDestroy();}
    private void startDay(){
        long day=Vault.day();int index=prefs.getLong("practiceDay",-1)==day?prefs.getInt("practiceIndex",0):0;
        if(draft.day!=day||draft.index!=index){draft=new Draft();draft.day=day;draft.index=index;}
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
        prompt=PracticeSet.prompt(draft.day,draft.index);
        counter.setText(draft.index<DAILY?getString(R.string.practice_step,draft.index+1,DAILY):getString(R.string.practice_extra,draft.index-DAILY+1));
        rail.set(draft.index,advanced);sheet.model(prompt);proof(input.getText());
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
        touches.clear();input.setText("");draft.errors.clear();tick(check);show(true);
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

