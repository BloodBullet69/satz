package ink.satz;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings.Secure;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

public final class Settings extends Activity {
    /** English only shows every text in English (Lang). */
    private final Lang.Texts texts=new Lang.Texts();
    @Override public android.content.res.Resources getResources(){return texts.of(this,super.getResources());}
    private static final String SETUP="Setup";
    private int displayedStep;
    private final android.database.ContentObserver inputMethodChanged=new android.database.ContentObserver(new Handler(Looper.getMainLooper())){
        @Override public void onChange(boolean selfChange){if(page.equals(SETUP)||page.equals("Keyboard"))draw();}
    };
    private android.content.SharedPreferences prefs;private Vault vault;private LinearLayout body;private String page="Keyboard";
    private Kit ui;private Theme t;
    /** The page "Design" keeps its filter and try-out state while it is redrawn. */
    private DesignPage design;private AdvancedKeysPage advanced;private MilestonesPage milestones;private SwipeTrailPage swipeTrail;private StripPage stripPage;private MixPage mixPage;
    /** Pages below the current one, oldest first: Back returns to where the user came from, not always to the home. */
    private final ArrayList<String> trail=new ArrayList<>();
    /** The page on screen (null before the first draw), whether the next draw follows a Back, and where each page was scrolled to. */
    private String drawn;private boolean returning;private final Map<String,Integer> scrolled=new HashMap<>();
    /** When the page on screen began to enter and in which direction, so a rebuild during the entrance continues it. */
    private long enteredAt;private boolean enteredForward;
    private TextView learningState,wordsValue,correctionsValue,zeroCaption;
    private final Runnable changed=()->{
        if(isFinishing())return;
        if(page.equals("Prediction and learning"))refreshLearningSummary();
        else if(page.equals("Touch accuracy")||page.equals("Intelligence")||page.equals("Learning activity")||page.equals("Privacy")||page.equals("Milestones"))redrawInFront();
        else if(page.equals("Learned words"))wordsChanged();
        else if(page.equals("Learned corrections")||page.equals("Personal dictionary")||page.equals("Text shortcuts"))draw();
    };
    /** A newer snapshot of the engine's totals has arrived (Insights reads them off the main thread). */
    private final Runnable engineChanged=()->{if(!isFinishing()&&(page.equals("Intelligence")||page.equals("Milestones")))redrawInFront();};
    /** True when the store changed while this window was not in front: the page is drawn when the window returns. */
    private boolean stale;
    /**
     * Pages with whole visualisations are rebuilt only while this window is in front. Settings shares its process and
     * main thread with the keyboard: left open in the background, it must not rebuild a page for every word learned in
     * another app. What was missed is drawn when the window gets the focus back (onResume draws anyway).
     */
    private void redrawInFront(){if(hasWindowFocus())draw();else stale=true;}
    @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("preferences",MODE_PRIVATE);vault=Vault.get(this);design=new DesignPage(this,prefs,this::draw);advanced=new AdvancedKeysPage(this,prefs,this::draw);milestones=new MilestonesPage(this,prefs,this::draw);swipeTrail=new SwipeTrailPage(this,prefs,this::draw);stripPage=new StripPage(this,prefs,this::draw);mixPage=new MixPage(this,prefs,this::draw);design.mixPage=()->go(MixPage.PAGE);design.swipeTrailPage=()->go(SwipeTrailPage.PAGE);design.stripPage=()->go(StripPage.PAGE);design.charakter.milestones=()->go("Milestones");design.charakterPage=()->go("Charakter");shownNight=getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK;shownOrientation=getResources().getConfiguration().orientation;
        page=prefs.getBoolean("setupSeen",false)?"Keyboard":SETUP;
        // The profile chip of the autofill service opens its page; no other page can be opened from outside.
        // The dictation key opens its page when the speech model is missing.
        String asked=asked(getIntent());if(b==null&&asked!=null)page=asked;VoiceModel.recover(this);
        if(b!=null){page=b.getString("page",page);if(page.startsWith(NOTICE)&&notice(page)<0)page="About";ArrayList<String> saved=b.getStringArrayList("trail");if(saved!=null)trail.addAll(saved);}
        vault.listeners.add(changed);Insights.engineListeners.add(engineChanged);getWindow().setStatusBarColor(BLACK);getWindow().setNavigationBarColor(BLACK);}
    private final Runnable forgetVisibleDecision=()->{if(page.equals("Diagnostics"))draw();};
    @Override public void onStart(){
        super.onStart();CorrectionDiagnostics.onClear=forgetVisibleDecision;
        getContentResolver().registerContentObserver(Secure.getUriFor(Secure.DEFAULT_INPUT_METHOD),false,inputMethodChanged);
    }
    @Override public void onStop(){
        if(CorrectionDiagnostics.onClear==forgetVisibleDecision)CorrectionDiagnostics.onClear=null;
        getContentResolver().unregisterContentObserver(inputMethodChanged);super.onStop();
    }
    @Override public void onResume(){super.onResume();VoiceModel.changed=modelChanged;draw();offerNews();}
    /** After an update, the first opening of the app shows once what changed (WhatsNew), on the home page only and never over setup or another card. */
    private Kit.Ask news;
    private void offerNews(){
        if(!page.equals("Keyboard")||news!=null&&news.dialog.isShowing())return;
        java.util.List<WhatsNew.Version> pending=WhatsNew.pending(this,prefs);
        if(!pending.isEmpty())news=WhatsNew.show(ui,prefs,pending,()->go(WhatsNew.PAGE));
    }
    /** The only pages another part of Satz may open directly (after setup). */
    private String asked(Intent intent){
        String p=intent==null?null:intent.getStringExtra("page");
        return prefs.getBoolean("setupSeen",false)&&("Personal details".equals(p)||"Dictation".equals(p)||"Design".equals(p)||StripPage.PAGE.equals(p))?p:null;
    }
    /** Extra of an intent from the keyboard: Settings start over, at the start page or the asked one. */
    static final String FRESH="fresh";
    /** Satz was already open in the background: show the asked page, or the start page when the keyboard opened Settings,
     * instead of the last one; Back from there leads home. Setup is never left this way. */
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);String p=asked(intent);if(page.equals(SETUP)||p==null&&!intent.getBooleanExtra(FRESH,false))return;
        Kit.closeCards(this);design.back();mixPage.forget();trail.clear();touchDetailsOpen=false;page=p==null?"Keyboard":p;scrolled.remove(page);draw();
    }
    /** An import of the speech model advanced or finished. */
    private final Runnable modelChanged=()->{if(!isFinishing()&&(page.equals("Dictation")||page.equals("Keyboard")||page.equals(SETUP)))redrawInFront();};
    @Override public void onDestroy(){Kit.closeCards(this);closeNotice();vault.listeners.remove(changed);Insights.engineListeners.remove(engineChanged);vault.entries.changed=null;if(vault.memory.extraLoaded==extraLoaded)vault.memory.extraLoaded=null;Profile.get(this).changed=null;if(VoiceModel.changed==modelChanged)VoiceModel.changed=null;vault.flush();super.onDestroy();}
    @Override public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("page",page);b.putStringArrayList("trail",trail);}
    @Override public void onBackPressed(){if(page.equals("Design")&&design.back())return;if(page.equals(SETUP))finishSetup();else if(!page.equals("Keyboard"))back();else super.onBackPressed();}

    /** The Design page shows the design the keyboard shows, which can follow the system's dark mode, and lays out its
     * try-out row by the screen's shape; so it is drawn again when either changes. Other pages keep their state. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c){
        int night=c.uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK;boolean changed=night!=shownNight||c.orientation!=shownOrientation;
        super.onConfigurationChanged(c);shownNight=night;shownOrientation=c.orientation;
        if(changed&&page.equals("Design")){design.configured();draw();}
    }
    private int shownNight=-1,shownOrientation=-1;
    private void draw(){
        LearnPause.expire(prefs,System.currentTimeMillis());   // an hour of private input that ran out shows as over everywhere (#323)
        // A notice page never changes: coming back to it leaves it as it was read, with everything loaded so far.
        if(page.equals(drawn)&&page.startsWith(NOTICE)&&noticeText!=null)return;
        closeNotice();design.detach();if(!page.equals("Design"))design.trying=false;
        int secure=WindowManager.LayoutParams.FLAG_SECURE;
        if(page.equals("Diagnostics")||page.equals("Personal details"))getWindow().addFlags(secure);else getWindow().clearFlags(secure);
        learningState=null;wordsValue=null;correctionsValue=null;touchStatus=null;wordList=null;wordSearch=null;wordsBehind=false;stale=false;
        // A page redrawn in place keeps its scroll position and does not enter again; Back returns to where the parent was left.
        boolean same=page.equals(drawn),back=returning;returning=false;
        if(!same){wordQuery="";Arrays.fill(wordsShown,LIST_CAP);lastImport=null;}
        noticeText=null;
        long now=SystemClock.uptimeMillis();boolean continuing=same&&enteredForward&&now-enteredAt<Kit.ENTER_WINDOW;
        if(ui!=null&&ui.scroll!=null&&drawn!=null)scrolled.put(drawn,ui.scrollY());
        ui=new Kit(this);ui.entering=!same&&!back||continuing;t=ui.t;body=ui.screen(this);
        String heading=pageTitle();
        boolean sub=!page.equals("Keyboard")&&!page.equals(SETUP);
        boolean touch=page.equals("Touch accuracy");
        TextView title=ui.topBar(body,heading,getString(R.string.home_back_description),sub?this::back:null,0,null,null);
        ui.markTitle((View)title.getParent());
        if(page.equals(SETUP))setup();
        else if(page.equals("Keyboard"))home();
        else if(page.equals("Keys and appearance"))keysPage();
        else if(keysTheme(page))keysThemePage();
        else if(touch)touchPage();
        else if(page.equals("Prediction and learning"))predictionPage();
        else if(page.equals("Privacy"))privacyPage();
        else if(page.equals("Dictation"))voicePage();
        else if(page.equals("Toolbar"))toolbar();
        else if(page.equals("Design"))design.build(ui,body);
        else if(page.equals(AdvancedKeysPage.PAGE))advanced.build(ui,body);
        else if(page.equals("Milestones"))milestones.build(ui,body);
        else if(page.equals(SwipeTrailPage.PAGE))swipeTrail.build(ui,body);
        else if(page.equals(StripPage.PAGE))stripPage.build(ui,body);
        else if(page.equals(MixPage.PAGE))mixPage.build(ui,body);
        else if(Variant.PAGE!=null&&page.equals(Variant.PAGE.name()))Variant.PAGE.build(this,ui,body,this::draw);
        else if(page.equals("Charakter"))design.charakter.build(ui,body);
        else if(page.equals("About"))about();
        else if(page.equals(WhatsNew.PAGE))WhatsNew.page(ui,body);
        else if(page.startsWith(NOTICE))noticePage();
        else if(page.equals("Learned corrections"))practiceHistory();
        else if(page.equals("Intelligence"))intelligencePage();
        else if(page.equals("Learning activity"))activityPage();
        else if(page.equals("Diagnostics"))diagnosticsPage();
        else if(page.equals("Learned words"))wordsPage();
        else if(page.equals("Personal details"))profilePage();
        else ownList();
        if(same||back)ui.restoreScroll(scrolled.getOrDefault(page,0));
        if(!same){enteredAt=now;enteredForward=!back;ui.enter(body,!back,0);}
        else ui.enter(body,enteredForward,now-enteredAt);
        drawn=page;
    }
    /** Opens a page from the current one (or returns to the home, which empties the trail). */
    private void go(String name){
        if(name.equals(page)){draw();return;}
        touchDetailsOpen=false;
        if(name.equals("Keyboard")||name.equals(SETUP))trail.clear();else if(!page.equals(SETUP)){trail.remove(name);trail.add(page);}
        scrolled.remove(name);page=name;draw();
    }
    /** Back to the page this one was opened from; pages restored without a trail fall back to their natural parent. */
    private void back(){
        if(page.equals(MixPage.PAGE)&&mixPage.leave(ui,this::leaveBack))return;
        leaveBack();
    }
    private void leaveBack(){
        String target=trail.isEmpty()?parent():trail.remove(trail.size()-1);
        touchDetailsOpen=false;returning=true;page=target;draw();
    }
    /** Natural parent of a page, used when no trail is known (restored state, deep start). */
    private String parent(){
        switch(page){
        case "Learning activity":case "Diagnostics":return "Intelligence";
        case "Milestones":return "Charakter";
        case "Charakter":case SwipeTrailPage.PAGE:case StripPage.PAGE:case MixPage.PAGE:return "Design";
        case "Toolbar":case "Touch accuracy":case "Design":case AdvancedKeysPage.PAGE:case KEYS_LANGUAGE:case KEYS_SIZE:case KEYS_TYPING:case KEYS_FEEL:return "Keys and appearance";
        case "Learned words":case "Learned corrections":case "Personal dictionary":case "Text shortcuts":case "Personal details":return "Prediction and learning";
        case WhatsNew.PAGE:return "About";
        default:return page.startsWith(NOTICE)?"About":"Keyboard";
        }
    }
    private String pageTitle(){
        switch(page){
        case "Keyboard":return "Satz";
        case "Intelligence":return getString(R.string.home_intel);
        case "Learning activity":return getString(R.string.intel_activity);
        case "Diagnostics":return getString(R.string.diag_title);
        case SETUP:return getString(R.string.setup_title);
        case "Dictation":return getString(R.string.home_dictation);
        case "Keys and appearance":return getString(R.string.home_keys);
        case "Prediction and learning":return getString(R.string.home_prediction);
        case "Learned corrections":return getString(R.string.pred_corrections);
        case "Personal dictionary":return getString(R.string.pred_dictionary);
        case "Text shortcuts":return getString(R.string.pred_shortcuts);
        case "Learned words":return getString(R.string.pred_words);
        case "Personal details":return getString(R.string.profile_title);
        case "Privacy":return getString(R.string.home_privacy);
        case "About":return getString(R.string.home_about);
        case WhatsNew.PAGE:return getString(R.string.whatsnew_title);
        case "Touch accuracy":return getString(R.string.touch_title);
        case "Toolbar":return getString(R.string.toolbar_title);
        case "Design":return getString(R.string.design_title);
        case AdvancedKeysPage.PAGE:return getString(R.string.adv_title);
        case KEYS_LANGUAGE:return getString(R.string.keys_language_title);
        case KEYS_SIZE:return getString(R.string.keys_size_title);
        case KEYS_TYPING:return getString(R.string.keys_typing_title);
        case KEYS_FEEL:return getString(R.string.keys_feel_title);
        case "Milestones":return getString(R.string.milestones_title);
        case "Charakter":return getString(R.string.charakter_title);
        case SwipeTrailPage.PAGE:return getString(R.string.swipe_trail_title);
        case StripPage.PAGE:return getString(R.string.strip_title);
        case MixPage.PAGE:return getString(R.string.mix_title);
        default:if(Variant.PAGE!=null&&page.equals(Variant.PAGE.name()))return Variant.PAGE.title(this);
            int notice=notice(page);return notice<0?page:getResources().getStringArray(R.array.about_notices)[notice];
        }
    }
    /** Switch row bound to a boolean preference (same keys and defaults as before). */
    private Switch toggle(ViewGroup group,String name,String detail,String key,boolean fallback){
        return ui.switchRow(group,0,name,detail,prefs.getBoolean(key,fallback),on->{
            // Private input by hand, either way, ends a learning pause: on again it is on for good (review of #353, B1).
            if(key.equals("private")){LearnPause.forget(prefs);if(page.equals("Privacy"))getWindow().getDecorView().postDelayed(()->{if(page.equals("Privacy"))draw();},MS_SHORT);}
            prefs.edit().putBoolean(key,on).apply();
            if(key.equals("correctionDiagnostics")||key.equals("private")&&on||key.equals("learn")&&!on){
                CorrectionDiagnostics.clear();
                if(page.equals("Diagnostics"))draw();
            }
            if(key.equals("learn")||key.equals("private"))refreshLearningSummary();
            if(key.equals("touchPersonal"))refreshTouchStatus();
            // Parts of these pages depend on their switch (the personal details row, the empty state); rebuild in place once the switch has moved.
            String follows=key.equals("learn")?"Prediction and learning":key.equals("activityCounts")?"Learning activity":key.equals("swipe")?KEYS_TYPING:null;
            if(page.equals(follows))getWindow().getDecorView().postDelayed(()->{if(page.equals(follows))draw();},MS_SHORT);
        });
    }

    // ---- setup ---------------------------------------------------------------------------------

    /** Where setup stands: 1 enable, 2 choose (both read from Android), 3 languages, 4 design, 5 microphone. */
    private int setupStep(){
        int keyboard=keyboardStep();return keyboard<3?keyboard:!prefs.getBoolean(SETUP_LANGUAGES,false)?3:prefs.getBoolean(SETUP_DESIGN,false)?5:4;
    }
    /** Pref: the setup step "Choose languages" was passed with a choice. */
    private static final String SETUP_LANGUAGES="setupLanguages";
    /** Pref: the setup step "Choose a design" was passed, with a design or skipped. */
    private static final String SETUP_DESIGN="setupDesign";
    /** 1: Satz is not enabled in Android, 2: enabled but not the keyboard in use, 3: in use. */
    private int keyboardStep(){
        if(String.valueOf(Secure.getString(getContentResolver(),Secure.DEFAULT_INPUT_METHOD)).startsWith(getPackageName()+"/"))return 3;
        InputMethodManager im=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        for(InputMethodInfo i:im.getEnabledInputMethodList())if(getPackageName().equals(i.getPackageName()))return 2;
        return 1;
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused&&!isFinishing()&&(stale||SETUP.equals(page)&&displayedStep!=setupStep()))draw();
    }
    private void finishSetup(){prefs.edit().putBoolean("setupSeen",true).apply();go("Keyboard");}
    /** The design step is passed: the chosen design (or the default) stays, setup goes on with the microphone. */
    private void designDone(){prefs.edit().putBoolean(SETUP_DESIGN,true).apply();draw();}
    /** The typing languages (Lang). English only sets QWERTY and keeps the layout chosen before ("layoutBefore");
     *  going back to both languages brings that layout back, so QWERTZ and its umlaut keys return as they were. */
    private void languages(boolean english){
        boolean was=Lang.englishOnly(prefs);
        SharedPreferences.Editor e=prefs.edit().putString(Lang.PREF,english?Lang.ENGLISH:Lang.BOTH);
        if(english&&!was)e.putString("layoutBefore",prefs.getString("layout","QWERTZ")).putString("layout","QWERTY");
        if(!english&&prefs.contains("layoutBefore"))e.putString("layout",prefs.getString("layoutBefore","QWERTZ")).remove("layoutBefore");
        e.apply();
    }
    /** The languages step is passed with a choice; setup goes on with the design. */
    private void languagesDone(boolean english){languages(english);prefs.edit().putBoolean(SETUP_LANGUAGES,true).apply();draw();}
    /** Touch statistics of the keyboard profile with the most counted touches, or null. */
    private Insights.TouchStats portraitStats(){
        List<String> profiles=Insights.source.touchProfiles(this);return profiles.isEmpty()?null:Insights.source.touchStats(this,profiles.get(0));
    }
    /** The letter rows of the profile the statistics belong to, or of the layout chosen in the settings. */
    private Charts.Layout layoutOf(Insights.TouchStats stats){
        boolean german=stats==null?prefs.getString("layout","QWERTZ").equals("QWERTZ"):stats.profile.startsWith("DE");
        boolean dedicated=stats==null?german&&prefs.getBoolean("umlautKeys",false):stats.profile.startsWith("DE+");
        return Charts.Layout.of(german,dedicated);
    }
    private static int litKeys(Insights.TouchStats stats){
        int n=0;if(stats!=null)for(Insights.KeyStats k:stats.keys.values())if(k.n>=MIN_SAMPLES_PER_KEY)n++;return n;
    }
    /** Typing portrait with its honest line underneath: why it is still dark, or which keyboard and how many touches. */
    private void portrait(LinearLayout card,Insights.TouchStats stats){
        Charts.TypingPortrait chart=ui.add(card,new Charts.TypingPortrait(this,layoutOf(stats),stats,true,ui.entering),12);
        int lit=litKeys(stats);
        chart.setContentDescription(stats==null?getString(R.string.portrait_description_empty):getResources().getQuantityString(R.plurals.portrait_description,lit,Kit.number(stats.samples()),lit));
        String line=stats==null?getString(prefs.getBoolean("touchEverydayStats",true)?R.string.portrait_empty:R.string.portrait_off)
            :lit==0?getString(R.string.portrait_few,MIN_SAMPLES_PER_KEY):getString(R.string.portrait_caption,profileName(stats.profile),Kit.number(stats.samples()));
        TextView v=ui.text(line,Type.LABEL,t.textSecondary);if(lit==0)v.setGravity(Gravity.CENTER);ui.add(card,v,lit>0?8:4);
    }
    private void setup(){
        int step=setupStep();displayedStep=step;
        boolean granted=checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        // Without the speech model the last step offers it: download in the browser, choose the file here. Dictation stays optional.
        boolean voice=VoiceModel.available(this);
        if(VoiceModel.finished!=null){lastImport=VoiceModel.finished;VoiceModel.finished=null;}
        ui.subtitle(body,getString(R.string.setup_progress,step));
        // All steps stay visible: what is done, what is next, what follows. Only the current one explains itself and carries the buttons.
        LinearLayout card=ui.card(body);
        int[] titles={R.string.setup_enable,R.string.setup_choose,R.string.setup_languages,R.string.setup_design,R.string.setup_mic};
        int[] help={R.string.setup_enable_help,R.string.setup_choose_help,R.string.setup_languages_help,R.string.setup_design_help,!voice?R.string.setup_mic_model:granted?R.string.setup_mic_granted:R.string.setup_mic_help};
        boolean systemPermissions=step==5&&!granted&&prefs.getBoolean("micRequested",false)&&!shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO);
        int primary=step<3?titles[step-1]:step<5?0:granted||!voice?R.string.setup_finish:systemPermissions?R.string.setup_app_settings:R.string.setup_allow;
        for(int i=1;i<=titles.length;i++){
            String explain=i==5&&!voice?getString(help[i-1],Math.round(VoiceModel.DOWNLOAD/1e6)):getString(help[i-1]);
            LinearLayout slot=ui.step(card,i,i<step?Kit.STEP_DONE:i==step?Kit.STEP_NOW:Kit.STEP_LATER,getString(titles[i-1]),explain);
            if(i!=step)continue;
            if(step==5&&!voice){setupModel(slot);continue;}
            // Right after the import the step says what became of the downloaded file, deleted or left in Downloads (#510).
            if(step==5&&lastImport!=null&&(lastImport.result==VoiceModel.Result.READY_DELETED||lastImport.result==VoiceModel.Result.READY_KEPT))importOutcome(slot,lastImport);
            // The languages step: one tap on a language choice chooses it and goes on. The choice that fits the system's
            // language comes first as the main button (English only unless the phone is set to German).
            if(step==3){
                boolean german="de".equals(android.content.res.Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage());
                LinearLayout actions=ui.column();ui.add(slot,actions,FOOTER_TOP);
                ui.primaryButton(actions,getString(german?R.string.languages_both:R.string.languages_english),()->{if(step==setupStep())languagesDone(!german);else draw();});
                ui.tonalButton(actions,getString(german?R.string.languages_english:R.string.languages_both),()->{if(step==setupStep())languagesDone(german);else draw();});
                continue;
            }
            // The design step shows the designs themselves: a tap on a tile chooses, the button names the one that stays.
            // The picture and the row take the card's whole width under the step, and the buttons follow them there.
            TextView[] next=new TextView[1];
            if(step==4)design.picker(ui,card,()->next[0].setText(getString(R.string.setup_design_next,KeyboardTheme.shown(this,prefs).name(this))));
            LinearLayout actions=ui.column();ui.add(step==4?card:slot,actions,FOOTER_TOP);
            next[0]=ui.primaryButton(actions,step==4?getString(R.string.setup_design_next,KeyboardTheme.shown(this,prefs).name(this)):getString(primary),()->{
                if(step!=setupStep()){draw();return;}
                if(step==1)startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS));
                else if(step==2)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
                else if(step==4)designDone();
                else if(granted||!voice)finishSetup();
                else if(systemPermissions)startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));
                else startActivity(new Intent(this,MicrophonePermission.class));
            });
            // Skipping keeps the design as it is (the default unless one was tapped); it stands right under the button, in view with the designs.
            if(step==4)ui.textButton(actions,getString(R.string.setup_design_later),this::designDone);
        }
        if(step<3||step==5&&(!granted||!voice)){LinearLayout later=ui.column();ui.add(body,later,GRID_GAP);ui.textButton(later,getString(step==5?R.string.setup_typing:R.string.setup_later),this::finishSetup);}
        ui.privacyFooter(body,getString(R.string.home_footer));
    }

    // ---- home ----------------------------------------------------------------------------------

    private void home(){
        InputMethodManager im=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        int step=keyboardStep();boolean selected=step==3,enabled=step>=2;
        String status=getString(selected?R.string.home_active:enabled?R.string.home_enabled:R.string.home_disabled);
        String pickerAction=getString(selected?R.string.home_switch:R.string.setup_title);
        if(selected){
            // Nothing to decide: a slim line says the keyboard is in use, a tap opens Android's keyboard picker.
            LinearLayout strip=ui.statusStrip(body,t.positive,status,prefs.getString("layout","QWERTZ"),im::showInputMethodPicker);
            strip.setContentDescription(status+". "+pickerAction);
        }else{
            // The one thing to do first gets its own card and button.
            LinearLayout setup=ui.card(body);
            LinearLayout notice=ui.inlineNotice(setup,t.warning,status,getString(enabled?R.string.setup_choose_help:R.string.setup_enable_help));
            ((LinearLayout.LayoutParams)notice.getLayoutParams()).topMargin=0;
            LinearLayout actions=ui.column();ui.add(setup,actions,FOOTER_TOP);ui.primaryButton(actions,pickerAction,()->go(SETUP));
        }
        // The safety net of enableNeural keeps the context model off for this build: said once, quietly, here and never on
        // the keyboard (maintainer's wish of 2026-12-04). Intelligence keeps showing "Dictionary suggestions only" until an update.
        if(Predictor.pauseNoticeDue(this)){
            LinearLayout paused=ui.card(body);
            LinearLayout notice=ui.inlineNotice(paused,t.warning,getString(R.string.context_paused_title),getString(R.string.context_paused_body));
            ((LinearLayout.LayoutParams)notice.getLayoutParams()).topMargin=0;
            LinearLayout actions=ui.column();ui.add(paused,actions,GRID_GAP);ui.textButton(actions,getString(R.string.context_paused_ok),()->{Predictor.pauseNoticeSeen(this);draw();});
        }

        personalEngineCard();

        boolean mic=checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        LinearLayout quick=ui.grid(body);
        ui.featureTile(quick,R.drawable.ic_lucide_mic,t.dictation(),getString(R.string.home_dictation),getString(!VoiceModel.available(this)?R.string.home_model_missing:mic?R.string.home_mic_on:R.string.home_mic_off),()->go("Dictation"));
        ui.featureTile(quick,R.drawable.ic_lucide_graduation_cap,t.engine(),getString(R.string.home_practice),getString(R.string.home_practice_detail),()->startActivity(new Intent(this,PracticeActivity.class)));

        ui.sectionLabel(body,getString(R.string.home_typing));
        LinearLayout typing=ui.settingsGroup(body);
        ui.navRow(typing,R.drawable.ic_lucide_keyboard,getString(R.string.home_keys),getString(R.string.home_keys_detail),()->go("Keys and appearance"));
        ui.navRow(typing,R.drawable.ic_lucide_text_cursor_input,getString(R.string.home_prediction),getString(R.string.home_prediction_detail),()->go("Prediction and learning"));
        ui.sectionLabel(body,getString(R.string.home_app));
        LinearLayout app=ui.settingsGroup(body);
        ui.navRow(app,R.drawable.ic_lucide_shield_check,getString(R.string.home_privacy),getString(R.string.home_privacy_detail),()->go("Privacy"));
        // A build variant's page (Variant): only in a build that compiled it in.
        if(Variant.PAGE!=null)ui.navRow(app,Variant.PAGE.icon(),Variant.PAGE.title(this),Variant.PAGE.detail(this),()->go(Variant.PAGE.name()));
        ui.navRow(app,R.drawable.ic_lucide_info,getString(R.string.home_about),getString(R.string.home_about_detail),()->go("About"));
        // The design as a point of its own, at the end of home and without a picture (maintainer's wish of 2026-12-04);
        // the row names the design shown now, its page holds the previews and the Charakter page.
        LinearLayout look=ui.settingsGroup(body);
        ui.navRow(look,R.drawable.ic_lucide_palette,getString(R.string.design_title),KeyboardTheme.shown(this,prefs).name(this),()->go("Design"));
        ui.privacyFooter(body,getString(R.string.home_footer));
    }

    /** Learned words without their context rows, as the "Learned words" page lists them; null while the store is closed. */
    private Long learnedWords(){
        if(!vault.ready||vault.failed)return null;
        JSONArray learned=vault.list("learn");long w=0;for(int i=0;i<learned.length();i++){JSONObject o=learned.optJSONObject(i);if(o!=null&&o.optString("ctx").isEmpty())w++;}
        return w;
    }
    private Long learnedCorrections(){return vault.ready&&!vault.failed?Long.valueOf(vault.list("practice").length()):null;}
    private int learningText(){
        return !prefs.getBoolean("learn",true)?R.string.intel_learning_off:prefs.getBoolean("private",false)?R.string.intel_learning_paused:R.string.intel_learning_on;
    }
    private int learningColor(){return !prefs.getBoolean("learn",true)?t.textTertiary:prefs.getBoolean("private",false)?t.warning:t.positive;}

    /**
     * Home hero: the way into the Intelligence hub. It says whether Satz is learning and shows nothing Satz has collected;
     * the typing portrait and the counts stand on the hub only (maintainer's decision of 2026-12-01).
     */
    private void personalEngineCard(){
        LinearLayout hero=ui.clickableHero(body,()->go("Intelligence"));
        ui.cardHeader(hero,R.drawable.ic_lucide_brain,getString(R.string.intel_engine),getString(learningText()),learningColor(),ui.chevron());
        ui.caption(hero,getString(R.string.intel_subtitle));
        hero.setContentDescription(getString(R.string.intel_engine)+". "+getString(learningText())+". "+getString(R.string.intel_subtitle));
    }

    // ---- dictation -----------------------------------------------------------------------------

    /**
     * Dictation happens on the keyboard, so this page says whether it can start, lets one try it in a field of its own
     * and shows where to tap: the keyboard's own glyph stands beside the instruction. The three ways to record are rows,
     * what stays on the device a group. No waveform here: levels exist only while the keyboard records.
     */
    private void voicePage(){
        boolean allowed=checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean model=VoiceModel.available(this);VoiceModel.Job job=VoiceModel.running;
        if(VoiceModel.finished!=null){lastImport=VoiceModel.finished;VoiceModel.finished=null;}
        LinearLayout status=ui.card(body);
        if(!model){
            ui.cardHeader(status,R.drawable.ic_lucide_audio_lines,getString(R.string.voice_recognition),getString(job!=null?R.string.voice_model_importing:R.string.voice_model_missing),
                job!=null?t.warning:t.textTertiary,ui.statusWord(getString(R.string.voice_needs_model)));
            modelSteps(status,job);
        }else{
            ui.cardHeader(status,R.drawable.ic_lucide_audio_lines,getString(R.string.voice_recognition),getString(allowed?R.string.voice_mic_on:R.string.voice_mic_off),
                allowed?t.positive:t.warning,ui.statusWord(getString(allowed?R.string.voice_ready:R.string.voice_needs_mic)));
            if(lastImport!=null)importOutcome(status,lastImport);
        }
        if(model&&!allowed){
            boolean openPermissions=prefs.getBoolean("micRequested",false)&&!shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO);
            LinearLayout actions=ui.column();ui.add(status,actions,ROW_PAD_V);
            ui.primaryButton(actions,getString(openPermissions?R.string.setup_app_settings:R.string.setup_allow),()->{
                if(openPermissions)startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));
                else startActivity(new Intent(this,MicrophonePermission.class));
            });
        }

        if(model){
            LinearLayout tryIt=ui.card(body);
            tryIt.addView(ui.text(getString(R.string.voice_try),Type.SECTION_TITLE,t.textPrimary));
            // The key to look for, drawn as the keyboard draws it.
            KeyboardTheme.Look look=KeyboardTheme.current(this,prefs);
            LinearLayout where=ui.line();View key=voiceIcon(look);
            where.addView(key,new LinearLayout.LayoutParams(ui.d(ICON_TILE_HERO),ui.d(STRIP_H)));where.addView(ui.space(ICON_TO_TEXT));
            where.addView(ui.text(getString(R.string.voice_try_lead),Type.BODY,t.textSecondary),new LinearLayout.LayoutParams(0,-2,1));ui.add(tryIt,where,GRID_GAP);
            EditText field=ui.field(getString(R.string.voice_field_hint));field.setSaveEnabled(false);
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            field.setPrivateImeOptions("ink.satz.voicePreview");
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            field.setMinLines(2);field.setGravity(Gravity.TOP|Gravity.START);
            body.setFocusableInTouchMode(true);body.requestFocus();ui.add(tryIt,field,ROW_PAD_V);
            LinearLayout actions=ui.column();ui.add(tryIt,actions,GRID_GAP);
            ui.tonalButton(actions,getString(R.string.voice_clear),()->field.setText(""));
        }

        ui.sectionLabel(body,getString(R.string.voice_ways));
        LinearLayout ways=ui.settingsGroup(body);
        int[][] way={{R.string.voice_tap,R.string.voice_tap_detail},{R.string.voice_stop,R.string.voice_stop_detail},{R.string.voice_cancel,R.string.voice_cancel_detail}};
        for(int[] w:way)ui.row(ways,0,true,getString(w[0]),getString(w[1]),null,null);

        ui.sectionLabel(body,getString(R.string.voice_device));
        LinearLayout device=ui.settingsGroup(body);
        // The imported model can be removed; one inside the APK cannot, and a missing one is offered in the card above.
        boolean imported=!VoiceModel.bundled(this)&&VoiceModel.installed(this);long mb=Math.round(VoiceModel.bytes(this)/1e6);
        if(model)ui.statusRow(device,R.drawable.ic_lucide_cpu,"NVIDIA Parakeet",imported?getString(R.string.voice_model_size,mb):getString(R.string.voice_model_detail),getString(R.string.voice_local));
        ui.row(device,R.drawable.ic_lucide_rotate_ccw,true,getString(R.string.voice_recovery),getString(R.string.voice_recovery_detail),null,null);
        if(imported)ui.destructiveRow(device,getString(R.string.voice_model_remove),()->ui.confirm(getString(R.string.voice_model_remove_confirm),
            getString(R.string.voice_model_remove_detail,mb),getString(R.string.settings_remove),true,()->{
                if(!VoiceModel.remove(this))Toast.makeText(this,getString(R.string.voice_model_remove_busy),Toast.LENGTH_LONG).show();
                prefs.edit().remove("voiceModelLinkOpened").apply();lastImport=null;draw();
            },getString(android.R.string.cancel)));
        ui.privacyFooter(body,getString(R.string.voice_footer));
    }
    private static final int PICK_MODEL=41;
    /** The import shown on the dictation page until it is left: success under the header, failure above the steps. */
    private VoiceModel.Job lastImport;
    /**
     * Without the model: two real steps, download in the browser and choose the file. Satz itself never goes online;
     * once the link was opened the first step counts as done and choosing the file becomes the current one. While an
     * import runs, its progress is the share of the picked file actually read and checked.
     */
    private void modelSteps(LinearLayout card,VoiceModel.Job job){
        if(job!=null){importProgress(card,job);return;}
        if(lastImport!=null)importOutcome(card,lastImport);
        boolean opened=prefs.getBoolean("voiceModelLinkOpened",false);
        int download=(int)Math.round(VoiceModel.DOWNLOAD/1e6),size=(int)Math.round(VoiceModel.SIZE/1e6);
        LinearLayout first=ui.step(card,1,opened?Kit.STEP_DONE:Kit.STEP_NOW,getString(R.string.voice_model_step_download),getString(R.string.voice_model_step_download_detail,download));
        if(opened)ui.textButton(first,getString(R.string.voice_model_download_again),this::openModelDownload);
        else ui.primaryButton(first,getString(R.string.voice_model_download),this::openModelDownload);
        siteHint(first,VoiceModel.URL);
        LinearLayout second=ui.step(card,2,opened?Kit.STEP_NOW:Kit.STEP_LATER,getString(R.string.voice_model_step_pick),getString(R.string.voice_model_step_pick_detail));
        if(opened)ui.primaryButton(second,getString(R.string.voice_model_pick),this::pickModel);
        else ui.textButton(second,getString(R.string.voice_model_pick),this::pickModel);
    }
    /** While an import runs: the share of the picked file actually read and checked. */
    private void importProgress(LinearLayout card,VoiceModel.Job job){
        float f=job.fraction();
        // The bar keeps its own height: Kit.add would give it WRAP_CONTENT, and a bare View then fills the whole
        // card, drawn as one huge half-round bar (the glitch after picking the file, 0.8.0).
        LinearLayout.LayoutParams bar=new LinearLayout.LayoutParams(-1,ui.d(BAR_H));bar.topMargin=ui.d(ROW_PAD_V);card.addView(ui.scoreBar(f,t.accent),bar);
        ui.caption(card,getString(R.string.voice_model_progress,Math.round(f*100)));
    }
    /**
     * The last setup step without the speech model (maintainer, 15.12.2026): the same two moves as on the dictation page,
     * as buttons under the step, since the step itself is already numbered. First the download in the browser; once the link
     * was opened, choosing the file becomes the main button. While the import runs its progress stands here; once the model
     * is in, the step turns into the microphone step. Finishing without dictation stays below the card.
     */
    private void setupModel(LinearLayout slot){
        VoiceModel.Job job=VoiceModel.running;
        if(job!=null){importProgress(slot,job);return;}
        if(lastImport!=null)importOutcome(slot,lastImport);
        boolean opened=prefs.getBoolean("voiceModelLinkOpened",false);
        LinearLayout actions=ui.column();ui.add(slot,actions,FOOTER_TOP);
        if(opened){ui.primaryButton(actions,getString(R.string.voice_model_step_pick),this::pickModel);ui.textButton(actions,getString(R.string.voice_model_download_again),this::openModelDownload);siteHint(actions,VoiceModel.URL);}
        else{ui.primaryButton(actions,getString(R.string.setup_model_download),this::openModelDownload);siteHint(actions,VoiceModel.URL);ui.textButton(actions,getString(R.string.voice_model_step_pick),this::pickModel);}
    }
    private void importOutcome(LinearLayout card,VoiceModel.Job job){
        VoiceModel.Result r=job.result;
        if(r==VoiceModel.Result.READY_DELETED){ui.statusLine(card,t.positive,getString(R.string.voice_model_ready_deleted),false);return;}
        if(r==VoiceModel.Result.READY_KEPT){ui.statusLine(card,t.positive,getString(R.string.voice_model_ready_kept,job.name!=null?job.name:getString(R.string.voice_model_the_file)),false);return;}
        int title,detail;String arg=null;
        if(r==VoiceModel.Result.NO_SPACE){title=R.string.voice_model_no_space;detail=R.string.voice_model_no_space_detail;arg=String.valueOf(Math.round(VoiceModel.NEED/1e6));}
        else if(r==VoiceModel.Result.NOT_MODEL){title=R.string.voice_model_not_model;detail=R.string.voice_model_not_model_detail;}
        else if(r==VoiceModel.Result.DAMAGED){title=R.string.voice_model_damaged;detail=R.string.voice_model_damaged_detail;}
        else{title=R.string.voice_model_unreadable;detail=R.string.voice_model_unreadable_detail;}
        ui.inlineNotice(card,t.negative,getString(title),arg==null?getString(detail):getString(detail,Long.parseLong(arg)));
    }
    /**
     * Which site a button hands to the browser, said quietly under it (plan H1, maintainer 16.12.2026): taken from the very
     * address the button opens, so the hint can never name another site than the one that opens.
     */
    private void siteHint(LinearLayout parent,String url){
        String host=android.net.Uri.parse(url).getHost();
        // Centred like the label of the full-width button above it, which it belongs to.
        ui.caption(parent,getString(R.string.link_opens,host!=null?host:url)).setGravity(android.view.Gravity.CENTER_HORIZONTAL);
    }
    private void openModelDownload(){
        // Marked as opened only once a browser took the address: without one the step stays as it was (#576).
        try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(VoiceModel.URL)));prefs.edit().putBoolean("voiceModelLinkOpened",true).apply();}
        catch(ActivityNotFoundException e){Toast.makeText(this,getString(R.string.about_support_no_browser,VoiceModel.URL),Toast.LENGTH_LONG).show();}
        draw();
    }
    private void pickModel(){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"})
            // A hint only: pickers that do not know the Downloads root open where they like.
            .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,android.provider.DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents","downloads"));
        try{startActivityForResult(pick,PICK_MODEL);}
        catch(ActivityNotFoundException e){Toast.makeText(this,getString(R.string.voice_model_no_picker),Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_MODEL||result!=RESULT_OK||data==null||data.getData()==null)return;
        android.net.Uri uri=data.getData();
        // Held until the import ends (VoiceModel releases it), so the copy survives this window being closed.
        try{getContentResolver().takePersistableUriPermission(uri,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}
        catch(RuntimeException ignored){}
        lastImport=null;VoiceModel.begin(this,uri);draw();
    }

    // ---- keys ----------------------------------------------------------------------------------

    /** The name of an option without its measure ("Slight lift · 12 dp" → "Slight lift"), for a row too narrow for both. */
    private static String brief(String option){int cut=option.indexOf(" · ");return cut<0?option:option.substring(0,cut);}
    private static String option(int value,int[] values,String[] names,String fallback){
        for(int i=0;i<values.length;i++)if(values[i]==value)return names[i];return fallback;
    }
    // Keys and appearance in four themes (maintainer, 10.12.2026: the one long list had grown hard to scan). Each theme fills a group;
    // the page leads to one page per theme, so a new option joins its theme and the first page stays short.
    static final String KEYS_LANGUAGE="Keys: language",KEYS_SIZE="Keys: size",KEYS_TYPING="Keys: typing",KEYS_FEEL="Keys: feel";
    private static boolean keysTheme(String page){return page.equals(KEYS_LANGUAGE)||page.equals(KEYS_SIZE)||page.equals(KEYS_TYPING)||page.equals(KEYS_FEEL);}
    /** Split keys (Board.split) exist only on a wide large screen turned sideways; on one that never gets that wide the row would do nothing. */
    private boolean splitOffered(){android.content.res.Configuration screen=getResources().getConfiguration();return Board.large(this)&&Math.max(screen.screenWidthDp,screen.screenHeightDp)>=Board.WIDE_FROM;}
    private boolean swipeModel(){try(java.io.InputStream in=getAssets().open("swipe.onnx")){return true;}catch(java.io.IOException e){return false;}}
    private void keysPage(){
        boolean english=Lang.englishOnly(prefs);
        ui.subtitle(body,getString(english?R.string.keys_intro_english:R.string.keys_intro));
        ui.sectionLabel(body,getString(R.string.keys_section_keys));LinearLayout themes=ui.settingsGroup(body);
        // Each theme row names what its page holds here: English only hides layout and umlauts, a large screen the landscape height.
        boolean large=Board.large(this);
        ui.navRow(themes,R.drawable.ic_lucide_languages,getString(R.string.keys_language_title),getString(english?R.string.keys_language_detail_english:R.string.keys_language_detail),()->go(KEYS_LANGUAGE));
        ui.navRow(themes,R.drawable.ic_lucide_move,getString(R.string.keys_size_title),getString(splitOffered()?R.string.keys_size_detail_split:large?R.string.keys_size_detail_large:R.string.keys_size_detail),()->go(KEYS_SIZE));
        ui.navRow(themes,R.drawable.ic_lucide_waypoints,getString(R.string.keys_typing_title),getString(swipeModel()?R.string.keys_typing_detail:R.string.keys_typing_detail_plain),()->go(KEYS_TYPING));
        ui.navRow(themes,R.drawable.ic_lucide_vibrate,getString(R.string.keys_feel_title),getString(R.string.keys_feel_detail),()->go(KEYS_FEEL));
        ui.sectionLabel(body,getString(R.string.keys_section_look));
        LinearLayout look=ui.settingsGroup(body);
        // The keyboard's design and its accent have a page of their own; the row names the design the keyboard shows now.
        ui.navRow(look,R.drawable.ic_lucide_palette,getString(R.string.design_title),KeyboardTheme.shown(this,prefs).name(this),()->go("Design"));
        ui.navRow(look,R.drawable.ic_lucide_layers,getString(R.string.toolbar_title),getString(R.string.keys_toolbar_detail),()->go("Toolbar"));
        // Touch accuracy and the advanced assignment sit last; the status word says when a key was given another sign.
        ui.sectionLabel(body,getString(R.string.adv_section));
        LinearLayout advancedGroup=ui.settingsGroup(body);
        ui.navRow(advancedGroup,R.drawable.ic_lucide_fingerprint_pattern,getString(R.string.touch_title),getString(R.string.keys_touch_detail),()->go("Touch accuracy"));
        int changes=KeyCustom.of(prefs).changes(prefs.getString("layout","QWERTZ").equals("QWERTZ"));
        View advancedTrailing=changes==0?ui.chevron():ui.text(changes==1?getString(R.string.adv_status_one):getString(R.string.adv_status,changes),Type.DATA_SMALL,t.accent);
        ui.row(advancedGroup,R.drawable.ic_lucide_sliders_horizontal,false,getString(R.string.adv_title),getString(R.string.adv_row_detail),advancedTrailing,()->{advanced.reset();go(AdvancedKeysPage.PAGE);});
    }
    /** One theme of Keys and appearance on a page of its own. */
    private void keysThemePage(){
        boolean english=Lang.englishOnly(prefs);LinearLayout group=ui.settingsGroup(body);
        if(page.equals(KEYS_LANGUAGE))keysLanguageRows(group,english);
        else if(page.equals(KEYS_SIZE))keysSizeRows(group);
        else if(page.equals(KEYS_TYPING))keysTypingRows(group,english);
        else keysFeelRows(group);
    }
    private void keysLanguageRows(LinearLayout keys,boolean english){
        String languagesName=getString(R.string.languages_title);
        String[] languageNames={getString(R.string.languages_both),getString(R.string.languages_english)};
        ui.valueRow(keys,0,languagesName,languageNames[english?1:0],()->pick(languagesName,languageNames,english?1:0,i->{languages(i==1);draw();}));
        String layoutName=getString(R.string.keys_layout),holdAName=getString(R.string.keys_hold_a);
        if(!english)ui.valueRow(keys,0,layoutName,prefs.getString("layout","QWERTZ"),()->pick(layoutName,new String[]{"QWERTZ","QWERTY"},prefs.getString("layout","QWERTZ").equals("QWERTZ")?0:1,i->{prefs.edit().putString("layout",i==0?"QWERTZ":"QWERTY").apply();draw();}));
        toggle(keys,getString(R.string.keys_numbers),null,"numbers",true);
        // With English only the keyboard is always QWERTY and offers no umlauts (SatzIME.de, Board.character), so the layout, umlaut keys
        // and "hold a" rows are hidden; their stored choices do nothing there and stay for a return to both languages.
        if(!english)toggle(keys,getString(R.string.keys_umlauts),null,"umlautKeys",false);
        if(!english)ui.valueRow(keys,0,holdAName,prefs.getBoolean("aUmlaut",false)?"ä":"@",()->pick(holdAName,new String[]{"@","ä / Ä"},prefs.getBoolean("aUmlaut",false)?1:0,i->{prefs.edit().putBoolean("aUmlaut",i==1).apply();draw();}));
    }
    private void keysSizeRows(LinearLayout keys){
        String heightName=getString(R.string.keys_height);
        // Each list keeps the values of the earlier, shorter lists, so a stored choice stays as it was.
        int[] heights={36,40,46,50,54},landHeights={30,35,40,46};
        ui.valueRow(keys,0,heightName,prefs.getInt("height",46)+" dp",()->pick(heightName,getResources().getStringArray(R.array.keys_heights),index(prefs.getInt("height",46),heights),i->{prefs.edit().putInt("height",heights[i]).apply();draw();}));
        String landName=getString(R.string.keys_height_landscape);
        // A tablet or fold screen keeps the portrait height when turned (Board.height): the landscape row would change nothing there.
        if(!Board.large(this))ui.valueRow(keys,0,landName,prefs.getInt("heightLand",35)+" dp",()->pick(landName,getResources().getStringArray(R.array.keys_heights_landscape),index(prefs.getInt("heightLand",35),landHeights),i->{prefs.edit().putInt("heightLand",landHeights[i]).apply();draw();}));
        String liftName=getString(R.string.keys_lift);
        String[] lifts=getResources().getStringArray(R.array.keys_lifts);
        int[] liftValues={0,6,12,20,28};
        ui.valueRow(keys,0,liftName,brief(option(prefs.getInt("lift",0),liftValues,lifts,prefs.getInt("lift",0)+" dp")),()->pick(liftName,lifts,index(prefs.getInt("lift",0),liftValues),i->{prefs.edit().putInt("lift",liftValues[i]).apply();draw();}));
        if(splitOffered())toggle(keys,getString(R.string.keys_split),getString(R.string.keys_split_detail),Board.SPLIT,false);
    }
    private void keysTypingRows(LinearLayout keys,boolean english){
        // Swipe typing is a Beta and off until switched on; its trail (the maintainer's choice of 08.12.2026, forms and settings of 10.12.2026)
        // has a page of its own under Design; this row leads there too.
        // Offered only where the build carries the swipe model: without it the switch would do nothing.
        boolean swipeModel=swipeModel();
        if(swipeModel)toggle(keys,getString(R.string.keys_swipe),getString(english?R.string.keys_swipe_detail_english:R.string.keys_swipe_detail),"swipe",false); // with English only it reads English words alone (SwipeWords)
        if(swipeModel&&prefs.getBoolean("swipe",false))ui.valueRow(keys,0,getString(R.string.swipe_trail_title),SwipeTrailPage.chosen(this,prefs),()->go(SwipeTrailPage.PAGE));
        toggle(keys,getString(R.string.keys_capital),null,"capital",true);
        toggle(keys,getString(R.string.keys_hints),null,"hints",true);
        toggle(keys,getString(R.string.keys_calc_hold),getString(R.string.keys_calc_hold_detail),"calcHold",true);
        toggle(keys,getString(R.string.keys_preview),null,"keyPreview",false);
    }
    private void keysFeelRows(LinearLayout feel){
        toggle(feel,getString(R.string.keys_haptics),null,"haptic",true);
        String hapticName=getString(R.string.keys_haptic_style),holdName=getString(R.string.keys_hold);
        String[] haptics=getResources().getStringArray(R.array.keys_haptic_levels);
        ui.valueRow(feel,0,hapticName,haptics[SatzIME.hapticLevel(prefs)],()->pick(hapticName,haptics,SatzIME.hapticLevel(prefs),i->{prefs.edit().putInt("hapticLevel",i).apply();draw();}));
        int systemHold=ViewConfiguration.getLongPressTimeout();int[] holdValues={150,220,320,systemHold,650};
        String[] holds=getResources().getStringArray(R.array.keys_holds);
        ui.valueRow(feel,0,holdName,option(prefs.getInt("holdMs",systemHold),holdValues,holds,prefs.getInt("holdMs",systemHold)+" ms"),
            ()->pick(holdName,holds,index(prefs.getInt("holdMs",systemHold),holdValues),i->{prefs.edit().putInt("holdMs",holdValues[i]).apply();draw();}));
        // Finger travel per cursor step while Space is held and slid; 14 dp is the stride before this setting existed.
        String cursorName=getString(R.string.keys_cursor_speed);String[] cursorSpeeds=getResources().getStringArray(R.array.keys_cursor_speeds);int[] strides={24,18,14,10,7};
        ui.valueRow(feel,0,cursorName,option(prefs.getInt("cursorStride",14),strides,cursorSpeeds,cursorSpeeds[2]),()->pick(cursorName,cursorSpeeds,index(prefs.getInt("cursorStride",14),strides),i->{prefs.edit().putInt("cursorStride",strides[i]).apply();draw();}));
    }

    // ---- touch (pilot intelligence screen) -----------------------------------------------------

    /** Human label for a touch profile "DE+/46/1/9" (height "L35" or "T46" in landscape, SatzIME.profileHeight): layout · key height · orientation · ≈key width. */
    private String profileLabel(String profile){
        String[] p=profile.split("/");if(p.length<4)return profile;
        String layout=p[0].startsWith("DE")?(p[0].endsWith("+")?"QWERTZ + ÄÖÜ":"QWERTZ"):"QWERTY";
        String orientation=getString("2".equals(p[2])?R.string.touch_landscape:R.string.touch_portrait);
        int width;try{width=Integer.parseInt(p[3])*4;}catch(NumberFormatException e){width=0;}
        return layout+" · "+(p[1].startsWith("L")||p[1].startsWith("T")||p[1].startsWith("S")?p[1].substring(1):p[1])+"\u00A0dp · "+orientation+(p[1].startsWith("S")?" · "+getString(R.string.touch_split):"")+(width>0?" · ≈"+width+"\u00A0dp":"");
    }
    /** Short name of a touch profile for captions: layout and orientation ("QWERTZ, Hochformat"). */
    private String profileName(String profile){
        String[] p=profile.split("/");if(p.length<4)return profile;
        return (p[0].startsWith("DE")?(p[0].endsWith("+")?"QWERTZ + ÄÖÜ":"QWERTZ"):"QWERTY")+", "+getString("2".equals(p[2])?R.string.touch_landscape:R.string.touch_portrait);
    }
    private String percent(double v){long p=Math.round(v*100);return p==0?"0\u00A0%":String.format(Lang.locale(this),"%+d\u00A0%%",p);}
    private boolean touchDetailsOpen;private String touchFocus;private TextView touchStatus;private int touchKeyCount,touchApplied;
    /** Header status of the touch map; follows the "touchPersonal" switch without rebuilding the page. */
    private void refreshTouchStatus(){
        if(touchStatus==null)return;boolean personal=prefs.getBoolean("touchPersonal",false);
        String state=!vault.ready?getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening)
            :touchKeyCount==0?getString(personal?R.string.touch_status_waiting:R.string.touch_status_disabled):!personal?getString(R.string.touch_status_off)
            :touchApplied>0?getString(R.string.touch_status_applied,touchApplied):getString(R.string.touch_status_calibrating);
        Kit.setStatus(touchStatus,state,touchKeyCount==0||!personal?t.textTertiary:touchApplied>0?t.positive:t.warning);
    }
    private void touchPage(){
        ui.subtitle(body,getString(R.string.touch_subtitle));
        boolean personal=prefs.getBoolean("touchPersonal",false);
        List<Vault.TouchKey> all=vault.touchKeys();
        // The profile with the most calibrated taps is the one shown on the map.
        Map<String,List<Vault.TouchKey>> byProfile=new TreeMap<>();Map<String,Integer> taps=new HashMap<>();
        for(Vault.TouchKey k:all){byProfile.computeIfAbsent(k.profile,x->new ArrayList<>()).add(k);taps.merge(k.profile,k.count,Integer::sum);}
        String shown=null;for(String p:byProfile.keySet())if(shown==null||taps.get(p)>taps.get(shown))shown=p;
        List<Vault.TouchKey> keys=shown==null?new ArrayList<>():byProfile.get(shown);
        int applied=0;double appliedSum=0;for(Vault.TouchKey k:keys)if(k.bias!=0){applied++;appliedSum+=k.bias;}
        boolean german=shown==null?prefs.getString("layout","QWERTZ").equals("QWERTZ"):shown.startsWith("DE");
        boolean dedicated=shown==null?german&&prefs.getBoolean("umlautKeys",false):shown.startsWith("DE+");
        Charts.Layout layout=Charts.Layout.of(german,dedicated);

        // Everyday touch distribution first: it is on by default and holds by far the most taps. Empty until recorded.
        Insights.TouchStats stats=shown==null?null:Insights.source.touchStats(this,shown);
        if(stats==null){List<String> profiles=Insights.source.touchProfiles(this);if(!profiles.isEmpty()){stats=Insights.source.touchStats(this,profiles.get(0));}}
        Charts.Layout heatLayout=stats==null?layout:Charts.Layout.of(stats.profile.startsWith("DE"),stats.profile.startsWith("DE+"));
        LinearLayout heat=ui.card(body);
        LinearLayout heatHead=ui.line();heatHead.addView(ui.text(getString(R.string.touch_heatmap),Type.SECTION_TITLE,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
        // "Adaptive" only while the touch decoder really scores taps around these learned centres.
        if(stats!=null&&touchAdaptive(stats.profile))heatHead.addView(ui.statusWord(getString(R.string.touch_adaptive)));
        heat.addView(heatHead);
        Charts.TouchHeatmap heatmap=ui.add(heat,new Charts.TouchHeatmap(this,heatLayout,stats),20);
        if(stats==null)ui.emptyState(heat,0,null,getString(R.string.touch_heatmap_empty));
        else{
            ui.divider(heat,14);
            heat.addView(ui.text(getString(R.string.touch_heatmap_caption_a),Type.LABEL,t.textSecondary));
            ui.add(heat,ui.text(profileLabel(stats.profile)+" · n\u00A0=\u00A0"+String.format(Lang.locale(this),"%,d",stats.samples()),Type.DATA_SMALL,t.textTertiary),4);
            LinearLayout foot=ui.line();foot.addView(ui.space(0),new LinearLayout.LayoutParams(0,1,1));
            for(int i=1;i<=5;i++){Charts.LegendDot dotView=new Charts.LegendDot(this,t.heatGlow,false);dotView.setAlpha(.2f*i);foot.addView(dotView);foot.addView(ui.space(2));}
            foot.addView(ui.space(4));foot.addView(ui.text(getString(R.string.touch_density),Type.LABEL,t.textSecondary));ui.add(heat,foot,8);
        }

        // Single-key analysis: the most-sampled key first; tapping another glowing key on the heatmap refocuses it in place.
        String focusKey=null;
        if(stats!=null)for(Map.Entry<String,Insights.KeyStats> e:stats.keys.entrySet())if(heatmap.shows(e.getKey())&&(focusKey==null||e.getValue().n>stats.keys.get(focusKey).n))focusKey=e.getKey();
        if(heatmap.shows(touchFocus))focusKey=touchFocus;
        LinearLayout focusPanel=ui.add(body,ui.column(),GRID_GAP);
        final Insights.TouchStats heatStats=stats;final Charts.Layout analysisLayout=heatLayout;
        keyAnalysis(focusPanel,analysisLayout,heatStats,focusKey);
        if(focusKey!=null){
            // DESIGN-TODO: key selection is touch-only; TalkBack keeps the most-sampled key until the heatmap exposes virtual key nodes.
            heatmap.select(focusKey);
            heatmap.setKeyListener(letter->{touchFocus=letter;focusPanel.removeAllViews();keyAnalysis(focusPanel,analysisLayout,heatStats,letter);});
            ui.add(heat,ui.text(getString(R.string.touch_heatmap_select),Type.LABEL,t.textTertiary),8);
        }


        // Calibration from the daily practice: optional and experimental, so it follows the everyday picture.
        ui.sectionLabel(body,getString(R.string.touch_section_practice));
        LinearLayout map=ui.card(body);
        touchKeyCount=keys.size();touchApplied=applied;
        touchStatus=ui.cardHeader(map,0,getString(R.string.touch_pattern),"",t.textTertiary,null);refreshTouchStatus();
        if(keys.isEmpty()){
            // Nothing calibrated: say how it starts, without an empty keyboard and two empty tiles.
            ui.paragraph(map,getString(R.string.touch_empty_body));
        }else{
            ui.add(map,new Charts.KeyOffsetMap(this,layout,keys),20);
            ui.divider(map,14);
            map.addView(ui.text(getString(R.string.touch_caption_a,(int)Charts.KeyOffsetMap.ENLARGE),Type.LABEL,t.textSecondary));
            ui.add(map,ui.text(profileLabel(shown)+" · n\u00A0=\u00A0"+String.format(Lang.locale(this),"%,d",taps.get(shown)),Type.DATA_SMALL,t.textTertiary),4);
            ViewGroup keyLine=ui.legend(16);
            keyLine.addView(legendItem(new Charts.LegendDot(this,t.positive,false),getString(R.string.touch_legend_applied)));
            keyLine.addView(legendItem(new Charts.LegendDot(this,t.textTertiary,false),getString(R.string.touch_legend_calibrating)));
            ui.add(map,keyLine,10);
            LinearLayout sampleLine=ui.line();
            for(int step:Charts.KeyOffsetMap.SAMPLE_STEPS){sampleLine.addView(new Charts.Swatch(this,Charts.KeyOffsetMap.fillFor(t,step)));sampleLine.addView(ui.space(3));}
            sampleLine.addView(ui.space(5));sampleLine.addView(ui.text(getString(R.string.touch_samples_legend),Type.LABEL,t.textSecondary));
            ui.add(map,sampleLine,8);
        }


        if(!keys.isEmpty()){
            LinearLayout grid=ui.grid(body);
            ui.statTile(grid,R.drawable.ic_lucide_move,t.accent,applied+" / "+layout.letters(),getString(R.string.touch_keys_label),true,false);
            int total=0;for(Vault.TouchKey k:keys)total+=k.count;
            ui.statTile(grid,R.drawable.ic_lucide_crosshair,t.accent,Kit.number(total),getString(R.string.touch_taps_label),true,false);
        }

        // Derived statement only with enough evidence: at least 5 applied keys and a mean offset of 3 % or more.
        if(applied>=5&&Math.abs(appliedSum/applied)>=.03){
            double mean=appliedSum/applied;
            ui.insightCard(body,getString(R.string.touch_insight_label),getString(mean>0?R.string.touch_insight_right:R.string.touch_insight_left),
                getString(R.string.touch_insight_body,applied,percent(mean)));
        }

        ui.sectionLabel(body,getString(R.string.touch_section_options));
        LinearLayout options=ui.settingsGroup(body);
        toggle(options,getString(R.string.touch_everyday),getString(R.string.touch_everyday_detail),"touchEverydayStats",true);
        toggle(options,getString(R.string.touch_context),getString(R.string.touch_context_detail),"touchContext",false);
        toggle(options,getString(R.string.touch_personal),getString(R.string.touch_personal_detail),"touchPersonal",false);
        ui.bareRow(options,R.drawable.ic_lucide_graduation_cap,getString(R.string.home_practice),null,()->startActivity(new Intent(this,PracticeActivity.class)));

        if(!all.isEmpty()){
            LinearLayout toggleGroup=ui.settingsGroup(body);
            ImageView chevron=ui.chevron();chevron.setRotation(touchDetailsOpen?270:90);
            LinearLayout trailing=ui.line();trailing.addView(ui.statusWord(String.valueOf(all.size())));trailing.addView(ui.space(4));trailing.addView(chevron);
            ui.row(toggleGroup,R.drawable.ic_lucide_sliders_horizontal,true,getString(R.string.touch_details),getString(R.string.touch_profile_hint),trailing,()->{touchDetailsOpen=!touchDetailsOpen;draw();});
            if(touchDetailsOpen){
            LinearLayout details=ui.card(body);
            for(Map.Entry<String,List<Vault.TouchKey>> e:byProfile.entrySet()){
                TextView head=ui.text(profileLabel(e.getKey()),Type.SECTION_TITLE,t.textPrimary);ui.add(details,head,TITLE_TO_CONTENT);
                List<Vault.TouchKey> sorted=new ArrayList<>(e.getValue());sorted.sort((a,b)->a.letter.compareTo(b.letter));
                for(Vault.TouchKey k:sorted)ui.factRow(details,k.letter.toUpperCase(Locale.GERMAN)+"   ·   "+getResources().getQuantityString(R.plurals.practice_sentences,k.prompts,k.prompts)+"   ·   "+getResources().getQuantityString(R.plurals.touch_taps,k.count,k.count),k.bias==0?"—":percent(k.bias));
            }
            }
        }
        if(!all.isEmpty()||stats!=null){
            LinearLayout actions=ui.column();ui.add(body,actions,FOOTER_TOP);
            ui.destructiveButton(actions,getString(R.string.touch_reset),()->ui.confirm(getString(R.string.touch_reset_confirm),null,getString(R.string.touch_erase),true,()->{vault.clear("touch");draw();},getString(android.R.string.cancel)));
        }
        ui.privacyFooter(body,getString(R.string.touch_footer));
    }

    /** One legend entry: its mark, then its label. */
    private LinearLayout legendItem(View mark,String label){
        LinearLayout item=ui.line();item.addView(mark);item.addView(ui.space(6));item.addView(ui.text(label,Type.LABEL,t.textSecondary));return item;
    }

    /** Fills panel with the single-key analysis card for letter and, with data, its offset and sample tiles. */
    private void keyAnalysis(LinearLayout panel,Charts.Layout layout,Insights.TouchStats stats,String letter){
        Insights.KeyStats focus=stats==null||letter==null?null:stats.keys.get(letter);
        LinearLayout analysis=ui.card(panel);
        analysis.addView(ui.text(getString(R.string.touch_analysis),Type.LABEL,t.textSecondary));
        ui.add(analysis,new Charts.KeyAnalysis(this,neighbours(layout,focus==null?"h":letter),focus),14);
        if(focus==null){ui.emptyState(analysis,0,null,getString(R.string.touch_analysis_empty));return;}
        ui.divider(analysis,12);LinearLayout leg=ui.line();
        leg.addView(new Charts.LegendDot(this,t.keyCenter,true));leg.addView(ui.space(6));leg.addView(ui.text(getString(R.string.touch_key_center),Type.LABEL,t.textSecondary));
        leg.addView(ui.space(0),new LinearLayout.LayoutParams(0,1,1));
        leg.addView(new Charts.LegendDot(this,t.positive,false));leg.addView(ui.space(6));leg.addView(ui.text(getString(R.string.touch_learned_center),Type.LABEL,t.textSecondary));
        analysis.addView(leg);
        String key=letter.toUpperCase(Locale.GERMAN);LinearLayout offsets=ui.grid(panel);
        ui.statTile(offsets,R.drawable.ic_lucide_crosshair,t.accent,percent(focus.meanX),getString(R.string.touch_h_offset)+" · "+key,true,false);
        ui.statTile(offsets,R.drawable.ic_lucide_database,t.accent,String.format(Lang.locale(this),"%,d",focus.n),getString(R.string.touch_samples_legend)+" · "+key,true,false);
    }

    /** The key and its left/right neighbours in the same row (edges repeat the inner neighbour side). */
    /** The key with its left and right neighbours in the same row ("" at a row edge). Focus is always in the middle. */
    private static String[] neighbours(Charts.Layout layout,String letter){
        for(String row:layout.rows){int i=row.indexOf(letter);if(i<0)continue;
            return new String[]{i>0?String.valueOf(row.charAt(i-1)):"",letter,i<row.length()-1?String.valueOf(row.charAt(i+1)):""};}
        return new String[]{"g","h","j"};
    }

    // ---- intelligence hub (Ref. 05) ------------------------------------------------------------

    // True only while the touch decoder really scores taps around learned key centres of this keyboard.
    private boolean touchAdaptive(String profile){
        return prefs.getBoolean("touchEverydayStats",true)&&prefs.getBoolean("learn",true)&&vault.touchModel(profile)!=null;
    }
    private String moduleDetail(Insights.Module module,int fallback){
        return module.detail==null?getString(fallback):module.detail;
    }
    private void intelligencePage(){
        ui.subtitle(body,getString(R.string.intel_subtitle));
        // Hero: the engine's image is the user's own typing portrait, not a diagram.
        LinearLayout hero=ui.heroCard(body);
        ui.visualHeader(hero,getString(R.string.intel_engine),getString(learningText()),learningColor(),false,false);
        portrait(hero,portraitStats());

        Insights.EngineStats engine=Insights.source.engine(this);
        memoryCard(engine);
        effectCard(engine);

        // The four modules with their real state; each row opens the page where the module is set.
        List<Insights.Module> modules=Insights.modules(this);
        boolean touchTuned=prefs.getBoolean("touchPersonal",false)||prefs.getBoolean("touchContext",false),touchOn=touchTuned||prefs.getBoolean("touchEverydayStats",true);
        // Everyday learning alone reads "Adaptive" only once a key model exists; until then it is still learning.
        List<String> touchProfiles=Insights.source.touchProfiles(this);
        int touchState=!touchOn?R.string.feature_off:touchTuned||!touchProfiles.isEmpty()&&touchAdaptive(touchProfiles.get(0))?R.string.feature_on_adaptive:R.string.feature_on_learning;
        boolean correct=prefs.getBoolean("autocorrect",true);
        ui.sectionLabel(body,getString(R.string.intel_modules));
        LinearLayout list=ui.settingsGroup(body);
        module(list,R.drawable.ic_lucide_fingerprint_pattern,t.engine(),R.string.feature_touch,modules.get(0),touchState,"Touch accuracy");
        module(list,R.drawable.ic_lucide_spell_check,t.correction(),R.string.feature_correction,modules.get(1),correct?R.string.feature_correction_on:R.string.feature_off,"Diagnostics");
        module(list,R.drawable.ic_lucide_text_cursor_input,t.prediction(),R.string.feature_prediction,modules.get(2),R.string.feature_prediction_detail,"Prediction and learning");
        module(list,R.drawable.ic_lucide_mic,t.dictation(),R.string.feature_dictation,modules.get(3),R.string.feature_dictation_detail,"Dictation");

        LinearLayout more=ui.settingsGroup(body);
        ui.bareRow(more,R.drawable.ic_lucide_calendar_days,getString(R.string.intel_activity),getString(R.string.intel_activity_detail),()->go("Learning activity"));
        ui.bareRow(more,R.drawable.ic_lucide_database,getString(R.string.intel_data),getString(R.string.intel_data_detail),()->go("Privacy"));
        ui.privacyFooter(body,getString(R.string.intel_footer));
    }
    /** One module row: icon in the module's hue while it works, tertiary when off, its honest state as the second line. */
    private void module(LinearLayout group,int icon,int hue,int name,Insights.Module module,int fallback,String target){
        LinearLayout row=ui.bareRow(group,icon,getString(name),moduleDetail(module,fallback),()->go(target));
        ui.tintLead(row,module.state==Insights.ModuleState.OFF?t.textTertiary:hue);
    }
    /** What the counting memory holds: the number of words counted, large, then distinct words and pairs, then the lists the user can edit. */
    private void memoryCard(Insights.EngineStats engine){
        LinearLayout memory=ui.card(body);
        ui.visualHeader(memory,getString(R.string.memory_title),null,0,false,false);
        if(engine==null||engine.failed)ui.paragraph(memory,getString(engine!=null||vault.failed?R.string.storage_unavailable:R.string.storage_opening));
        else if(engine.observations==0)ui.paragraph(memory,getString(R.string.memory_empty));
        else{
            TextView counted=ui.text("",Type.METRIC_HERO,t.textPrimary);ui.count(counted,engine.observations);ui.add(memory,counted,14);
            ui.add(memory,ui.text(getString(R.string.memory_counted),Type.LABEL,t.textSecondary),4);
            LinearLayout parts=ui.metricRow(memory);
            ui.miniCount(parts,(long)engine.words,getString(R.string.memory_words));ui.miniCount(parts,(long)engine.pairs,getString(R.string.memory_pairs));
        }
        ui.divider(memory,ROW_PAD_V);
        Long words=learnedWords(),corrections=learnedCorrections();
        ui.linkRow(memory,getString(R.string.pred_words),words==null?null:Kit.number(words),()->go("Learned words"));
        ui.linkRow(memory,getString(R.string.pred_corrections),corrections==null?null:Kit.number(corrections),()->go("Learned corrections"));
        // DESIGN-TODO: shares by origin (typed, chosen, corrected) need WordMemory's totals per origin, which it does not expose yet.
    }
    private static String share(float f){return Math.round(f*100)+"\u00A0%";}
    /**
     * The effect of learning (engine research 5.4): how often the finished word already stood in the strip, with and
     * without what Satz learned, on the same words. Shown as shares only from MIN_EFFECT_WORDS words; before that the
     * card says how many are still missing, and with the counters off it offers to switch them on.
     */
    private void effectCard(Insights.EngineStats engine){
        LinearLayout card=ui.card(body);
        ui.visualHeader(card,getString(R.string.effect_title),null,0,false,false);
        boolean counting=prefs.getBoolean("activityCounts",false);
        // Without the memory there is nothing to wait for: say that it is opening or cannot be read, not "0 of 100".
        if(engine==null||engine.failed){ui.paragraph(card,getString(engine!=null||vault.failed?R.string.storage_unavailable:R.string.storage_opening));return;}
        Insights.Effect week=engine.effect(7),month=engine.effect(WordMemory.SHADOW_DAYS);
        Insights.Effect shown=week.n[2]>=MIN_EFFECT_WORDS?week:month;
        if(shown.n[2]<MIN_EFFECT_WORDS){
            int have=shown.n[2];
            if(!counting){
                ui.paragraph(card,getString(R.string.effect_off));
                LinearLayout actions=ui.column();ui.add(card,actions,14);
                ui.tonalButton(actions,getString(R.string.effect_switch_on),()->{prefs.edit().putBoolean("activityCounts",true).apply();draw();});
            }else{
                ui.paragraph(card,getString(R.string.effect_waiting,Kit.number(have),Kit.number(MIN_EFFECT_WORDS)));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,ui.d(BAR_H));lp.topMargin=ui.d(14);card.addView(ui.scoreBar(have/(float)MIN_EFFECT_WORDS,t.accent),lp);
            }
            return;
        }
        ui.paragraph(card,getString(R.string.effect_lead,share(shown.with[2]),share(shown.without[2])));
        int[] rows={R.string.effect_row2,R.string.effect_row1,R.string.effect_row0};int[] index={2,1,0};int least=Integer.MAX_VALUE,most=0;
        for(int i=0;i<3;i++){
            // Each stage has its own sample (a stage that was not reached is not counted): a share needs its own 100 words.
            int k=index[i];if(shown.n[k]<MIN_EFFECT_WORDS)continue;
            least=Math.min(least,shown.n[k]);most=Math.max(most,shown.n[k]);
            LinearLayout box=ui.column();LinearLayout head=ui.line();
            head.addView(ui.text(getString(rows[i]),Type.BODY,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
            head.addView(ui.text(share(shown.without[k]),Type.DATA_SMALL,t.textTertiary));head.addView(ui.space(10));
            TextView with=ui.text(share(shown.with[k]),Type.DATA_SMALL,t.textPrimary);with.setMinWidth(ui.d(SHARE_W));with.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);head.addView(with);
            box.addView(head);ui.add(box,new Charts.EffectBar(this,shown.without[k],shown.with[k],t.surface,ui.entering),6);
            box.setContentDescription(getString(R.string.effect_row_description,getString(rows[i]),share(shown.with[k]),share(shown.without[k]),Kit.number(shown.n[k])));box.setFocusable(true);
            ui.add(card,box,i==0?18:14);
        }
        LinearLayout scale=ui.line();
        scale.addView(ui.text("0",Type.AXIS,t.textTertiary),new LinearLayout.LayoutParams(0,-2,1));
        TextView mid=ui.text("50",Type.AXIS,t.textTertiary);mid.setGravity(Gravity.CENTER);scale.addView(mid,new LinearLayout.LayoutParams(0,-2,1));
        TextView end=ui.text("100\u00A0%",Type.AXIS,t.textTertiary);end.setGravity(Gravity.END);scale.addView(end,new LinearLayout.LayoutParams(0,-2,1));
        ui.add(card,scale,2);
        ui.divider(card,12);
        ViewGroup legend=ui.legend(16);
        legend.addView(legendItem(new Charts.LegendDot(this,t.accent,false),getString(R.string.effect_with)));
        legend.addView(legendItem(new Charts.LegendDot(this,t.textSecondary,true),getString(R.string.effect_without)));
        card.addView(legend);
        ui.add(card,ui.text(least==most?getString(R.string.effect_caption,shown.days,Kit.number(most)):getString(R.string.effect_caption_range,shown.days,Kit.number(least),Kit.number(most)),Type.DATA_SMALL,t.textTertiary),8);
    }

    // ---- learning activity (Ref. 03) -----------------------------------------------------------

    private static float[] tail(int[] a,int span){float[] out=new float[span];for(int i=0;i<span;i++)out[i]=a[a.length-span+i];return out;}
    private void activityPage(){
        ui.subtitle(body,getString(R.string.activity_subtitle));
        boolean counting=prefs.getBoolean("activityCounts",false);
        Insights.LearningDailyLog log=Insights.source.dailyLog(this,30);
        LinearLayout chartCard=ui.card(body);
        if(log==null||log.days()<2){
            ui.emptyState(chartCard,R.drawable.ic_lucide_calendar_days,getString(R.string.activity_empty_title),getString(counting?R.string.activity_empty_body:R.string.activity_empty_off));
            if(!counting){LinearLayout actions=ui.column();ui.add(chartCard,actions,4);
                ui.tonalButton(actions,getString(R.string.effect_switch_on),()->{prefs.edit().putBoolean("activityCounts",true).apply();draw();});}
        }else{
            int n=log.days(),from=n-7,week=Insights.LearningDailyLog.sum(log.acceptedSuggestions,from);
            LinearLayout head=ui.metricHeader(chartCard,getString(R.string.activity_metric),Kit.number(week),null,true);
            ui.count((TextView)((ViewGroup)head.getChildAt(1)).getChildAt(0),week);
            int span=Math.min(14,n);float[] values=tail(log.acceptedSuggestions,span);
            java.time.format.DateTimeFormatter f=java.time.format.DateTimeFormatter.ofPattern("EEE",Lang.locale(this));
            String[] shown={java.time.LocalDate.ofEpochDay(log.firstDay+n-span).format(f),"",java.time.LocalDate.ofEpochDay(log.firstDay+n-1).format(f)};
            Charts.AreaChart chart=ui.add(chartCard,new Charts.AreaChart(this,values,shown),TITLE_TO_CONTENT);
            int total=0,peak=0;for(float v:values){total+=Math.round(v);peak=Math.max(peak,Math.round(v));}
            chart.setContentDescription(getString(R.string.activity_chart_description,span,Kit.number(total),Kit.number(peak),Kit.number(Math.round(values[span-1]))));
            ui.caption(chartCard,getString(R.string.activity_chart_caption));

            // The other daily totals as small trends, each on its own scale: they count different things and must not be stacked into one share.
            LinearLayout trends=ui.card(body);
            ui.visualHeader(trends,getString(R.string.activity_trends),null,0,false,false);
            ui.trendRow(trends,getString(R.string.activity_src_corrections),Insights.LearningDailyLog.sum(log.appliedCorrections,from),tail(log.appliedCorrections,span),t.correction());
            ui.trendRow(trends,getString(R.string.activity_undone),Insights.LearningDailyLog.sum(log.undoneCorrections,from),tail(log.undoneCorrections,span),t.warning);
            ui.trendRow(trends,getString(R.string.activity_new_words),Insights.LearningDailyLog.sum(log.learnedWords,from),tail(log.learnedWords,span),t.prediction());
            ui.trendRow(trends,getString(R.string.activity_touches),Insights.LearningDailyLog.sum(log.touchSamples,from),tail(log.touchSamples,span),t.engine());
            ui.caption(trends,getString(R.string.activity_trends_caption,span));
        }

        // Saved entries: real counts from the encrypted store, each line opens the list where the entries can be edited or erased.
        ui.sectionLabel(body,getString(R.string.activity_saved));
        if(!vault.ready){ui.paragraph(body,getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));}
        else{
            JSONArray learned=vault.list("learn");int words=0,contexts=0,recent=0;long today=Vault.day();
            for(int i=0;i<learned.length();i++){JSONObject o=learned.optJSONObject(i);if(o==null)continue;
                if(o.optString("ctx").isEmpty()){words++;if(today-o.optLong("day")<7)recent++;}else contexts++;}
            LinearLayout saved=ui.settingsGroup(body);
            ui.valueRow(saved,R.drawable.ic_lucide_book_open,getString(R.string.pred_words),Kit.number(words),()->go("Learned words"));
            ui.row(saved,R.drawable.ic_lucide_layers,true,getString(R.string.activity_contexts),null,ui.statusWord(Kit.number(contexts)),null);
            ui.row(saved,R.drawable.ic_lucide_calendar_days,true,getString(R.string.activity_recent),null,ui.statusWord(Kit.number(recent)),null);
            ui.valueRow(saved,R.drawable.ic_lucide_spell_check,getString(R.string.pred_corrections),Kit.number(vault.list("practice").length()),()->go("Learned corrections"));
            ui.valueRow(saved,R.drawable.ic_lucide_book_open,getString(R.string.pred_dictionary),Kit.number(vault.list("dictionary").length()),()->go("Personal dictionary"));
            ui.valueRow(saved,R.drawable.ic_lucide_type,getString(R.string.pred_shortcuts),Kit.number(vault.list("shortcuts").length()),()->go("Text shortcuts"));
        }
        LinearLayout controls=ui.settingsGroup(body);
        // Off and nothing counted yet: the empty state above already offers to switch counting on, a second control for the same thing would only repeat it.
        if(counting||log!=null&&log.days()>=2)toggle(controls,getString(R.string.activity_collect),getString(R.string.activity_collect_detail),"activityCounts",false);
        ui.destructiveRow(controls,getString(R.string.activity_erase),()->confirm(getString(R.string.activity_erase_confirm),()->{vault.clear("activityDays");draw();}));
        ui.privacyFooter(body,getString(R.string.activity_footer));
    }

    // ---- diagnostics (Ref. 10) -----------------------------------------------------------------

    private String reasonText(String reason){
        if(reason==null)return null;
        switch(reason){
        case "no-candidate":return getString(R.string.diag_no_candidate);
        case "protected-spelling":return getString(R.string.diag_protected);
        case "editor-declined":return getString(R.string.diag_editor);
        case "below-threshold":return getString(R.string.diag_reason_below);
        case "literal-kept":return getString(R.string.diag_reason_literal);
        case "undone":return getString(R.string.diag_reason_undone);
        case "applied":return getString(R.string.diag_reason_applied);
        default:return reason;
        }
    }
    private String signalName(String key){
        switch(key){
        case "fuzzy":return getString(R.string.diag_signal_fuzzy);
        case "touch":return getString(R.string.diag_signal_touch);
        case "personal-errors":return getString(R.string.diag_signal_errors);
        case "context":return getString(R.string.diag_signal_context);
        default:return key;
        }
    }
    private String signalState(String state){
        if("evaluated".equals(state))return getString(R.string.diag_state_evaluated);
        if("available".equals(state))return getString(R.string.diag_state_available);
        return getString(R.string.diag_state_unavailable);
    }
    private void diagnosticsPage(){
        ui.subtitle(body,getString(R.string.diag_subtitle));
        Insights.CorrectionDecision d=Insights.source.lastDecision();
        if(d==null){
            LinearLayout empty=ui.card(body);
            ui.emptyState(empty,R.drawable.ic_lucide_square_activity,getString(R.string.diag_none_title),getString(R.string.diag_none_body));
        }else{
            // The decision as a proof: typed word above the best candidate, the differing letters marked.
            LinearLayout words=ui.card(body);
            ui.proof(words,getString(R.string.diag_input),d.input,getString(R.string.diag_best),d.candidates.isEmpty()?null:d.candidates.get(0).word);
            ui.divider(words,ROW_PAD_V);
            LinearLayout verdict=ui.inlineNotice(words,d.applied?t.positive:t.warning,getString(d.applied?R.string.diag_applied:R.string.diag_not_applied),reasonText(d.reason));
            ((LinearLayout.LayoutParams)verdict.getLayoutParams()).topMargin=0;
            boolean calibrated=false;for(Vault.TouchKey k:vault.touchKeys())if(k.bias!=0){calibrated=true;break;}
            ui.divider(words,ROW_PAD_V);
            View time=ui.factRow(words,getString(R.string.diag_time),String.format(Lang.locale(this),"%.1f\u00A0ms",d.millis));
            ((LinearLayout.LayoutParams)time.getLayoutParams()).topMargin=0;
            ui.factRow(words,getString(R.string.diag_touch_model),getString(calibrated?R.string.diag_available:R.string.diag_not_calibrated));
            if(!d.candidates.isEmpty()){
                LinearLayout ranking=ui.card(body);ui.visualHeader(ranking,getString(R.string.diag_ranking),null,0,false,false);
                for(int i=0;i<Math.min(3,d.candidates.size());i++){Insights.Candidate c=d.candidates.get(i);
                    if(Float.isNaN(c.score))ui.factRow(ranking,c.word,getString(R.string.diag_unscored));
                    else ui.rankingRow(ranking,i+1,c.word,String.format(Locale.ROOT,"%.3g",c.score),
                        d.candidates.get(0).score>0?Math.min(1,c.score/d.candidates.get(0).score):0);}
                ui.caption(ranking,getString(R.string.diag_scores));
            }
            if(d.signals!=null&&!d.signals.isEmpty()){
                LinearLayout signals=ui.card(body);ui.visualHeader(signals,getString(R.string.diag_signals),null,0,false,false);
                LinearLayout list=ui.column();ui.add(signals,list,10);
                for(Map.Entry<String,String> e:d.signals.entrySet())ui.signalRow(list,signalName(e.getKey()),signalState(e.getValue()));
            }
        }
        LinearLayout record=ui.settingsGroup(body);
        toggle(record,getString(R.string.diag_record),getString(R.string.diag_record_detail),"correctionDiagnostics",true);
        ui.privacyFooter(body,getString(R.string.diag_footer));
    }

    // ---- prediction ----------------------------------------------------------------------------

    private static TextView trailingValue(LinearLayout row){return Kit.value(row);}
    private void predictionPage(){
        // One group says it all: the switch with its honest state, and the two lists Satz has learned, with their counts.
        LinearLayout learn=ui.settingsGroup(body);
        Switch learning=toggle(learn,getString(R.string.pred_learn),getString(R.string.pred_on),"learn",true);
        learningState=(TextView)((ViewGroup)((ViewGroup)learning.getParent()).getChildAt(0)).getChildAt(1);
        // Personal details depend on learning at all: with it off the row shows off, says why, and steps back.
        boolean learnOn=prefs.getBoolean("learn",true);
        Switch details=ui.switchRow(learn,0,getString(R.string.pred_learn_entries),getString(learnOn?R.string.pred_learn_entries_detail:R.string.pred_learn_entries_off),
            learnOn&&prefs.getBoolean("learnEntries",true),on->{if(prefs.getBoolean("learn",true))prefs.edit().putBoolean("learnEntries",on).apply();});
        if(!learnOn)ui.disable(details);
        ui.valueRow(learn,R.drawable.ic_lucide_text_cursor_input,getString(R.string.profile_title),profileSummary(),()->go("Personal details"));
        wordsValue=trailingValue(ui.valueRow(learn,R.drawable.ic_lucide_book_open,getString(R.string.pred_words),"",()->go("Learned words")));
        correctionsValue=trailingValue(ui.valueRow(learn,R.drawable.ic_lucide_spell_check,getString(R.string.pred_corrections),"",()->go("Learned corrections")));
        zeroCaption=ui.caption(body,getString(R.string.pred_zero_caption));zeroCaption.setVisibility(View.GONE);
        refreshLearningSummary();
        ui.sectionLabel(body,getString(R.string.pred_typing));
        LinearLayout typing=ui.settingsGroup(body);
        toggle(typing,getString(R.string.pred_autocorrect),getString(R.string.pred_autocorrect_detail),"autocorrect",true);
        toggle(typing,getString(R.string.pred_editor),getString(R.string.pred_editor_detail),"editorContext",true);
        toggle(typing,getString(R.string.pred_sentence_starts),getString(R.string.pred_sentence_starts_detail),"sentenceStarts",false);
        toggle(typing,getString(R.string.pred_phrases),getString(R.string.pred_phrases_detail),"phrases",false);
        toggle(typing,getString(R.string.pred_emoji),getString(R.string.pred_emoji_detail),"emojiSuggest",true);
        toggle(typing,getString(R.string.pred_clip_offer),getString(R.string.pred_clip_offer_detail),"clipOffer",true);
        if(Build.VERSION.SDK_INT>=30)toggle(typing,getString(R.string.pred_autofill),getString(R.string.pred_autofill_detail),"inlineAutofill",true);
        ui.bareRow(typing,R.drawable.ic_lucide_square_activity,getString(R.string.diag_header),null,()->go("Diagnostics"));
        ui.sectionLabel(body,getString(R.string.pred_words_shortcuts));
        LinearLayout words2=ui.settingsGroup(body);
        ui.bareRow(words2,R.drawable.ic_lucide_book_open,getString(R.string.pred_dictionary),null,()->go("Personal dictionary"));
        ui.bareRow(words2,R.drawable.ic_lucide_type,getString(R.string.pred_shortcuts),null,()->go("Text shortcuts"));
        ui.privacyFooter(body,getString(R.string.home_footer));
    }
    private void refreshLearningSummary(){
        if(learningState==null)return;
        if(!vault.ready||vault.failed){
            learningState.setText(getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));learningState.setTextColor(vault.failed?t.negative:t.textSecondary);
            wordsValue.setText("—");correctionsValue.setText("—");
            return;
        }
        boolean enabled=prefs.getBoolean("learn",true),paused=prefs.getBoolean("private",false);
        learningState.setText(getString(!enabled?R.string.pred_off:paused?R.string.pred_private:R.string.pred_on));learningState.setTextColor(enabled&&paused?t.warning:t.textSecondary);
        JSONArray learned=vault.list("learn");int words=0;
        for(int i=0;i<learned.length();i++){
            JSONObject item=learned.optJSONObject(i);
            if(item!=null&&item.optString("ctx").isEmpty())words++;
        }
        int corrections=vault.list("practice").length();
        wordsValue.setText(Kit.number(words));correctionsValue.setText(Kit.number(corrections));
        if(zeroCaption!=null)zeroCaption.setVisibility(words+corrections==0?View.VISIBLE:View.GONE);
    }
    private String quantity(int resource,int count){
        return getResources().getQuantityString(resource,count,count);
    }

    // ---- privacy -------------------------------------------------------------------------------

    /** Learning pause (#323): private input for an hour, with its end and a way to end it early; none while private input is on for good. */
    private void learnPauseRow(ViewGroup group){
        long now=System.currentTimeMillis();LearnPause.expire(prefs,now);long until=LearnPause.until(prefs);
        boolean forGood=until==0&&prefs.getBoolean("private",false);
        LinearLayout action=ui.column();
        if(until>0)ui.tonalButton(action,getString(R.string.privacy_pause_end),()->{LearnPause.stop(prefs);CorrectionDiagnostics.clear();refreshLearningSummary();draw();});
        else if(!forGood)ui.tonalButton(action,getString(R.string.privacy_pause_start),()->{LearnPause.start(prefs,System.currentTimeMillis());CorrectionDiagnostics.clear();refreshLearningSummary();draw();});
        String detail=until>0?getString(R.string.privacy_pause_until,android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(until)))
            :getString(forGood?R.string.privacy_pause_private:R.string.privacy_pause_detail);
        // The action sits under the text, as a button: beside it the value read as a display and left the text a narrow column at large type (#377).
        LinearLayout pauseRow=ui.row(group,0,true,getString(R.string.privacy_pause),detail,null,null);
        if(action.getChildCount()>0){action.setPadding(0,ui.d(8),0,0);((ViewGroup)pauseRow.getChildAt(pauseRow.getChildCount()-1)).addView(action);}
        // The page follows the pause when its hour runs out while it is open.
        if(until>0)getWindow().getDecorView().postDelayed(()->{if(page.equals("Privacy")&&LearnPause.expire(prefs,System.currentTimeMillis()))draw();},Math.max(0,until-now)+MS_SHORT);
    }

    private void privacyPage(){
        // First the fact everything else rests on, then the switches, then what is stored here and where to erase it.
        LinearLayout promise=ui.card(body);
        LinearLayout head=ui.line();head.addView(ui.icon(R.drawable.ic_lucide_shield_check,ICON_INLINE,t.positive));head.addView(ui.space(10));
        head.addView(ui.text(getString(R.string.privacy_offline_title),Type.SECTION_TITLE,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));promise.addView(head);
        ui.paragraph(promise,getString(R.string.privacy_offline_body));

        LinearLayout group=ui.settingsGroup(body);
        toggle(group,getString(R.string.privacy_private),getString(R.string.privacy_private_detail),"private",false);
        learnPauseRow(group);
        toggle(group,getString(R.string.privacy_clips),getString(R.string.privacy_clips_detail),"clips",true);

        ui.sectionLabel(body,getString(R.string.activity_saved));
        if(!vault.ready)ui.paragraph(body,getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));
        else{
            Long words=learnedWords(),corrections=learnedCorrections();int touches=0;
            for(String profile:Insights.source.touchProfiles(this)){Insights.TouchStats stats=Insights.source.touchStats(this,profile);if(stats!=null)touches+=stats.samples();}
            LinearLayout saved=ui.settingsGroup(body);
            // A store that failed after opening reports no counts (null): show the dash, not a zero.
            ui.valueRow(saved,R.drawable.ic_lucide_book_open,getString(R.string.pred_words),words==null?"—":Kit.number(words),()->go("Learned words"));
            ui.valueRow(saved,R.drawable.ic_lucide_spell_check,getString(R.string.pred_corrections),corrections==null?"—":Kit.number(corrections),()->go("Learned corrections"));
            ui.valueRow(saved,R.drawable.ic_lucide_fingerprint_pattern,getString(R.string.privacy_touches),Kit.number(touches),()->go("Touch accuracy"));
            ui.valueRow(saved,R.drawable.ic_lucide_calendar_days,getString(R.string.intel_activity),getString(prefs.getBoolean("activityCounts",false)?R.string.privacy_on:R.string.feature_off),()->go("Learning activity"));
            ui.valueRow(saved,R.drawable.ic_lucide_book_open,getString(R.string.pred_dictionary),Kit.number(vault.list("dictionary").length()),()->go("Personal dictionary"));
            ui.valueRow(saved,R.drawable.ic_lucide_type,getString(R.string.pred_shortcuts),Kit.number(vault.list("shortcuts").length()),()->go("Text shortcuts"));
            ui.valueRow(saved,R.drawable.ic_lucide_text_cursor_input,getString(R.string.profile_title),profileSummary(),()->go("Personal details"));
            ui.caption(body,getString(R.string.privacy_saved_caption));
        }
        LinearLayout erase=ui.settingsGroup(body);
        ui.destructiveRow(erase,getString(R.string.privacy_clear_clips),()->confirm(getString(R.string.privacy_clear_clips_confirm),()->vault.clear("clips")));
        ui.destructiveRow(erase,getString(R.string.privacy_clear_emoji),()->confirm(getString(R.string.privacy_clear_emoji_confirm),()->vault.clear("emoji")));
        ui.privacyFooter(body,getString(R.string.privacy_footer));
    }

    // ---- learned corrections, entries ----------------------------------------------------------

    /** Rows a list section shows before "Show all", and the number of words from which the list gets a search field. */
    private static final int LIST_CAP=40,SEARCH_FROM=10;
    /** What is typed into the word search and which of the two word sections were opened in full; both last while the page is open. */
    private String wordQuery="";private final int[] wordsShown={LIST_CAP,LIST_CAP,LIST_CAP};private LinearLayout wordList;private EditText wordSearch;
    /** True when the lists followed a change while the search had the focus: the rest of the page is drawn once the field lets go. */
    private boolean wordsBehind;
    /** Whether the engine leaves a learned list alone right now: learning off, private input, or for corrections the space correction off. */
    private boolean paused(boolean corrections){return !prefs.getBoolean("learn",true)||prefs.getBoolean("private",false)||corrections&&!prefs.getBoolean("autocorrect",true);}
    /** Above a learned list: says so when the engine is neither adding to it nor using it right now. The captions that say what Satz does with the rows step back then. */
    private void pausedNotice(boolean corrections){
        if(!paused(corrections))return;boolean learn=prefs.getBoolean("learn",true),hidden=prefs.getBoolean("private",false);
        ui.inlineNotice(ui.card(body),t.warning,getString(!learn?R.string.pred_off:hidden?R.string.pred_private:R.string.corr_off),getString(!learn||hidden?R.string.list_unused:R.string.corr_unused));
    }
    /** A group that stands apart from the list above it (the destructive rows at the end of a list page). */
    private LinearLayout apart(LinearLayout group){((LinearLayout.LayoutParams)group.getLayoutParams()).topMargin=ui.d(SECTION_GAP);return group;}
    private void practiceHistory(){
        if(!vault.ready){ui.paragraph(body,getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));return;}
        JSONArray pairs=vault.list("practice");int declined=vault.list("declined").length();
        if(pairs.length()==0){
            pausedNotice(true);
            LinearLayout empty=ui.card(body);ui.emptyState(empty,R.drawable.ic_lucide_spell_check,getString(R.string.pred_no_corrections),getString(R.string.corr_empty_body));
            ui.tonalButton(empty,getString(R.string.corr_practice),()->startActivity(new Intent(this,PracticeActivity.class)));
            if(declined==0)return;
        }else{ui.subtitle(body,getString(R.string.corr_subtitle));pausedNotice(true);}
        // The engine itself says which pairs it applies (three days or three practice sentences, not taken back, one target).
        Map<String,Integer> targets=new HashMap<>();List<Integer> active=new ArrayList<>(),waiting=new ArrayList<>();
        for(int i=pairs.length()-1;i>=0;i--){
            JSONObject row=pairs.optJSONObject(i);String typed=row.optString("key");targets.merge(typed,1,Integer::sum);
            (row.optString("text").equals(vault.practiced(typed))?active:waiting).add(i);
        }
        for(List<Integer> part:Arrays.asList(active,waiting)){
            if(part.isEmpty())continue;boolean on=part==active;
            ui.sectionLabel(body,getString(on?R.string.corr_active:R.string.corr_waiting),Kit.number(part.size()));
            LinearLayout group=ui.settingsGroup(body);
            for(int index:part){
                JSONObject row=pairs.optJSONObject(index);String typed=row.optString("key"),target=row.optString("text"),label=typed+" → "+target;
                JSONArray seen=row.optJSONArray("seen"),prompts=row.optJSONArray("prompts");int days=seen==null?0:seen.length(),sentences=prompts==null?0:prompts.length();
                String fact,second=null;
                if(on){fact=quantity(R.plurals.observation_days,days);if(sentences>0)second=quantity(R.plurals.practice_sentences,sentences);}
                else if(targets.get(typed)>1)fact=getString(R.string.corr_ambiguous);
                else if(row.has("rejected")){
                    int later=0;for(int d=0;d<days;d++)if(seen.optLong(d)>row.optLong("rejected"))later++;
                    fact=getString(R.string.corr_taken_back);second=getString(R.string.words_progress,later);
                }else{fact=getString(R.string.words_progress,days);if(sentences>0)second=getString(R.string.corr_progress_sentences,sentences);}
                ui.pairRow(group,typed,target,fact,second,getString(R.string.corr_pair_description,typed,target)+", "+fact+(second==null?"":", "+second),
                    ()->confirm(getString(R.string.pred_forget_pair,label),()->forgetPair(typed,target)));
            }
            if(!paused(on))ui.caption(body,getString(on?R.string.corr_active_caption:R.string.corr_waiting_caption));
        }
        LinearLayout erase=apart(ui.settingsGroup(body));
        ui.destructiveRow(erase,getString(R.string.pred_clear_corrections),()->confirm(getString(R.string.pred_confirm_corrections),()->vault.clear("practice")));
        // Space corrections taken back have no rows of their own here; the count keeps the page honest and the action reachable.
        if(declined>0)ui.caption(body,quantity(R.plurals.pred_declined,declined));
    }
    /** Removes a pair by what it says, not by where it stood when the page was drawn: the keyboard may have changed the list since. */
    private void forgetPair(String typed,String target){
        JSONArray pairs=vault.list("practice");
        for(int i=pairs.length()-1;i>=0;i--){JSONObject row=pairs.optJSONObject(i);if(row!=null&&typed.equals(row.optString("key"))&&target.equals(row.optString("text"))){vault.remove("practice",i);return;}}
    }
    private interface Choice{void choose(int index);}
    private void pick(String name,String[] options,int selected,Choice choice){pick(name,options,selected,null,choice);}
    private void pick(String name,String[] options,int selected,java.util.function.IntFunction<View> lead,Choice choice){
        ui.choice(name,options,selected,lead,choice::choose,getString(android.R.string.cancel));
    }
    /** The key colour as a small dot, before its name in the accent row and the accent choice. */
    private static int index(int value,int[] values){for(int i=0;i<values.length;i++)if(values[i]==value)return i;return -1;}
    /** Asks before something is deleted: the question is the card's title, the answer that deletes is negative. */
    private void confirm(String question,Runnable yes){ui.confirm(question,null,getString(R.string.settings_clear),true,yes,getString(android.R.string.cancel));}
    /** Display name of a keyboard tool. The stored identifiers stay English ("Clipboard"), as the keyboard reads them. */
    private String toolName(String tool){
        switch(tool){
        case "Clipboard":return getString(R.string.tool_clipboard);
        case "Emoji":return getString(R.string.tool_emoji);
        case "Snippets":return getString(R.string.tool_snippets);
        case "Layout":return getString(R.string.tool_layout);
        case "Cursor":return getString(R.string.tool_cursor);
        case "Calculator":return getString(R.string.tool_calculator);
        case "Undo":return getString(R.string.tool_undo);
        default:return tool;
        }
    }
    /**
     * The tools of the keyboard's strip: which are on it and in what order. The page shows the strip as the keyboard
     * draws it (same glyphs, same order, same weights), so a change is seen before the keyboard is opened; the two
     * tools the keyboard always adds stand at its end. The stored names stay English, as the keyboard reads them.
     */
    private void toolbar(){
        String[] all=Board.ALL_TOOLS;
        List<String> order=new ArrayList<>(Arrays.asList(Board.tools(prefs).split(",")));order.remove("");
        ui.subtitle(body,getString(R.string.toolbar_intro));
        // The strip of an ordinary text field outside private mode, cell for cell as Board lays it out.
        // In the colours of the keyboard's design; a strip that lets the background through is shown over its first colour.
        KeyboardTheme.Look look=KeyboardTheme.current(this,prefs);
        LinearLayout card=ui.card(body),strip=ui.line();strip.setBackground(bg(KeyboardTheme.over(look.stripFill,look.p.background.base()),R_TILE,this));
        stripIcon(strip,"Tools",look.stripPrimary,.68f);for(String tool:order)stripIcon(strip,tool,look.stripMuted,1);
        stripIcon(strip,"Settings",look.stripMuted,1);stripIcon(strip,"Private",look.stripMuted,1);
        View voice=voiceIcon(look);
        LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-1,.95f);cell.setMargins(ui.d(STRIP_CELL),ui.d(STRIP_CELL),ui.d(STRIP_CELL),ui.d(STRIP_CELL));strip.addView(voice,cell);
        List<String> names=new ArrayList<>();for(String tool:order)names.add(toolName(tool));
        strip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);strip.setContentDescription(getString(R.string.toolbar_preview_description,names.isEmpty()?getString(R.string.toolbar_none):String.join(", ",names)));
        card.addView(strip,new LinearLayout.LayoutParams(-1,ui.d(STRIP_H)));ui.caption(card,getString(R.string.toolbar_preview));
        if(prefs.getBoolean("private",false))ui.inlineNotice(card,t.warning,getString(R.string.toolbar_private),getString(R.string.toolbar_private_detail));
        List<String> hidden=new ArrayList<>();for(String tool:all)if(!order.contains(tool))hidden.add(tool);
        for(int part=0;part<2;part++){
            List<String> tools=new ArrayList<>(part==0?order:hidden);if(tools.isEmpty())continue;
            ui.sectionLabel(body,getString(part==0?R.string.toolbar_shown:R.string.toolbar_hidden),Kit.number(tools.size()));LinearLayout group=ui.settingsGroup(body);
            for(String tool:tools){
                Switch sw=ui.satzSwitch();sw.setChecked(part==0);sw.setClickable(false);sw.setFocusable(false);
                LinearLayout trailing=ui.line();
                if(order.indexOf(tool)>0){
                    FrameLayout up=new FrameLayout(this);up.setContentDescription(getString(R.string.toolbar_move,toolName(tool)));up.setBackground(pressable(this,t.surface,R_FULL));
                    ImageView arrow=ui.icon(R.drawable.ic_lucide_arrow_down,ICON_INLINE,t.textSecondary);arrow.setRotation(180);
                    up.addView(arrow,new FrameLayout.LayoutParams(ui.d(ICON_INLINE),ui.d(ICON_INLINE),Gravity.CENTER));
                    up.setOnClickListener(v->{Collections.swap(order,order.indexOf(tool),order.indexOf(tool)-1);prefs.edit().putString("tools",String.join(",",order)).apply();draw();});
                    trailing.addView(up,new LinearLayout.LayoutParams(ui.d(TOUCH_MIN),ui.d(TOUCH_MIN)));trailing.addView(ui.space(STACK_TIGHT));
                }
                trailing.addView(sw);
                sw.setOnCheckedChangeListener((v,on)->{if(on)order.add(tool);else order.remove(tool);prefs.edit().putString("tools",String.join(",",order)).apply();draw();});
                int detail=toolDetail(tool);
                LinearLayout row=ui.row(group,0,true,toolName(tool),detail==0?null:getString(detail),trailing,()->{sw.toggle();tick(sw);});
                ui.lead(row,toolIcon(tool,part==0?t.textPrimary:t.textTertiary,ICON_ACTION));
            }
        }
    }
    /** A tool's glyph as the keyboard draws it. Only a picture here: the row beside it carries name and action. */
    private View toolIcon(String tool,int tint,int size){
        Style.Icon v=new Style.Icon(this,tool,tint);v.setContentDescription(null);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(ui.d(size),ui.d(size)));return v;
    }
    /** The dictation key as the keyboard draws it in the chosen strip design (StripStyle). Only a picture. */
    private View voiceIcon(KeyboardTheme.Look look){
        View v=StripStyle.voicePreview(this,StripStyle.of(prefs).voice,look);v.setContentDescription(null);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(ui.d(0),ui.d(0)));return v;
    }
    private void stripIcon(LinearLayout strip,String tool,int tint,float weight){strip.addView(toolIcon(tool,tint,0),new LinearLayout.LayoutParams(0,-1,weight));}
    private static int toolDetail(String tool){
        switch(tool){
        case "Clipboard":return R.string.tool_clipboard_detail;
        case "Emoji":return R.string.tool_emoji_detail;
        case "Snippets":return R.string.tool_snippets_detail;
        case "Layout":return R.string.tool_layout_detail;
        case "Cursor":return R.string.tool_cursor_detail;
        case "Calculator":return R.string.tool_calculator_detail;
        case "Undo":return R.string.tool_undo_detail;
        default:return 0;
        }
    }
    private String group(){return page.equals("Learned words")?"learn":page.equals("Text shortcuts")?"shortcuts":"dictionary";}
    /** Personal dictionary and text shortcuts: what the user entered, in alphabetical order, with adding as the first row. */
    private void ownList(){
        if(!vault.ready){ui.paragraph(body,getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));return;}
        String g=group();boolean shortcuts=g.equals("shortcuts");JSONArray a=vault.list(g);
        String add=getString(shortcuts?R.string.pred_add_shortcut:R.string.pred_add_word);
        if(a.length()==0){
            LinearLayout empty=ui.card(body);
            ui.emptyState(empty,shortcuts?R.drawable.ic_lucide_type:R.drawable.ic_lucide_book_open,getString(shortcuts?R.string.short_empty_title:R.string.dict_empty_title),
                getString(shortcuts?R.string.short_empty_body:R.string.dict_empty_body));
            ui.tonalButton(empty,add,()->edit(-1,"",""));return;
        }
        ui.subtitle(body,getString(shortcuts?R.string.short_subtitle:R.string.dict_subtitle));
        LinearLayout list=ui.settingsGroup(body);
        ui.actionRow(list,R.drawable.ic_lucide_plus,add,()->edit(-1,"",""));
        List<Integer> order=new ArrayList<>();for(int i=0;i<a.length();i++)order.add(i);
        java.text.Collator abc=java.text.Collator.getInstance();String field=shortcuts?"key":"text";
        order.sort((x,y)->abc.compare(a.optJSONObject(x).optString(field),a.optJSONObject(y).optString(field)));
        for(int index:order){
            JSONObject o=a.optJSONObject(index);String value=o.optString("text"),key=o.optString("key");
            if(shortcuts)ui.typedRow(list,key,value,ui.chevron(),()->edit(index,key,value));
            else ui.row(list,0,true,value,null,ui.chevron(),()->edit(index,key,value));
        }
    }
    /** Learned words in sections, by what Satz does with them, then the remembered entries; clearing comes last and is always there. */
    private void wordsPage(){
        if(!vault.ready){ui.paragraph(body,getString(vault.failed?R.string.storage_unavailable:R.string.storage_opening));return;}
        vault.entries.changed=()->body.post(()->{if(page.equals("Learned words")&&!isFinishing())wordsChanged();});
        vault.memory.extraLoaded=extraLoaded;
        JSONArray a=vault.list("learn");int words=0,entries=0;
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&o.optString("ctx").isEmpty())words++;}
        for(EntryMemory.Kind kind:EntryMemory.Kind.values())entries+=vault.entries.entries(kind).size();
        words+=swiped().size();
        // Without its field a search must not go on filtering: the list has shrunk below the point where the field is shown.
        if(words+entries<SEARCH_FROM)wordQuery="";
        if(words==0&&entries==0){
            pausedNotice(false);
            ui.emptyState(ui.card(body),R.drawable.ic_lucide_book_open,getString(R.string.pred_no_words),getString(R.string.words_empty_body));
        }else{
            ui.subtitle(body,getString(R.string.words_subtitle));
            pausedNotice(false);
            if(words+entries>=SEARCH_FROM){
                wordSearch=ui.searchField(body,getString(R.string.words_search),getString(R.string.search_short),getString(R.string.search_clear),wordQuery,query->{wordQuery=query;Arrays.fill(wordsShown,LIST_CAP);fillWords();});
                wordSearch.setOnFocusChangeListener((v,has)->{if(!has&&wordsBehind&&wordSearch==v)body.post(()->{if(wordsBehind&&page.equals("Learned words")&&!isFinishing())draw();});});
            }
            wordList=ui.column();ui.add(body,wordList,SECTION_GAP);fillWords();
        }
        // Always there, also under an empty list: it also clears what has no row here (word pairs whose word is gone, the counts, corrections taken back).
        LinearLayout erase=apart(ui.settingsGroup(body));
        ui.destructiveRow(erase,getString(R.string.pred_reset_words),()->confirm(getString(R.string.pred_confirm_words),()->vault.clear("learn")));
        if(entries>0)ui.destructiveRow(erase,getString(R.string.entries_clear),()->confirm(getString(R.string.entries_confirm_clear),vault.entries::clear));
    }
    /** The lists of this page changed. While the search has the focus only they follow, so the field keeps the keyboard; the rest of the page catches up when the field lets go. */
    private void wordsChanged(){if(wordSearch!=null&&wordSearch.hasFocus()&&wordList!=null){wordsBehind=true;fillWords();}else draw();}
    /** The sections under the search field, rebuilt in place for every letter of the search and when a word or an entry changes. */
    private void fillWords(){
        JSONArray a=vault.list("learn");String query=wordQuery.trim().toLowerCase(Locale.ROOT);int all=0;
        List<JSONObject> learned=new ArrayList<>(),learning=new ArrayList<>(),mistakes=new ArrayList<>();
        for(int i=0;i<a.length();i++){
            JSONObject o=a.optJSONObject(i);if(o==null||!o.optString("ctx").isEmpty())continue;all++;String word=o.optString("text");
            if(!query.isEmpty()&&!word.toLowerCase(Locale.ROOT).contains(query))continue;
            // The engine's own lines. A spelling it knows as a typo is neither suggested nor kept (Vault.knownMistake; it can tell only while
            // the keyboard is loaded). From three days on a word is suggested anywhere and its spelling is kept (Vault.personal, keepsSpelling).
            (vault.knownMistake(word)?mistakes:o.optInt("days")>=3?learned:learning).add(o);
        }
        List<EntryMemory.Kind> kinds=new ArrayList<>();List<EntryMemory.Entry> remembered=new ArrayList<>();int entries=0;
        for(EntryMemory.Kind kind:EntryMemory.Kind.values())for(EntryMemory.Entry e:vault.entries.entries(kind)){
            entries++;if(query.isEmpty()||e.text.toLowerCase(Locale.ROOT).contains(query)){kinds.add(kind);remembered.add(e);}
        }
        List<String> swiped=new ArrayList<>();for(String w:swiped()){all++;if(query.isEmpty()||w.toLowerCase(Locale.ROOT).contains(query))swiped.add(w);}
        if(all==0&&entries==0){draw();return;}
        java.text.Collator abc=java.text.Collator.getInstance();Comparator<JSONObject> name=(x,y)->abc.compare(x.optString("text"),y.optString("text"));
        learned.sort(Comparator.comparingInt((JSONObject o)->-o.optInt("days")).thenComparing(name));
        learning.sort(Comparator.comparingInt((JSONObject o)->-o.optInt("days")).thenComparingLong(o->-o.optLong("day")).thenComparing(name));
        mistakes.sort(name);
        wordList.removeAllViews();
        int[] titles={R.string.words_learned,R.string.words_learning,R.string.words_mistakes},captions={R.string.words_learned_caption,R.string.words_learning_caption,R.string.words_mistakes_caption};
        for(int part=0;part<3;part++){
            List<JSONObject> rows=part==0?learned:part==1?learning:mistakes;if(rows.isEmpty())continue;int section=part;
            ui.sectionLabel(wordList,getString(titles[part]),Kit.number(rows.size()));
            LinearLayout group=ui.settingsGroup(wordList);
            // A long section comes in steps (40, then twice as many each time), so neither the page nor a letter of the search builds thousands of rows.
            int shown=rows.size()-wordsShown[part]<=LIST_CAP/4?rows.size():wordsShown[part],next=rows.size()-shown*2<=LIST_CAP/4?rows.size():shown*2,more=next-shown;
            for(JSONObject o:rows.subList(0,shown)){
                String word=o.optString("text"),fact;int days=o.optInt("days");
                if(part==0)fact=quantity(R.plurals.observation_days,days);else if(part==1)fact=getString(R.string.words_progress,days);
                else{String target=vault.practiced(word);fact=target==null?getString(R.string.corr_taken_back):"→ "+target;}
                ui.valueRow(group,0,word,fact,()->edit(0,"",word));
            }
            if(more>0)ui.actionRow(group,0,getString(R.string.list_show_more,Kit.number(more)),()->{wordsShown[section]=shown+more;fillWords();});
            if(!paused(false))ui.caption(wordList,getString(captions[part]));
        }
        if(!swiped.isEmpty()){
            // Swipe-only words chosen twice in the strip: the writer's own words without a line in "learn"; each can go on its own.
            swiped.sort(java.text.Collator.getInstance());
            ui.sectionLabel(wordList,getString(R.string.words_swiped),Kit.number(swiped.size()));LinearLayout list=ui.settingsGroup(wordList);
            for(String word:swiped)ui.row(list,0,true,word,null,null,()->confirm(getString(R.string.pred_forget_pair,word),()->vault.forget(word)));
            if(!paused(false))ui.caption(wordList,getString(R.string.words_swiped_caption));
        }
        if(!remembered.isEmpty()){
            ui.sectionLabel(wordList,getString(R.string.entries_title),Kit.number(remembered.size()));LinearLayout list=ui.settingsGroup(wordList);
            for(int i=0;i<remembered.size();i++){
                String text=remembered.get(i).text;
                ui.row(list,entryIcon(kinds.get(i)),true,text,getString(entryKind(kinds.get(i)))+" · "+quantity(R.plurals.entry_uses,remembered.get(i).uses),null,
                    ()->confirm(getString(R.string.pred_forget_pair,text),()->vault.entries.forget(text)));
            }
            ui.caption(wordList,getString(paused(false)||!prefs.getBoolean("learnEntries",true)?R.string.entries_unused:R.string.entries_detail));
        }
        if(wordList.getChildCount()==0)ui.emptyState(ui.card(wordList),R.drawable.ic_lucide_search,null,getString(R.string.words_no_match,wordQuery.trim()));
    }
    /** The memory has read the swipe-only words itself: "Learned words" may have more to list. Dropped in onDestroy. */
    private final Runnable extraLoaded=()->body.post(()->{if(page.equals("Learned words")&&!isFinishing())wordsChanged();});
    /** The writer's own words learned only by choosing a swipe-only word twice (WordMemory.chosenOwn), not also in "learn". */
    private List<String> swiped(){
        java.util.Set<String> typed=new java.util.HashSet<>();JSONArray a=vault.list("learn");
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&o.optString("ctx").isEmpty())typed.add(Predictor.norm(o.optString("text")));}
        List<String> out=new ArrayList<>();
        for(String w:vault.memory.chosenOwn()){String key=Predictor.norm(w);if(!typed.contains(key))out.add(w);}
        return out;
    }
    private static int entryIcon(EntryMemory.Kind kind){
        switch(kind){case EMAIL:return R.drawable.ic_lucide_mail;case NAME:return R.drawable.ic_lucide_user;case POSTAL:return R.drawable.ic_lucide_map_pin;default:return R.drawable.ic_lucide_globe;}
    }
    private static int entryKind(EntryMemory.Kind kind){
        switch(kind){case EMAIL:return R.string.entries_email;case NAME:return R.string.entries_name;case POSTAL:return R.string.entries_postal;default:return R.string.entries_web;}
    }
    private EditText field(String hint,String initial){
        // Shortcuts and dictionary words are private; keep them out of autofill services and saved state.
        EditText e=ui.field(hint);e.setSingleLine();e.setText(initial);e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(256)});return e;
    }
    /**
     * Adds or changes a word or shortcut, or shows a learned word, on a dialog card (6.26): a label above each field, a
     * mistake said under the field it concerns, "Remove" as a row of its own away from Save. A learned word lists the
     * word associations Satz has seen it in; each can be forgotten on its own.
     */
    private void edit(int index,String key,String value){
        String g=group();boolean shortcut=g.equals("shortcuts"),learned=g.equals("learn"),adding=index<0;
        Kit.Ask ask=ui.ask(getString(adding?(shortcut?R.string.pred_add_shortcut:R.string.pred_add_word):learned?R.string.pred_learned_word:shortcut?R.string.pred_edit_shortcut:R.string.pred_edit_word),null);
        LinearLayout form=ask.inset();EditText k=field(getString(R.string.pred_shortcut_hint),key),v=field(getString(shortcut?R.string.pred_expansion:R.string.pred_word),value);
        // What is wrong stands under the field it is about and goes as soon as that field is typed in again.
        TextView error=refusal(R.string.pred_word_error,shortcut?k:v),missing=shortcut?refusal(R.string.pred_expansion_error,v):null;
        if(shortcut){labelled(form,getString(R.string.pred_shortcut),k);ui.add(form,error,STACK_TIGHT);labelled(form,getString(R.string.pred_expansion),v);ui.add(form,missing,STACK_TIGHT);}
        // One field needs no name of its own: the title of the card says what it holds.
        else{ui.add(form,v,0);ui.add(form,error,STACK_TIGHT);}
        if(learned){
            JSONArray observations=vault.list("learn");LinearLayout[] heading={null};int[] left={0};
            for(int i=0;i<observations.length();i++){
                JSONObject o=observations.optJSONObject(i);String ctx=o.optString("ctx");
                if(ctx.isEmpty()||!value.equalsIgnoreCase(o.optString("text")))continue;
                if(heading[0]==null){heading[0]=ask.inset();ui.add(heading[0],ui.text(getString(R.string.pred_contexts),Type.LABEL,t.textSecondary),0).setPadding(0,ui.d(SECTION_GAP-INLINE_GAP),0,0);}
                left[0]++;
                LinearLayout[] row={null};
                row[0]=ask.pad(ui.row(ask.body,0,true,ctx+" → "+value,quantity(R.plurals.observation_days,o.optInt("days")),ui.icon(R.drawable.ic_lucide_x,ICON_INLINE,t.textTertiary),
                    ()->ui.confirm(getString(R.string.pred_forget_context),ctx+" → "+value,getString(R.string.pred_forget),true,()->{vault.forgetContext(ctx,value);ask.body.removeView(row[0]);if(--left[0]==0)ask.body.removeView(heading[0]);},getString(android.R.string.cancel))));
                row[0].setContentDescription(getString(R.string.pred_review_context,ctx));
            }
        }
        if(!adding){
            ask.body.addView(ui.space(INLINE_GAP));
            ask.pad(ui.destructiveRow(ask.body,getString(R.string.settings_remove),()->{ask.close();if(learned)vault.forget(value);else vault.remove(g,index);}));
        }
        ask.action(getString(android.R.string.cancel),Kit.QUIET,null);
        ask.action(getString(R.string.settings_save),Kit.PRIMARY,()->{
            String val=v.getText().toString().trim(),trigger=shortcut?k.getText().toString().trim():val;
            if(!trigger.matches("[\\p{L}][\\p{L}’'\\-]{0,47}")){error.setVisibility(View.VISIBLE);(shortcut?k:v).requestFocus();return;}
            if(val.isEmpty()){missing.setVisibility(View.VISIBLE);v.requestFocus();return;}
            if(learned){vault.renameLearned(value,val);}
            else{if(index>=0)vault.remove(g,index);vault.saveItem(g,trigger,val);}ask.close();
        },false);
        // Only a new entry opens the keyboard right away; changing one starts from reading what is there.
        ask.typing(adding?(shortcut?k:v):null).show();
    }
    /** The line that says why a form was not saved: hidden until then, read out when it appears, gone again once its field changes. */
    private TextView refusal(int message,EditText field){
        TextView line=ui.text(getString(message),Type.LABEL,t.negative);line.setVisibility(View.GONE);line.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        field.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){line.setVisibility(View.GONE);}
            @Override public void afterTextChanged(android.text.Editable e){}
        });
        return line;
    }
    /** A field with its name above it, so the field still says what it is for once it holds text. */
    private void labelled(LinearLayout form,String name,EditText field){
        TextView label=ui.text(name,Type.LABEL,t.textSecondary);ui.add(form,label,form.getChildCount()>0?ROW_PAD_V:0);ui.add(form,field,INLINE_GAP);
        label.setLabelFor(field.getId()==View.NO_ID?assignId(field):field.getId());
    }
    private static int assignId(View v){int id=View.generateViewId();v.setId(id);return id;}

    // ---- my details (autofill profile) ---------------------------------------------------------

    /** The rows of the page in their order, with their names (Profile.Field keeps the order of the file instead). */
    private static final Profile.Field[] PROFILE_ROWS={Profile.Field.GIVEN,Profile.Field.MIDDLE,Profile.Field.FAMILY,Profile.Field.COMPANY,Profile.Field.STREET,Profile.Field.HOUSE,
        Profile.Field.EXTRA,Profile.Field.POSTAL,Profile.Field.CITY,Profile.Field.COUNTRY,Profile.Field.EMAIL,Profile.Field.PHONE};
    private static final int[] PROFILE_LABELS={R.string.profile_given,R.string.profile_middle,R.string.profile_family,R.string.profile_company,R.string.profile_street,
        R.string.profile_house,R.string.profile_extra,R.string.profile_postal,R.string.profile_city,R.string.profile_country,R.string.profile_emails,R.string.profile_phones};
    /** How many details are given, for the rows that lead to the page; a dash while the file is unreadable.
     *  Right after the process starts the file may still be loading: the page redraws once it is read (#215). */
    private String profileSummary(){
        Profile profile=Profile.get(this);int n=profile.count();
        if(n<0){if(!profile.failed()){String at=page;profile.read(v->{if(v!=null)runOnUiThread(()->{if(!isDestroyed()&&page.equals(at))draw();});});}return "—";}
        return n==0?getString(R.string.profile_none):Kit.number(n);
    }
    /** The details Satz fills into forms as autofill service: typed or confirmed here only, kept encrypted, deleted here. */
    private void profilePage(){
        Profile profile=Profile.get(this);
        profile.changed=()->body.post(()->{if(page.equals("Personal details"))draw();});
        // The answer "not mine" is written on the entries' own thread; the page follows once it is taken.
        vault.entries.changed=()->body.post(()->{if(page.equals("Personal details")&&!isFinishing())draw();});
        ui.paragraph(body,getString(R.string.profile_detail));
        boolean on=prefs.getBoolean("learn",true)&&prefs.getBoolean("learnEntries",true);
        if(!on)ui.caption(body,getString(R.string.profile_off));
        Profile.Details details=profile.details();
        if(details==null){
            ui.paragraph(body,getString(profile.failed()?R.string.storage_unavailable:R.string.storage_opening));
            // An unreadable file can still be deleted, so the details stay erasable (and can be typed anew afterwards).
            if(profile.failed()){LinearLayout actions=ui.column();ui.add(body,actions,TITLE_TO_CONTENT);
                ui.destructiveButton(actions,getString(R.string.profile_clear),()->confirm(getString(R.string.profile_clear_confirm),profile::clear));}
            return;
        }
        if(profile.unsaved())ui.caption(body,getString(R.string.profile_unsaved));
        // An e-mail address typed on several days may be the writer's own: Satz asks, and only their answer adds it
        // (docs/research/meine-angaben-mehrere.md). One at a time, only while Satz learns personal details and there is room.
        String suggested=on&&details.emails.size()<Profile.MAX_VALUES?vault.entries.suggestion(profile::shows):null;
        if(suggested!=null){
            int days=0;for(EntryMemory.Entry e:vault.entries.entries(EntryMemory.Kind.EMAIL))if(e.text.equals(suggested))days=e.uses;
            ui.sectionLabel(body,getString(R.string.profile_suggest_section));
            ui.row(ui.settingsGroup(body),0,true,suggested,getString(R.string.profile_suggest_detail,days),ui.chevron(),()->suggestion(profile,suggested));
            ui.sectionLabel(body,getString(R.string.profile_values));
        }
        LinearLayout group=ui.settingsGroup(body);
        for(int i=0;i<PROFILE_ROWS.length;i++){
            Profile.Field f=PROFILE_ROWS[i];String label=getString(PROFILE_LABELS[i]);List<String> all=details.all(f);
            String shown=all.isEmpty()?getString(R.string.profile_empty):all.size()==1?all.get(0):getResources().getQuantityString(R.plurals.profile_more,all.size()-1,all.get(0),all.size()-1);
            ui.row(group,0,true,label,shown,ui.chevron(),()->{
                if(!Profile.several(f))editProfile(profile,f,label,all.isEmpty()?"":all.get(0),-1);
                else if(all.size()<2)editProfile(profile,f,getString(single(f)),all.isEmpty()?"":all.get(0),all.isEmpty()?-1:0);
                else profileList(profile,f);
            });
        }
        ui.sectionLabel(body,getString(R.string.profile_service_section));
        LinearLayout service=ui.settingsGroup(body);
        android.view.autofill.AutofillManager autofill=getSystemService(android.view.autofill.AutofillManager.class);
        if(autofill==null||!autofill.isAutofillSupported())ui.statusRow(service,R.drawable.ic_lucide_text_cursor_input,getString(R.string.profile_service),
            getString(R.string.profile_service_unsupported),getString(R.string.feature_off));
        else{
            boolean chosen=autofill.hasEnabledAutofillServices();
            ui.row(service,R.drawable.ic_lucide_text_cursor_input,true,getString(R.string.profile_service),
                getString(chosen?R.string.profile_service_on:R.string.profile_service_off),ui.statusWord(getString(chosen?R.string.privacy_on:R.string.feature_off)),()->{
                    if(chosen)ui.confirm(getString(R.string.profile_service_stop),getString(R.string.profile_service_stop_detail),getString(R.string.profile_service_stop_button),true,
                        ()->{autofill.disableAutofillServices();draw();},getString(android.R.string.cancel));
                    else try{startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).setData(android.net.Uri.parse("package:"+getPackageName())));}
                    catch(ActivityNotFoundException ignored){}
                });
        }
        ui.caption(body,getString(R.string.profile_privacy));
        if(profile.count()>0){LinearLayout actions=ui.column();ui.add(body,actions,TITLE_TO_CONTENT);
            ui.destructiveButton(actions,getString(R.string.profile_clear),()->confirm(getString(R.string.profile_clear_confirm),profile::clear));}
    }
    private static int single(Profile.Field f){return f==Profile.Field.EMAIL?R.string.profile_email:R.string.profile_phone;}
    private static int adding(Profile.Field f){return f==Profile.Field.EMAIL?R.string.profile_add_email:R.string.profile_add_phone;}
    /** The question about a remembered e-mail address: taken, it joins the details; "not mine" stops the question, the entry stays. */
    private void suggestion(Profile profile,String address){
        Kit.Ask ask=ui.ask(getString(R.string.profile_suggest_question),address+"\n\n"+getString(R.string.profile_suggest_explain));
        ask.action(getString(R.string.profile_suggest_decline),Kit.QUIET,()->vault.entries.decline(address));
        ask.action(getString(R.string.profile_suggest_take),Kit.PRIMARY,()->profile.add(Profile.Field.EMAIL,address));
        ask.secure().show();
    }
    /** Several e-mail addresses or phone numbers: the default first, each opens to change it, then the row that adds one. */
    private void profileList(Profile profile,Profile.Field f){
        List<String> all=profile.all(f);
        Kit.Ask ask=ui.ask(getString(f==Profile.Field.EMAIL?R.string.profile_emails:R.string.profile_phones),getString(f==Profile.Field.EMAIL?R.string.profile_emails_detail:R.string.profile_phones_detail));
        for(int i=0;i<all.size();i++){int at=i;
            ask.pad(ui.row(ask.body,0,true,all.get(i),i==0?getString(R.string.profile_default):null,ui.chevron(),()->{ask.close();editProfile(profile,f,getString(single(f)),all.get(at),at);}));}
        if(all.size()<Profile.MAX_VALUES)ask.pad(ui.actionRow(ask.body,0,getString(adding(f)),()->{ask.close();editProfile(profile,f,getString(adding(f)),"",-1);}));
        else ui.add(ask.inset(),ui.text(getString(R.string.profile_full),Type.LABEL,t.textSecondary),0);
        ask.action(getString(R.string.profile_done),Kit.QUIET,null);
        ask.secure().show();
    }
    /** One value to type or change. index is its place among several values (-1: a field with one value, or a value to add). */
    private void editProfile(Profile profile,Profile.Field f,String label,String value,int index){
        Kit.Ask ask=ui.ask(label,null);
        EditText v=field(label,value);v.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Profile.MAX_LENGTH)});
        int text=android.text.InputType.TYPE_CLASS_TEXT;
        v.setInputType(f==Profile.Field.EMAIL?text|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:f==Profile.Field.PHONE?android.text.InputType.TYPE_CLASS_PHONE
            :f==Profile.Field.GIVEN||f==Profile.Field.FAMILY||f==Profile.Field.MIDDLE?text|android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME|android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            :text|android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        ui.add(ask.inset(),v,0);
        boolean several=Profile.several(f);List<String> all=several?profile.all(f):null;
        if(several&&index>=0){
            ask.body.addView(ui.space(INLINE_GAP));
            // With one value the card is the one it always was, plus the way to a second; among several, each can lead or go.
            if(all.size()==1&&all.size()<Profile.MAX_VALUES)ask.pad(ui.actionRow(ask.body,0,getString(f==Profile.Field.EMAIL?R.string.profile_add_more_email:R.string.profile_add_more_phone),
                ()->{ask.close();editProfile(profile,f,getString(adding(f)),"",-1);}));
            if(index>0)ask.pad(ui.actionRow(ask.body,0,getString(R.string.profile_make_default),()->{ask.close();List<String> next=new ArrayList<>(all);next.add(0,next.remove(index));profile.setAll(f,next);}));
            if(all.size()>1)ask.pad(ui.destructiveRow(ask.body,getString(R.string.settings_remove),()->{ask.close();List<String> next=new ArrayList<>(all);next.remove(index);profile.setAll(f,next);}));
        }
        ask.action(getString(android.R.string.cancel),Kit.QUIET,null);
        ask.action(getString(R.string.settings_save),Kit.PRIMARY,()->{
            String typed=v.getText().toString();
            if(!several)profile.set(f,typed);
            else if(index<0)profile.add(f,typed);
            else{List<String> next=new ArrayList<>(all);next.set(index,typed);profile.setAll(f,next);}
        });
        // The card is a window of its own: it shows a personal value and needs the page's capture protection too.
        ask.secure().typing(value.isEmpty()?v:null).show();
    }

    // ---- about ---------------------------------------------------------------------------------

    /** Licence and credit texts shipped in the assets, in the order of R.array.about_notices and about_notice_details. */
    private static final String[] NOTICE_FILES={"SOURCES.txt","VOICE-NOTICES.txt","engine2-tatoeba-credits.txt","Apache-2.0.txt","wordfreq-credits.txt","tatoeba-deu-credits.txt","tatoeba-eng-credits.txt",
        "ORT-LICENSE.txt","ORT-NOTICES.txt","UNICODE-LICENSE.txt","LUCIDE-LICENSE.txt","JETBRAINS-MONO-OFL.txt","INTER-OFL.txt"};
    private static final String NOTICE="Notice:";
    /** A notice page shows its text piece by piece: about this many characters at a time, more as the end of the page comes near. */
    private static final int NOTICE_PIECE=8000,NOTICE_BLOCK=1200,NOTICE_GAP=INLINE_GAP+STACK_TIGHT;
    private int noticeEnd;private boolean noticeDone;private LinearLayout noticeText;
    /** The text is read once, front to back: the reader stays open while its page does, and what was read past the last paragraph shown waits here. */
    private java.io.Reader noticeReader;private String noticeRest="";
    private static int notice(String page){return page.startsWith(NOTICE)?Arrays.asList(NOTICE_FILES).indexOf(page.substring(NOTICE.length())):-1;}
    private void about(){
        String version="0.11.6";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        ui.appHeaderCard(body,"S","Satz",getString(R.string.about_claim),version);
        ui.paragraph(body,getString(R.string.about_version,version));
        LinearLayout setupGroup=ui.settingsGroup(body);
        ui.bareRow(setupGroup,R.drawable.ic_lucide_keyboard,getString(R.string.setup_title),null,()->go(SETUP));
        // What changed with each version: the same texts the card shows once after an update (WhatsNew).
        ui.row(setupGroup,R.drawable.ic_lucide_sparkles,true,getString(R.string.whatsnew_title),getString(R.string.whatsnew_detail),ui.chevron(),()->go(WhatsNew.PAGE));
        // A voluntary donation, plain and quiet below the setup row (maintainer's wish of 2026-12-03: higher up, with a small
        // sign, still unobtrusive). The heart is drawn like every other row sign (Issue #147); the quiet lies in the plain
        // wording and the place, not in a colour of its own. It only hands the address to the browser, the app itself stays
        // without Internet permission.
        ui.row(setupGroup,R.drawable.ic_lucide_heart,true,getString(R.string.about_support),getString(R.string.about_support_detail,android.net.Uri.parse(SUPPORT_URL).getHost()),
            ui.icon(R.drawable.ic_lucide_arrow_up_right,ICON_SMALL,t.textTertiary),this::openSupport);
        // What Satz is built from, by kind (6.27, 6.28): one row per kind that opens its texts in place, closed at first, so
        // the page shows three rows instead of thirteen. Each text row says in a line what it is about and opens it as a page.
        String[] titles=getResources().getStringArray(R.array.about_notices),details=getResources().getStringArray(R.array.about_notice_details);
        int[] labels={R.string.about_group_data,R.string.about_group_software,R.string.about_group_type},
            contents={R.string.about_group_data_detail,R.string.about_group_software_detail,R.string.about_group_type_detail},
            signs={R.drawable.ic_lucide_database,R.drawable.ic_lucide_cpu,R.drawable.ic_lucide_type};int[][] parts={{0,4,2,5,6,1},{7,8,9,3},{10,11,12}};
        ui.sectionLabel(body,getString(R.string.about_notices_title));LinearLayout group=ui.settingsGroup(body);
        for(int part=0;part<parts.length;part++){int kind=part;
            LinearLayout texts=ui.disclosure(group,signs[part],getString(labels[part]),getString(contents[part]),openNotices.contains(kind),on->{if(on)openNotices.add(kind);else openNotices.remove(kind);});
            for(int i:parts[part]){String file=NOTICE_FILES[i];ui.row(texts,0,true,titles[i],details[i],ui.chevron(),()->go(NOTICE+file));}
        }
    }
    /** Which kinds of notices stand open on "About": kept while the app is open, so coming back from a text finds them as left. */
    private final java.util.Set<Integer> openNotices=new java.util.HashSet<>();
    static final String SUPPORT_URL="https://ko-fi.com/satzkeyboard";
    private void openSupport(){
        try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(SUPPORT_URL)).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(ActivityNotFoundException e){Toast.makeText(this,getString(R.string.about_support_no_browser,SUPPORT_URL),Toast.LENGTH_LONG).show();}
    }
    /**
     * One licence or credit text as a page to read (6.27). The files are plain text, some broken at 80 columns, one with
     * a line of 600,000 characters: the page reflows them and builds them piece by piece, so opening the longest costs
     * as little as opening the shortest. Each paragraph is a text of its own, so a screen reader moves through them one by one.
     */
    private void noticePage(){
        String file=NOTICE_FILES[Math.max(0,notice(page))];
        TextView name=ui.subtitle(body,file);Style.type(name,Type.DATA_SMALL);name.setTextColor(t.textTertiary);
        noticeText=ui.column();ui.add(body,noticeText,SECTION_GAP);noticeEnd=0;noticeDone=false;noticeRest="";
        try{noticeReader=new java.io.InputStreamReader(getAssets().open(file),java.nio.charset.StandardCharsets.UTF_8);}catch(java.io.IOException e){noticeDone=true;}
        while(!noticeDone&&noticeEnd<NOTICE_PIECE*2)moreNotice();
        if(noticeText.getChildCount()==0){body.removeView(noticeText);ui.emptyState(ui.card(body),R.drawable.ic_lucide_info,null,getString(R.string.about_notice_missing));return;}
        // Two screens before the end the next piece is added.
        ui.onScroll=y->{if(!noticeDone&&noticeText!=null&&y+ui.scroll.getHeight()*3>=noticeText.getBottom())moreNotice();};
    }
    private void closeNotice(){
        if(noticeReader!=null)try{noticeReader.close();}catch(java.io.IOException ignored){}
        noticeReader=null;noticeRest="";noticeDone=true;
    }
    /** Reads on where the last piece stopped and shows what is complete: whole paragraphs where the text has them, else whole lines. */
    private void moreNotice(){
        if(noticeReader==null){noticeDone=true;return;}
        StringBuilder text=new StringBuilder(noticeRest);boolean ended=false;
        try{
            char[] chars=new char[NOTICE_PIECE];int size=0,count;
            while(size<chars.length){count=noticeReader.read(chars,size,chars.length-size);if(count<0){ended=true;break;}size+=count;}
            for(int i=0;i<size;i++)if(chars[i]!='\r')text.append(chars[i]);
        }catch(java.io.IOException e){ended=true;}
        int cut=ended?text.length():pieceEnd(text);
        String shown=text.substring(0,cut);noticeRest=text.substring(cut);noticeEnd+=cut;
        if(ended)closeNotice();
        // A paragraph follows the one before it at a small distance, at a larger one where the text leaves more than one line empty.
        java.util.regex.Matcher blank=BLANK.matcher(shown);int from=0,gap=0;
        // The piece before ended on a line break and this one starts with another: that was an empty line.
        if(shown.startsWith("\n")&&!blank.lookingAt()){from=1;gap=NOTICE_GAP;}
        blank.reset();
        for(boolean more=true;more;){
            more=blank.find();String paragraph=reflow(shown.substring(from,more?blank.start():shown.length()));
            if(!paragraph.trim().isEmpty()){
                // A list without an empty line in it is cut after whole lines, so no single text grows without end.
                for(int at=0;at<paragraph.length();gap=0){
                    int end=paragraph.indexOf('\n',Math.min(paragraph.length(),at+NOTICE_BLOCK));if(end<0)end=paragraph.length();
                    // Plain line breaking: these texts are long, and balanced lines would cost time and tear lines with long links apart.
                    TextView part=ui.text(paragraph.substring(at,end),Type.BODY_SMALL,t.textSecondary);part.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
                    part.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);ui.add(noticeText,part,noticeText.getChildCount()==0?0:gap);at=end+1;
                }
            }
            if(more){gap=blank.group().chars().filter(ch->ch=='\n').count()>2?SECTION_GAP:NOTICE_GAP;from=blank.end();}
        }
    }
    /** Lines with nothing on them, between two paragraphs. */
    private static final java.util.regex.Pattern BLANK=java.util.regex.Pattern.compile("\\n(?:[ \\t]*\\n)+");
    /**
     * Where the part to show ends when more text follows: before the last empty line, so no paragraph is torn; without
     * one, after the last line break in the second half; without that, after the last space there; never inside a surrogate pair.
     */
    static int pieceEnd(CharSequence text){
        int size=text.length(),last=-1;
        for(java.util.regex.Matcher blank=BLANK.matcher(text);blank.find();)if(blank.start()>0)last=blank.start();
        if(last>0)return last;
        for(int i=size-1;i>=size/2;i--)if(text.charAt(i)=='\n')return i+1;
        for(int i=size-1;i>=size/2;i--)if(text.charAt(i)==' ')return i+1;
        return size>1&&Character.isHighSurrogate(text.charAt(size-1))?size-1:size;
    }
    /**
     * Joins lines that were broken at a fixed column back into paragraphs, so the text wraps at the width of the page.
     * A line continues the one before it when that one reaches the column where such texts break (60 to 100 characters)
     * and neither is an entry of a list: no tab in either (a tab itself becomes a wide space), the next not empty, not a link, not a list item and not a
     * copyright line. The indentation of the joined line goes; everything else, and every blank line, stays as it is.
     */
    static String reflow(String text){
        String[] lines=text.split("\n",-1);StringBuilder out=new StringBuilder(text.length());
        for(int i=0;i<lines.length;i++){
            // A ruled line is drawn for 80 columns and would wrap; a tab between a name and its numbers can shrink to nothing.
            String line=lines[i].replace("\r","").replace('\t','\u2003');if(RULE.matcher(line).matches())line=line.trim().substring(0,12);
            if(i==lines.length-1){out.append(line);break;}
            String next=lines[i+1].trim();
            boolean joins=line.length()>=60&&line.length()<=100&&line.indexOf('\u2003')<0&&!next.isEmpty()&&lines[i+1].indexOf('\t')<0&&!line.trim().startsWith("http")&&!LIST_ITEM.matcher(next).lookingAt();
            if(joins){out.append(line).append(' ');lines[i+1]=next;}else out.append(line).append('\n');
        }
        int end=out.length();while(end>0&&Character.isWhitespace(out.charAt(end-1)))end--;
        return out.substring(0,end);
    }
    private static final java.util.regex.Pattern RULE=java.util.regex.Pattern.compile("\\s*[-=_*~]{12,}\\s*");
    /** How a line starts that begins something new in a licence text and must not be drawn into the paragraph before it. */
    private static final java.util.regex.Pattern LIST_ITEM=java.util.regex.Pattern.compile("https?:|[-*•–]|Copyright|©|\\(c\\)|\\(?[0-9A-Za-z]{1,3}[.)]\\s");
}
