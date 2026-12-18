package ink.satz;

import android.content.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import java.util.*;
import java.util.regex.*;

public final class SatzIME extends InputMethodService {
    /** English only shows every text in English (Lang). */
    private final Lang.Texts texts=new Lang.Texts();
    @Override public android.content.res.Resources getResources(){return texts.of(this,super.getResources());}
    static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*");
    private static final Pattern BREAK=Pattern.compile("[.!?\\n]");
    private final Handler ui=new Handler(Looper.getMainLooper());
    private HandlerThread thread;private Handler worker;private Predictor predictor;
    private Vault vault;private ClipboardManager clipboard;
    Board board;android.content.SharedPreferences prefs;
    final Insights.RuntimeHealth health=new Insights.RuntimeHealth();
    final Dictation dictation=new Dictation(this);
    String composing="",history="",pending="",pendingCtx="",learningContext="";
    boolean restricted,privateMode,numeric,symbols,shift,locked,active,midword,raw;
    /** A text field where a swipe may write a word, even if it asks for no suggestions or learning (a browser's address or search bar): never a password, e-mail address or incognito field. */
    private boolean swipeField;
    /** "Neu in Satz" not read since an update (WhatsNew.unread), checked each time the keyboard shows: Board draws a dot on Settings. */
    boolean newsUnread;
    /** Charakter for this field (Lively or Playful, not protected); null in Classic, so the hooks below cost a null check. */
    CharakterPlay play;
    private List<InlineSuggestion> pendingAutofill; // a response that came before the keyboard view existed
    private String autofillField="";
    private boolean resumed,autoCapital,manualShift,correctableField;
    private boolean restoredSpelling;
    RevisitedWord revisited;
    static final class RevisitedWord {
        final String word,context,following;
        final int start,cursor;
        final boolean selected;
        RevisitedWord(String word,String context,String following,int start,int cursor){
            this(word,context,following,start,cursor,false);
        }
        RevisitedWord(String word,String context,String following,int start,int cursor,boolean selected){
            this.word=word;this.context=context;this.following=following;this.start=start;this.cursor=cursor;
            this.selected=selected;
        }
        boolean same(RevisitedWord other){
            return other!=null&&selected==other.selected&&start==other.start&&cursor==other.cursor&&word.equals(other.word)&&context.equals(other.context)&&following.equals(other.following);
        }
    }
    private RevisitedWord wordAtCursor(InputConnection ic){
        if(secret())return null;
        if(selectionRange)return selectedWord(ic);
        CharSequence text=null;
        int offset=-1,pos=-1;
        if(Build.VERSION.SDK_INT>=31){
            SurroundingText near=ic.getSurroundingText(192,96,0);
            if(near!=null){
                if(near.getSelectionStart()!=near.getSelectionEnd())return null;
                text=near.getText();offset=near.getOffset();pos=near.getSelectionEnd();
            }
        }
        if(text==null||offset<0){
            ExtractedTextRequest request=new ExtractedTextRequest();request.hintMaxChars=288;request.hintMaxLines=4;
            ExtractedText near=ic.getExtractedText(request,0);
            if(near!=null&&near.text!=null&&near.startOffset>=0){
                if(near.selectionStart!=near.selectionEnd)return null;
                int cursor=near.selectionEnd;
                if(cursor<0||cursor>near.text.length())return null;
                int left=Math.max(0,cursor-192);
                text=near.text.subSequence(left,Math.min(near.text.length(),cursor+96));
                offset=near.startOffset+left;pos=cursor-left;
            }else{
                // Older editor bridges sometimes implement only the relative text queries.
                // Cross-check the absolute cursor before passing a region back to the editor.
                int cursor=expected>=0?expected:selection;
                if(cursor<0||cursor>2048)return null;
                CharSequence left=ic.getTextBeforeCursor(cursor+1,0),right=ic.getTextAfterCursor(96,0);
                CharSequence selected=ic.getSelectedText(0);
                if(left==null||left.length()!=cursor||right==null||selected!=null&&selected.length()>0)return null;
                pos=Math.min(192,cursor);offset=cursor-pos;
                text=left.subSequence(offset,cursor).toString()+right;
            }
        }
        if(offset<0||pos<0||pos>text.length())return null;
        Matcher m=WORD.matcher(text);
        while(m.find()){
            if(m.start()>pos)break;
            if(m.end()<pos||m.end()-m.start()>63||m.start()==0&&offset>0)continue;
            String word=m.group(),context=contextOf(text.subSequence(0,m.start()).toString());
            int start=offset+m.start(),end=m.end();
            while(end<text.length()&&(text.charAt(end)==' '||text.charAt(end)=='\t'))end++;
            String following="";
            if(end>m.end()&&m.find(end)&&m.start()==end&&(m.end()<text.length()||text.length()-pos<96))
                following=Predictor.norm(m.group());
            return new RevisitedWord(word,context,following,start,offset+pos);
        }
        return null;
    }
    private RevisitedWord selectedWord(InputConnection ic){
        int start=Math.min(selectionStart,selection),length=Math.max(selectionStart,selection)-start;
        if(start<0||length<1||length>63)return null;
        CharSequence value=ic.getSelectedText(0);
        if(value==null||value.length()!=length||!WORD.matcher(value).matches())return null;
        CharSequence before=ic.getTextBeforeCursor(192,0),after=ic.getTextAfterCursor(96,0);
        if(before==null||after==null||before.length()<Math.min(start,192))return null;
        // Check the whole token, including apostrophes and combining marks at either edge.
        String around=before.toString()+value+after;
        Matcher words=WORD.matcher(around);
        do{if(!words.find())return null;}while(words.end()<=before.length());
        if(words.start()!=before.length()||words.end()!=before.length()+length)return null;
        String following="";
        int next=words.end();
        while(next<around.length()&&(around.charAt(next)==' '||around.charAt(next)=='\t'))next++;
        if(next>words.end()&&words.find(next)&&words.start()==next&&(words.end()<around.length()||after.length()<96))
            following=Predictor.norm(words.group());
        return new RevisitedWord(value.toString(),contextOf(before.toString()),following,start,selection,true);
    }
    private String editedFrom="";
    private int editedWordStart=-1;
    /** Cursor right after a space that an accepted suggestion added; Space there is not doubled. */
    private int autoSpaceEnd=-1;
    /**
     * Cursor right after a space that punctuation may take the place of: one Satz wrote itself (behind a chosen suggestion or
     * entry, at the end of an automatic correction, after glued punctuation) or one typed by hand right after a word typed
     * in one go. Punctuation typed right there swaps with that space ("gut ." becomes "gut. "); not once the cursor has
     * moved or anything else was typed, and not after a word taken up again with Delete, so Delete and Space keep "gut .".
     */
    private int ownSpaceEnd=-1;
    /** Cursor right after punctuation that swapped with a space (glueMark, one mark or a run like "...", plus space); Delete right there gives back the typed order. */
    private int glueEnd=-1;private String glueMark="";private boolean glueSpaced;
    /** Cursor right after a swap given back by Delete (" ." again): a further Delete there lets the space take the next mark. */
    private int reglue=-1;
    /** Cursor between a replaced word and its space, should an editor report it inside the batch (SPACE_IN_BATCH); that report is Satz's own. */
    private int halfway=-1;
    private boolean reusedUndoSpace;
    private org.json.JSONObject countedCorrectionDay;
    boolean addressField,optionalFieldSuggestions,addressSuggestions;
    /** Whole entries (docs/research/eintraege-lernen.md): the kind of entry this field takes, whether it may be
     *  learned here, the stay in the field (its text as last seen, kept in memory only, handed to EntryMemory when the field is
     *  left if it was typed, not filled from outside), and the entries offered in the strip. */
    private EntryMemory.Kind entryKind;private boolean entryLearning,entryWasPrivate;private String entryFieldName;private int entryFieldId;
    private final EntryMemory.Visit entryVisit=new EntryMemory.Visit();
    /** When Satz last changed the editor (uptime). A change of the field's text long after that came from outside. */
    private volatile long ownEditAt;private static final long OWN_EDIT_MS=1000;
    /** Undo and Redo of Satz's own edits, in memory only (EditTrack, EditHistory). */
    final EditTrack track=new EditTrack();
    /** Locking the screen forgets every Undo history. */
    private final android.content.BroadcastReceiver screenOff=new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context c,Intent i){track.clear();if(board!=null)board.paintStrip();}
    };
    private volatile Own ownWrapper;
    private final Set<String> entryOffers=new HashSet<>();
    private volatile SpaceCorrection spelling;
    private volatile boolean destroyed;
    private String undoLiteral="",undoWritten="",confirmedWrong="",confirmedRight="";
    private int undoEnd=-1;
    private void clearUndo(){autoSpaceEnd=-1;ownSpaceEnd=-1;glueEnd=-1;reglue=-1;countedCorrectionDay=null;undoLiteral="";undoWritten="";undoEnd=-1;}
    private String editorText="";
    private int selectionStart=-1,selection=-1,expected=-1;private volatile int revision;
    /** How long a cursor move the keyboard did not expect waits before it is checked against the live cursor (externalSelection). */
    private static final int SELECTION_CHECK_MS=22;
    private boolean listening;private boolean clipProtected;private long seenClip,started=System.currentTimeMillis();private Runnable queued;
    private final Runnable sync=this::syncEditor;
    private boolean selectionRange;
    private static final class WordTap {
        final int index;
        final TouchTap tap;
        String intendedKey;
        WordTap(int index,TouchTap tap){this.index=index;this.tap=tap;}
    }
    private List<WordTap> wordTaps=new ArrayList<>();
    // Tap positions of the word being typed, only in memory, for the touch decoder in the strip.
    float[] tapPoint;private List<float[]> decoderTaps=new ArrayList<>();private String decoderWord="";
    // Personal key centres for the decoder, rebuilt at a word start when the touch histograms or the keyboard profile changed.
    int tapRowWidth;private TouchModel touchModel;private String touchModelProfile="";private long touchModelRevision=-1;
    // The model belongs to the keyboard, not to the row of the tapped key, so it is looked up by a top-row key's profile.
    // With learning or everyday collection switched off the decoder gets no model.
    private void refreshTouchModel(){
        if(tapRowWidth<=0||!prefs.getBoolean("touchEverydayStats",true)||!prefs.getBoolean("learn",true)){touchModel=null;touchModelProfile="";return;}
        LetterGeometry keys=LetterGeometry.of(de(),de()&&prefs.getBoolean("umlautKeys",false));
        String profile=touchProfile(Math.round(tapRowWidth*LetterGeometry.LETTER_WEIGHT/keys.top.totalWeight()));long revision=vault.touchRevision();
        if(revision==touchModelRevision&&profile.equals(touchModelProfile))return;
        touchModel=vault.touchModel(profile);touchModelProfile=profile;touchModelRevision=revision;
    }
    private void clearDecoder(){decoderTaps=new ArrayList<>();decoderWord="";}
    // ---- Satz-Check (plan A1, maintainer's choice B of 2026-12-16) ----
    /** The words of the sentence being typed with their taps, in memory only, dropped when the sentence is checked. */
    private final List<SentenceCheck.Word> checkWords=new ArrayList<>();
    /** The checked sentence offered in the strip: the text before the cursor it replaces, what it writes, and per word
     *  {on screen, checked} for the strip; at is the cursor it was offered for. */
    static final class SentenceOffer{
        final String old,fresh;final String[][] words;final int at;
        SentenceOffer(String old,String fresh,String[][] words,int at){this.old=old;this.fresh=fresh;this.words=words;this.at=at;}
        /** At least one word reads differently on screen: an offer with nothing to see is never shown (QA of #591). */
        boolean changes(){for(String[] w:words)if(!w[0].equals(w[1]))return true;return false;}
    }
    SentenceOffer sentenceOffer;private int checkTicket;
    /** The history keeps only what changed ("r" → "t"), so Undo would leave the cursor inside the text the tap replaced: note how
     *  far its end (where the cursor stands now) is behind that step, and Undo and Redo of it put the cursor back there (#595, #584). */
    private void noteTail(int end,int written,boolean sentence){
        EditHistory h=track.history();EditHistory.Step s=h==null?null:h.newest();if(s==null)return;
        int behind=end-(s.at+s.inserted.length());
        if(behind>0&&behind<=written){s.tail=behind;s.tailFor=s.inserted;s.sentence=sentence;}
    }
    private boolean checkable(){return correctableField&&!secret()&&!privateMode&&!restricted&&!raw&&prefs.getBoolean("autocorrect",true);}
    /** A word typed in one go was finished: its letters, taps and what now stands for it. */
    private void noteCheckWord(String typed,String written){
        if(!checkable())return;
        List<float[]> taps=decoderWord.equals(typed)&&decoderTaps.size()==typed.length()?new ArrayList<>(decoderTaps):null;
        if(checkWords.size()>=SentenceCheck.MAX_WORDS)checkWords.remove(0);
        checkWords.add(new SentenceCheck.Word(typed,taps,written));
    }
    /** The offer while it still stands where it was made: nothing typed since, the cursor where it was. */
    SentenceOffer sentenceOffer(){
        SentenceOffer o=sentenceOffer;if(o==null)return null;
        if(!active||!composing.isEmpty()||!checkable()||selectionRange||!o.changes()||(expected>=0?expected:selection)!=o.at){sentenceOffer=null;return null;}
        return o;
    }
    void dismissSentenceOffer(){sentenceOffer=null;checkTicket++;if(board!=null)board.paintStrip();}
    /** Leaving the field or the keyboard, private input, Satz-Check switched off: the sentence's words and taps leave memory and
     *  no check still running may show its result (#598). */
    private void forgetSentence(){checkWords.clear();sentenceOffer=null;checkTicket++;}
    /** A sentence just ended (its mark and the space after it are written): check it on the worker, offer the result if any. */
    private void checkSentence(InputConnection ic){
        List<SentenceCheck.Word> recorded=new ArrayList<>(checkWords);checkWords.clear();sentenceOffer=null;final int ticket=++checkTicket;
        SpaceCorrection model=spelling;
        if(!checkable()||recorded.isEmpty()||model==null||!vault.ready||worker==null)return;
        CharSequence b=ic.getTextBeforeCursor(SENTENCE_READ,0);if(b==null)return;final String before=b.toString();
        int end=before.length();while(end>0&&Character.isWhitespace(before.charAt(end-1)))end--;
        int body=end;while(body>0&&".!?…".indexOf(before.charAt(body-1))>=0)body--;
        if(body==end||end==before.length())return;
        int start=body;while(start>0&&"\n.!?…".indexOf(before.charAt(start-1))<0)start--;
        if(start==0&&before.length()>=SENTENCE_READ)return;   // the sentence may begin before what was read
        while(start<body&&Character.isWhitespace(before.charAt(start)))start++;
        Matcher m=WORD.matcher(before.substring(start,body));List<int[]> spans=new ArrayList<>();
        while(m.find())spans.add(new int[]{start+m.start(),start+m.end()});
        int n=spans.size();if(n==0||n>SentenceCheck.MAX_WORDS)return;
        // The words on screen take the recorded ones from the end that still read the same; any other word stays as it is.
        List<SentenceCheck.Word> words=new ArrayList<>();int r=recorded.size()-1;boolean tapped=false;
        for(int i=n-1;i>=0;i--){
            String t=before.substring(spans.get(i)[0],spans.get(i)[1]);
            if(r>=0&&recorded.get(r).screen.equals(t)){SentenceCheck.Word w=recorded.get(r--);words.add(0,w);tapped|=w.taps!=null;}
            else words.add(0,new SentenceCheck.Word(null,null,t));
        }
        if(!tapped)return;
        final int at=expected>=0?expected:selection;final boolean german=de(),umlauts=german&&prefs.getBoolean("umlautKeys",false);final int end_=end,start_=start;
        worker.post(()->{
            Predictor p=predictor;if(p==null||ticket!=checkTicket)return;
            String[] out;try{out=new SentenceCheck(model,p).check(words,german,umlauts);}catch(RuntimeException e){return;}
            if(out==null)return;
            // The sentence in pieces for the strip: the text between the words as it is, each word {on screen, checked}.
            int first=-1;StringBuilder fresh=new StringBuilder();List<String[]> shown=new ArrayList<>();String[] checked=new String[n];int gap=start_;
            for(int i=0;i<n;i++){
                String screen=words.get(i).screen;checked[i]=out[i]==null?screen:SentenceCheck.shaped(model,out[i],screen);
                if(!checked[i].equals(screen)&&first<0)first=i;
                String between=before.substring(gap,spans.get(i)[0]);if(!between.isEmpty())shown.add(new String[]{between,between});
                shown.add(new String[]{screen,checked[i]});gap=spans.get(i)[1];
            }
            String tail=before.substring(gap,end_);if(!tail.isEmpty())shown.add(new String[]{tail,tail});
            if(first<0)return;   // the changes read as the screen does (a capital form, say): nothing to offer
            int from=spans.get(first)[0],last=from;
            for(int i=first;i<n;i++){fresh.append(before,last,spans.get(i)[0]).append(checked[i]);last=spans.get(i)[1];}
            fresh.append(before.substring(last));
            final SentenceOffer offer=new SentenceOffer(before.substring(from),fresh.toString(),shown.toArray(new String[0][]),at);
            ui.post(()->{
                if(ticket!=checkTicket||!active||!composing.isEmpty()||!checkable())return;
                InputConnection f=getCurrentInputConnection();if(f==null)return;
                CharSequence now=f.getTextBeforeCursor(offer.old.length()+1,0);
                if(now==null||!now.toString().endsWith(offer.old)||(expected>=0?expected:selection)!=offer.at)return;
                sentenceOffer=offer;countActivity(Vault.ActivityCount.CHECK_OFFERED);if(board!=null)board.paintStrip();
            });
        });
    }
    /** The tap on the checked sentence: the text it replaces is checked once more, then replaced in one edit (Undo takes it back). */
    void useSentenceOffer(SentenceOffer o){
        sentenceOffer=null;checkTicket++;InputConnection ic=getCurrentInputConnection();
        int cursor=expected>=0?expected:selection;
        // The cursor the offer was made for, read from the editor now and not only as last reported: an editor that wrote before
        // the sentence while a move waits to be read would otherwise have the old place replaced (#597).
        if(ic==null||!checkable()||!selectionSettled()||cursor!=o.at||!cursorAt(ic,o.at,o.old)){if(board!=null)board.paintStrip();return;}
        ic.beginBatchEdit();
        try{
            if(ic.setComposingRegion(cursor-o.old.length(),cursor)){
                EditHistory.Kind was=track.kind(EditHistory.Kind.CORRECT);boolean done;try{done=ic.commitText(o.fresh,1);}finally{track.kind(was);}
                if(done){moved(o.fresh.length()-o.old.length());noteTail(cursor-o.old.length()+o.fresh.length(),o.fresh.length(),true);learnTakenSentence(o);countActivity(Vault.ActivityCount.CHECK_TAKEN);}else ic.finishComposingText();
            }
        }finally{ic.endBatchEdit();}
        refreshEditor(ic);predict();
    }
    /** A taken sentence counts as a word chosen in the strip for each word it changed (maintainer's choice of 2026-12-18): the
     *  slip and its repair go to the learned repairs under their usual rule (Vault.practiceError), today's count of the slip as a
     *  typed word goes again and one still waiting is not counted, so a slip the Satz-Check fixes again and again never becomes a
     *  word of one's own. */
    private void learnTakenSentence(SentenceOffer o){
        SpaceCorrection model=spelling;
        if(secret()||!prefs.getBoolean("learn",true)||model==null)return;
        long day=Vault.day();List<String[]> taught=new ArrayList<>();
        for(String[] w:o.words){
            // A known word the check changed for its context is no slip of the keys and never a word of one's own to keep out
            // (review of #613): as everywhere else, only unknown words are learned as slips.
            if(w[0].equals(w[1])||!WORD.matcher(w[0]).matches()||model.known(w[0]))continue;
            vault.practiceError(w[0],w[1],day);vault.unobserveToday(w[0],day);taught.add(new String[]{w[0],w[1]});
            String slip=Predictor.norm(w[0]);
            if(Predictor.norm(pending).equals(slip)){pending="";pendingCtx="";}
            if(Predictor.norm(observed).equals(slip))dropObservation();
        }
        EditHistory h=track.history();EditHistory.Step step=h==null?null:h.newest();
        if(step!=null&&step.kind==EditHistory.Kind.CORRECT&&!taught.isEmpty())step.taught=taught.toArray(new String[0][]);
    }
    /** The editor's own cursor stands collapsed at at, right after text. */
    private static boolean cursorAt(InputConnection ic,int at,String text){
        ExtractedText now=ic.getExtractedText(new ExtractedTextRequest(),0);
        // Without the editor's own position nothing is written: a shortened text before the cursor cannot tell the place (#597).
        if(now==null||now.text==null)return false;
        return now.selectionStart==now.selectionEnd&&now.startOffset>=0&&now.startOffset+now.selectionEnd==at&&now.selectionEnd>=text.length()&&
            now.selectionEnd<=now.text.length()&&text.contentEquals(now.text.subSequence(now.selectionEnd-text.length(),now.selectionEnd));
    }
    private List<WordTap> pendingWordTaps;
    private long touchGeneration;
    private final SharedPreferences.OnSharedPreferenceChangeListener touchSettings=(p,key)->{
        if("private".equals(key)||"autocorrect".equals(key))forgetSentence();
        if("learn".equals(key)||"private".equals(key)||"touchPersonal".equals(key)||"touchEverydayStats".equals(key)){
            clearTouchDraft();touchModel=null;touchModelProfile="";
        }
        // Private input switched on in Settings while a field stays open: Undo forgets every field's text at once (review B3).
        if("private".equals(key)&&p.getBoolean("private",false))track.clear();
        // Private input or a pause switched in Settings while the keyboard is open (split screen): the keyboard follows at once, not
        // only at the next field (#354). Posted, so a switch the keyboard itself makes (privacy, pausePrivacy, the pause's end) has
        // settled first and finds nothing to do.
        if("private".equals(key)||LearnPause.PREF.equals(key))ui.post(this.privateSync);
        // A design chosen in Settings (same process) shows at once, also while the keyboard is open under the try field.
        if(board!=null&&key!=null&&(KeyboardTheme.PREF_THEME.equals(key)||KeyboardTheme.PREF_ACCENT.equals(key)||KeyboardTheme.PREF_SYSTEM.equals(key)||key.startsWith(KeyboardTheme.MIX_PREFS)))board.render();
        // Typing languages chosen in Settings: the keyboard's texts follow at once, the lexicon on the prediction worker.
        // Posted: every listener of this change, Lang.Texts among them, has run before the board draws its texts again (review N1 of #209).
        if(Lang.PREF.equals(key)){ui.post(()->{if(board!=null)board.render();});if(worker!=null)worker.post(this::loadModel);}
    };
    /** externalSelection is posted and has not run: a move the keyboard did not make may be waiting to be checked (#294). */
    private boolean selectionCheck;
    /** No moved cursor or selection is waiting to be read: what the strip shows still belongs where the cursor is (#561). */
    boolean selectionSettled(){return !selectionCheck;}
    /** Where the cursor or selection is now, as one number, to see whether it moved during a press. */
    long selectionNow(){return ((long)selectionStart<<32)^(selection&0xffffffffL);}
    private final Runnable externalSelection=()->{
        selectionCheck=false;if(!active)return;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        if(!selectionRange&&selection==expected)return;
        int revising=keepRevision();ic.finishComposingText();invalidatePending();revisionStart=revising;expected=-1;syncEditor();
    };
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener=this::captureClip;
    final Runnable settingsChanged=()->{if(active){predict();}};
    @Override public void onCreate(){
        super.onCreate();Insights.current=health;prefs=getSharedPreferences("preferences",MODE_PRIVATE);vault=Vault.get(this);
        prefs.registerOnSharedPreferenceChangeListener(touchSettings);
        vault.listeners.add(settingsChanged);vault.listeners.add(clipReady);clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        thread=new HandlerThread("Satz prediction",android.os.Process.THREAD_PRIORITY_BACKGROUND);thread.start();worker=new Handler(thread.getLooper());
        worker.post(this::loadModel);
        android.content.IntentFilter off=new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,off,android.content.Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenOff,off);
        track.allowed=()->!secret();
        // The history listens from the start, not only once the keyboard was first shown after a restart of its process.
        listen();
    }
    /**
     * On the prediction worker: the lexicon and the neural model, for the typing languages chosen (Lang). Runs again when
     * they change; the new index replaces the old one in the memory (the lexicon's words and ids are the same).
     */
    private void loadModel(){try{
            boolean english=Lang.englishOnly(prefs);
            if(predictor!=null){if(predictor.englishOnly()==english)return;predictor.close();}
            predictor=new Predictor(this,english);SpaceCorrection model=predictor.spellModel();java.util.function.ToIntFunction<String> index=predictor::lexiconId;
            lexicon=index;vault.memory.lexicon(index);if(destroyed)vault.memory.release(index);
            ui.post(()->{if(!destroyed){spelling=model;vault.setSpelling(model);if(active)predict();}});
            predictor.enableNeural(this,String.valueOf(getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode()));updatePredictionHealth();ui.post(()->{if(active)predict();});
        }catch(Exception ignored){health.prediction=Insights.RuntimeHealth.Prediction.UNAVAILABLE;}
    }
    private void updatePredictionHealth(){
        health.prediction=predictor.neural()?Insights.RuntimeHealth.Prediction.HYBRID:Insights.RuntimeHealth.Prediction.LEXICAL;
    }
    /** QWERTZ, the German layout; never with the typing language English only, which is always QWERTY (maintainer, 05.12.2026). */
    boolean de(){return !englishOnly()&&prefs.getString("layout","QWERTZ").equals("QWERTZ");}
    boolean englishOnly(){return Lang.englishOnly(prefs);}
    // The stored switch also counts, in case Settings changed it before the listener ran.
    boolean secret(){return restricted||privateMode||prefs.getBoolean("private",false);}
    boolean practiceEditor(){
        EditorInfo editor=getCurrentInputEditorInfo();
        return editor!=null&&getPackageName().equals(editor.packageName)&&"ink.satz.practice".equals(editor.privateImeOptions);
    }
    String touchProfile(int width){
        int widthDp=Math.round(width/getResources().getDisplayMetrics().density);
        return (de()?"DE":"EN")+(de()&&prefs.getBoolean("umlautKeys",false)?"+":"")+"/"+
            profileHeight()+"/"+getResources().getConfiguration().orientation+"/"+Math.round(widthDp/4f);
    }
    /** Height in a touch profile: the portrait setting, as profiles have always been named, so learned landscape profiles keep
     *  their name at the 35 dp landscape had before its setting existed. Any other landscape height is "L" plus its dp, a name no
     *  earlier profile has, so taps on other key sizes never join a calibration learned at 35 dp. */
    private String profileHeight(){
        int land=prefs.getInt("heightLand",35);
        boolean turned=getResources().getConfiguration().orientation==2;
        // A large screen keeps the portrait height when turned (Board.height): "T" plus its dp, a name no earlier profile has, since
        // its landscape taps were learned on 35 dp keys under the portrait height's name (inner fold screen, same width as before).
        // Split keys (Board.split) are typed with the thumbs: "S" plus its dp, so their taps learn apart from the joined keys.
        if(turned&&Board.large(this))return (Board.split(this,prefs)?"S":"T")+prefs.getInt("height",46);
        return turned&&land!=35?"L"+land:String.valueOf(prefs.getInt("height",46));
    }
    private boolean touchLearning(){
        return active&&!privateMode&&!prefs.getBoolean("private",false)&&prefs.getBoolean("learn",true);
    }
    // Practice calibration needs its own switch. Everyday taps are learned by default, never in protected fields.
    private boolean everydayTouch(){
        return touchLearning()&&!secret()&&correctableField&&prefs.getBoolean("touchEverydayStats",true);
    }
    boolean canCaptureTouch(){
        return touchLearning()&&prefs.getBoolean("touchPersonal",false)&&practiceEditor()||everydayTouch();
    }
    private void clearTouchDraft(){
        wordTaps.clear();pendingWordTaps=null;
    }
    // Personal engine, stage 0 (docs/research/persoenlichkeits-engine.md): a finished word waits like `pending` until the
    // next word confirms it, then its counts go to the memory. Nothing here changes what the strip or Space do.
    private WordMemory.Field field=WordMemory.Field.OTHER;
    /** This keyboard's lexicon as handed to the memory; released again when the keyboard goes. */
    private volatile java.util.function.ToIntFunction<String> lexicon;
    private String observed="",observedCue,restoredWord="";private WordMemory.Origin observedOrigin=WordMemory.Origin.TYPED;private int[] observedShadow;
    /** The strip at 0, 1 and 2 typed letters of the current word: its typed prefix, the first three shown, the first three of the general model. */
    private final String[] shadowPrefix=new String[3];
    private final List<List<String>> shadowShown=new ArrayList<>(Arrays.asList(null,null,null)),shadowGeneral=new ArrayList<>(Arrays.asList(null,null,null));
    private boolean memoryLearning(){return !secret()&&prefs.getBoolean("learn",true)&&!practiceEditor();}
    /** Shadow counters are daily sums, so they follow the opt-in for daily learning activity (off by default). */
    private boolean shadowCounting(){return prefs.getBoolean("activityCounts",false);}
    /** The word before the one being finished: the last learned cue, the sentence start, or null when unknown (after a comma, a jump). */
    private String memoryCue(String context){String last=Vault.last(context);return !last.isEmpty()?last:history.isEmpty()?WordMemory.START:null;}
    private void stageObservation(String word,String cue,WordMemory.Origin origin){
        observed=memoryLearning()&&word!=null?word:"";observedCue=cue;observedOrigin=origin;
        observedShadow=observed.isEmpty()?null:shadowOutcome(Predictor.norm(observed));clearShadow();
    }
    private void commitObservation(){
        if(!observed.isEmpty()&&memoryLearning()&&!vault.knownMistake(observed)){
            vault.memory.observe(observedCue,observed,observedOrigin,field);
            if(observedShadow!=null&&shadowCounting())vault.memory.countShadow(Vault.day(),observedShadow);
        }
        dropObservation();
    }
    private void dropObservation(){observed="";observedCue=null;observedShadow=null;}
    private void clearShadow(){for(int k=0;k<3;k++){shadowPrefix[k]=null;shadowShown.set(k,null);shadowGeneral.set(k,null);}}
    private void recordShadow(String prefix,List<String> shown,List<String> general){
        String p=Predictor.norm(prefix);if(p.length()>2||!memoryLearning()||!shadowCounting())return;
        shadowPrefix[p.length()]=p;shadowShown.set(p.length(),firstThree(shown));shadowGeneral.set(p.length(),firstThree(general));
    }
    private static List<String> firstThree(List<String> words){List<String> out=new ArrayList<>(3);for(String w:words){if(out.size()==3)break;out.add(Predictor.norm(w));}return out;}
    /** Per typed-letter count 0, 1, 2: was the finished word among the first three with personal learning, without, in both, in neither (-1: no strip seen). */
    private int[] shadowOutcome(String word){
        int[] out={-1,-1,-1};
        for(int k=0;k<3;k++){
            if(shadowShown.get(k)==null||word.length()<=k||!word.startsWith(shadowPrefix[k]))continue;
            boolean shown=shadowShown.get(k).contains(word),general=shadowGeneral.get(k).contains(word);
            out[k]=shown&&general?WordMemory.BOTH:general?WordMemory.GENERAL:shown?WordMemory.PERSONAL:WordMemory.NEITHER;
        }
        return out;
    }
    private static WordMemory.Field fieldOf(EditorInfo e){
        int type=e.inputType,v=type&InputType.TYPE_MASK_VARIATION,action=e.imeOptions&EditorInfo.IME_MASK_ACTION;
        if(action==EditorInfo.IME_ACTION_SEARCH||v==InputType.TYPE_TEXT_VARIATION_FILTER)return WordMemory.Field.SEARCH;
        if(v==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE)return WordMemory.Field.CHAT;
        if(v==InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT||v==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE)return WordMemory.Field.MAIL;
        if(action==EditorInfo.IME_ACTION_SEND)return WordMemory.Field.CHAT;
        return (type&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0?WordMemory.Field.NOTE:WordMemory.Field.OTHER;
    }
    private boolean touchDraftIsCurrent(){
        long generation=vault.touchGeneration();
        boolean enabled=everydayTouch();
        if(generation!=touchGeneration||!enabled){
            clearTouchDraft();
            touchGeneration=generation;
        }
        return enabled;
    }
    private void confirmTouchWord(){
        if(!touchDraftIsCurrent()||pendingWordTaps==null)return;
        for(WordTap sample:pendingWordTaps){
            if(sample.intendedKey==null)continue;
            int bin=sample.tap.binFor(sample.intendedKey);
            if(bin>=0)vault.recordTouchBin(sample.tap.profile,sample.intendedKey,bin);
        }
        pendingWordTaps=null;
    }
    private void stageTouchWord(String typed,String accepted){
        if(!touchDraftIsCurrent()||wordTaps.isEmpty())return;
        // A completion can confirm a typed prefix. Rewrites of a different length have
        // ambiguous tap positions. Only a single substitution can relabel a tap.
        boolean prefix=accepted.regionMatches(true,0,typed,0,typed.length());
        boolean aligned=(prefix||typed.length()==accepted.length())&&WORD.matcher(typed).matches()&&WORD.matcher(accepted).matches();
        int differences=0;
        if(aligned&&!prefix)for(int i=0;i<typed.length();i++){
            if(Character.toLowerCase(typed.charAt(i))!=Character.toLowerCase(accepted.charAt(i)))differences++;
        }
        for(WordTap sample:wordTaps){
            sample.intendedKey=null;
            if(!aligned)continue;
            char letter=Character.toLowerCase(accepted.charAt(sample.index));
            if(differences<=1||letter==Character.toLowerCase(typed.charAt(sample.index)))
                sample.intendedKey=String.valueOf(letter);
        }
        pendingWordTaps=wordTaps;
        wordTaps=new ArrayList<>();
    }
    String resolveTap(String physical,String neighbor,int step,double dx,int width){
        boolean personal=prefs.getBoolean("touchPersonal",false)&&prefs.getBoolean("learn",true)&&!privateMode;
        boolean contextual=prefs.getBoolean("touchContext",false);
        if(!personal&&!contextual)return physical;
        String profile="";
        if(personal)profile=touchProfile(width);
        if(secret()||!active||!correctableField||addressField||midword||resumed||revisited!=null||selectionRange||
                restoredSpelling||shift||locked||neighbor.isEmpty()||Math.abs(dx)<.36||Math.abs(dx)>.5)return physical;
        double literalDistance=dx-(personal?vault.touchBias(profile,physical):0);
        double nextDistance=dx-step-(personal?vault.touchBias(profile,neighbor):0);
        double advantage=contextual&&spelling!=null?spelling.touchAdvantage(composing,physical,neighbor):0;
        return literalDistance*literalDistance-nextDistance*nextDistance+advantage>0?neighbor:physical;
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    /** Split keys on a tablet leave the room between their halves to the app (Board.insets); otherwise the system's insets. */
    @Override public void onComputeInsets(Insets out){super.onComputeInsets(out);if(board!=null)board.insets(out);}
    /** Every editor change Satz makes goes through this wrapper, which notes the time; reading passes through unchanged. */
    @Override public InputConnection getCurrentInputConnection(){
        InputConnection ic=super.getCurrentInputConnection();if(ic==null)return null;
        Own wrapper=ownWrapper;if(wrapper!=null&&wrapper.target==ic)return wrapper;
        // One wrapper per editor connection, so comparing connections (Dictation) still works.
        synchronized(this){wrapper=ownWrapper;if(wrapper==null||wrapper.target!=ic)ownWrapper=wrapper=new Own(ic);return wrapper;}
    }
    private final class Own extends InputConnectionWrapper {
        final InputConnection target;
        Own(InputConnection target){super(target,false);this.target=target;}
        private void mark(){ownEditAt=SystemClock.uptimeMillis();}
        @Override public boolean beginBatchEdit(){mark();return super.beginBatchEdit();}
        // Each edit is also noted for Undo and Redo (EditTrack) just before it goes to the editor; reading is not.
        @Override public boolean commitText(CharSequence t,int p){mark();track.commit(target,t,p);return super.commitText(t,p);}
        @Override public boolean setComposingText(CharSequence t,int p){mark();track.compose(target,t,p);return super.setComposingText(t,p);}
        @Override public boolean setComposingRegion(int a,int b){mark();track.composeRegion(a,b);return super.setComposingRegion(a,b);}
        @Override public boolean finishComposingText(){mark();track.finishComposing();return super.finishComposingText();}
        @Override public boolean deleteSurroundingText(int a,int b){mark();track.delete(target,a,b);return super.deleteSurroundingText(a,b);}
        @Override public boolean deleteSurroundingTextInCodePoints(int a,int b){mark();track.lost();return super.deleteSurroundingTextInCodePoints(a,b);}
        @Override public boolean sendKeyEvent(KeyEvent e){mark();if(e.getAction()==KeyEvent.ACTION_DOWN)track.lost();return super.sendKeyEvent(e);}
        @Override public boolean commitCompletion(CompletionInfo c){mark();track.lost();return super.commitCompletion(c);}
        @Override public boolean commitCorrection(CorrectionInfo c){mark();return super.commitCorrection(c);}
        @Override public boolean performContextMenuAction(int id){mark();track.lost();return super.performContextMenuAction(id);}
        @Override public boolean setSelection(int a,int b){mark();track.select(a,b);return super.setSelection(a,b);}
        @Override public boolean commitContent(InputContentInfo c,int f,Bundle o){mark();track.lost();return super.commitContent(c,f,o);}
    }
    @Override public View onCreateInputView(){board=new Board(this);board.stage(play);if(pendingAutofill!=null){board.autofill(pendingAutofill);pendingAutofill=null;}return board.root;}
    @Override public void onStartInput(EditorInfo e,boolean restarting){
        LearnPause.expire(prefs,System.currentTimeMillis());textUndo.clear(); // an hour of private input that ran out is over before the field is read (#323)
        keepRevision();trackRevision(null); // a restart without onFinishInput also leaves the word
        // A restart of the same field (the app or autofill set its text) is not leaving it: no half-typed entry is handed over.
        // A restart with another kind or another field is (Chrome moves between form fields this way).
        boolean leaving=!restarting||entryKindOf(e)!=entryKind||e.fieldId!=entryFieldId||!Objects.equals(e.fieldName,entryFieldName);
        if(leaving)finishEntry();super.onStartInput(e,restarting);dictation.leave(false);invalidatePending();
        int type=e.inputType,cls=type&InputType.TYPE_MASK_CLASS,v=type&InputType.TYPE_MASK_VARIATION;
        raw=type==InputType.TYPE_NULL;numeric=cls==InputType.TYPE_CLASS_NUMBER||cls==InputType.TYPE_CLASS_PHONE||cls==InputType.TYPE_CLASS_DATETIME;
        boolean prose=(type&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0||v==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE||
            v==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE;
        restricted=raw||numeric||cls!=InputType.TYPE_CLASS_TEXT||
            v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
            v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS||
            v==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS||v==InputType.TYPE_TEXT_VARIATION_URI||
            (!prose&&(type&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)!=0)||(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0||
            passwordHint(e.hintText); // a password known only by its hint learns and suggests nothing either (#566)
        addressField=cls==InputType.TYPE_CLASS_TEXT&&v==InputType.TYPE_TEXT_VARIATION_URI;offerless=passwordField(e);
        // Browsers mark their address and search bar as a web address that asks for no suggestions (#310). A swipe there writes
        // the word like a tap would; nothing is learned or counted, because the field stays restricted (secret()).
        swipeField=cls==InputType.TYPE_CLASS_TEXT&&!raw&&!passwordField(e)&&v!=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS&&
            v!=InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS&&(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0;
        // For a clip copied with the keyboard hidden only what protects the copied content counts: a password or a field that asks
        // not to learn (an incognito tab). A browser page without a focused field is TYPE_NULL and would otherwise block every copy.
        clipProtected=cls==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)||
            (cls==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD)||(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
        // Chips of the last field never stay for the next one. A new start of the same field (a cold keyboard often gets two) keeps
        // the chips and any drawing still under way. Chrome and WebView give every field of a page the same fieldId, so name, type,
        // hint and label join the key; it stays in memory only.
        String autofillField=e.packageName+"/"+e.fieldId+"/"+e.fieldName+"/"+e.inputType+"/"+e.hintText+"/"+e.label;
        if(leaving&&!autofillField.equals(this.autofillField)||passwordField(e)){pendingAutofill=null;if(board!=null)board.autofill(null);}
        this.autofillField=autofillField;
        boolean ordinaryText=v==InputType.TYPE_TEXT_VARIATION_NORMAL||v==InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
            ||v==InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE||v==InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE;
        optionalFieldSuggestions=cls==InputType.TYPE_CLASS_TEXT&&restricted&&!passwordField(e);
        addressSuggestions=optionalFieldSuggestions&&!prefs.getBoolean("private",false);manualShift=false;
        correctableField=(!restricted||ordinaryText&&Build.VERSION.SDK_INT>=31)&&v!=InputType.TYPE_TEXT_VARIATION_PERSON_NAME&&
            v!=InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS&&!"ink.satz.practice".equals(e.privateImeOptions)&&!passwordField(e);
        privateMode=prefs.getBoolean("private",false);field=fieldOf(e);
        entryWasPrivate=privateMode||!leaving&&entryWasPrivate;entryKind=entryKindOf(e);entryFieldId=e.fieldId;entryFieldName=e.fieldName;if(leaving){entryVisit.enter(initialText(e));clipPassed=0;}entryOffers.clear();
        // A name or postal field that asks for no suggestions is protected like any other; e-mail and web address fields are
        // restricted by their kind already, so only the editor's no-learning flag holds them back.
        entryLearning=entryLearning(e);
        if(!entryLearning)entryVisit.forget();
        // Only a sensitive editor erases the last decision: private input, a password field or one that asks not to learn (an
        // incognito tab). A null editor (launcher, recents, our settings screen) or a search, title or address field is passed on
        // the way to the diagnostics page and must not erase it (#286).
        // A field known as a password only by its placeholder is restricted like a typed one (#566) and records none (sensitiveField).
        passwordHere=passwordField(e);sensitiveField=privateMode||clipProtected||passwordHere;if(sensitiveField)CorrectionDiagnostics.clear();
        selectionStart=e.initialSelStart;selection=e.initialSelEnd;selectionRange=selectionStart!=selection;expected=-1;symbols=false;locked=false;
        // Undo history: never in protected fields, private input, raw editors or a field that may be a password field.
        track.field(autofillField,keepsHistory(),selectionStart,selection,e);
        // Satz never restarts a field: other text after a restart was set from outside (TextView.setText, so also autofill).
        if(entryLearning&&!leaving)readEntry(false); // after the selection of the restarted field is known
    }
    // Autofill in the suggestion bar (Android 11+): the chosen autofill service (Google, Samsung Pass, a password manager)
    // renders its suggestions, Satz only places them. Satz never sees their text; a tap is handled by the service and can fill
    // every field of the form. Password fields and private input ask for none, so Android shows its own menu at the field there.
    // Incognito fields (no personalized learning) also ask for none.
    // Android may ask before onStartInput and before the keyboard view exists, so the field is judged by the editor Android
    // already holds for it, and the request needs no Board.
    boolean inlineAutofill(){
        EditorInfo e=getCurrentInputEditorInfo();
        return Build.VERSION.SDK_INT>=30&&e!=null&&prefs.getBoolean("inlineAutofill",true)&&!passwordField(e)&&
            (e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0&&!privateMode&&!prefs.getBoolean("private",false);
    }
    /** The field erases the last correction decision and records none (#286): private input, a password field, no learning. */
    private boolean sensitiveField,passwordHere;
    static boolean passwordField(EditorInfo e){
        int cls=e.inputType&InputType.TYPE_MASK_CLASS,v=e.inputType&InputType.TYPE_MASK_VARIATION;
        return cls==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
            v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)||cls==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD||
            passwordHint(e.hintText); // a password field only marked by autofill hints shows nothing Satz can read; its placeholder often says so
    }
    private static boolean passwordHint(CharSequence hint){
        if(hint==null)return false;String h=hint.toString().toLowerCase(Locale.ROOT);return h.contains("passwor")||h.contains("kennwort")||h.equals("pin");
    }
    @Override public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(Bundle uiExtras){
        return inlineAutofill()?Board.autofillRequest(this):null;
    }
    // Once Android shows a form's suggestions inline, it reuses that for the next field (username, then password) without
    // asking again and without its menu. Satz still shows nothing in a password field (project rule: never suggest there): the
    // response is dropped and chips already held are hidden. Saved passwords stay reachable through the field's own
    // Autofill menu item; Satz sees none of them either way.
    // Autofill counts reach the log only after `adb shell setprop log.tag.SatzAutofill DEBUG` (emulator checks), never by default.
    static boolean autofillLog(){return android.util.Log.isLoggable("SatzAutofill",android.util.Log.DEBUG);}
    boolean autofillAllowed(){
        return Build.VERSION.SDK_INT>=30&&prefs.getBoolean("inlineAutofill",true)&&!privateMode&&!prefs.getBoolean("private",false)&&
            chipsAllowed(getCurrentInputEditorInfo());
    }
    /** Chips may show in this field: not in a password field, whatever the service sends, and not without a known field. */
    static boolean chipsAllowed(EditorInfo e){return e!=null&&!passwordField(e);}
    @Override public boolean onInlineSuggestionsResponse(InlineSuggestionsResponse response){
        if(!autofillAllowed())return false;
        if(autofillLog())android.util.Log.d("SatzAutofill","response "+response.getInlineSuggestions().size()+(board==null?" before view":"")); // counts only
        if(board==null)pendingAutofill=response.getInlineSuggestions();else board.autofill(response.getInlineSuggestions());
        return true;
    }
    @Override public void onStartInputView(EditorInfo e,boolean restarting){
        forgetSentence();
        super.onStartInputView(e,restarting);active=true;newsUnread=WhatsNew.unread(this,prefs);privateMode=prefs.getBoolean("private",false);schedulePauseEnd();
        if(play!=null)play.finish();play=CharakterPlay.open(this);if(board!=null)board.stage(play);
        if(prefs.getBoolean("swipe",false))worker.post(this::loadSwipe);
        // The field as autofillField names it: web fields share their fieldId (review of #389).
        if(board!=null)board.start(e==null?"":e.packageName+"/"+e.fieldId+"/"+e.fieldName+"/"+e.inputType+"/"+e.hintText+"/"+e.label);syncEditor();listen();captureClip();clipboard.removePrimaryClipChangedListener(offerListener);clipboard.addPrimaryClipChangedListener(offerListener);
    }
    private void invalidatePending(){
        clearTouchDraft();clearDecoder();
        revisited=null;editedFrom="";editedWordStart=-1;revisionStart=-1;halfway=-1;
        restoredSpelling=false;
        clearUndo();confirmedWrong="";confirmedRight="";autoCapital=false;revision++;ui.removeCallbacks(sync);ui.removeCallbacks(externalSelection);selectionCheck=false;composing="";history="";pending="";pendingCtx="";learningContext="";midword=false;resumed=false;
        dropObservation();clearShadow();restoredWord="";swipedWord.left();swipeEnd=-1;swipeBack=-1;
        editorText="";if(worker!=null)worker.post(()->{if(predictor!=null)predictor.clear();});
    }
    @Override public void onFinishInputView(boolean finishing){
        // Leaving the field, the app or the keyboard with the cursor still in a changed word ends its revision.
        // Hiding the keyboard does not end the field; its entry is handed over in onFinishInput.
        if(play!=null){play.finish();play=null;}
        clipboard.removePrimaryClipChangedListener(offerListener);ui.removeCallbacks(clipOfferEnds);forgetOffered();keepRevision();trackRevision(null);active=false;dictation.leave(false);invalidatePending();forgetSentence();if(board!=null)board.end();vault.flush();vault.memory.save();vault.entries.save();super.onFinishInputView(finishing);
    }
    @Override public void onFinishInput(){passwordHere=false;forgetOffered(); // left the field: later copies (home screen) are taken again (review of #564)
        keepRevision();trackRevision(null);finishEntry();active=false;dictation.leave(false);invalidatePending();forgetSentence();vault.memory.save();vault.entries.save();super.onFinishInput();}
    @Override public void onDestroy(){
        if(Insights.current==health)Insights.current=null;
        track.clear();try{unregisterReceiver(screenOff);}catch(IllegalArgumentException e){}
        finishEntry();destroyed=true;active=false;dictation.leave(false);forgetSentence();unlisten();clipboard.removePrimaryClipChangedListener(offerListener);ui.removeCallbacks(clipOfferEnds);ui.removeCallbacks(forgetUsed);forgetUsed.run();forgetOffered();invalidatePending();vault.listeners.remove(settingsChanged);vault.listeners.remove(clipReady);vault.setSpelling(null);vault.flush();vault.memory.save();vault.memory.release(lexicon);
        prefs.unregisterOnSharedPreferenceChangeListener(touchSettings);
        worker.post(()->{if(predictor!=null)predictor.close();vault.memory.releaseExtra(swipeExtraWords);SwipeModel swipe=swipeModel;swipeModel=null;if(swipe!=null)swipe.close();});thread.quitSafely();super.onDestroy();
    }
    private void syncEditor(){
        if(!active)return;InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        boolean oldShift=shift;history="";midword=false;revisited=null;
        if(!secret()){
            CharSequence s=ic.getTextBeforeCursor(useEditor()?EditorMemory.LIMIT:192,0),after=ic.getTextAfterCursor(2,0);
            String before=s==null?"":s.toString();
            if(!composing.isEmpty()&&before.endsWith(composing))before=before.substring(0,before.length()-composing.length());
            midword=composing.isEmpty()&&(selectionRange||(!before.isEmpty()&&wordChar(before.codePointBefore(before.length())))||
                (after!=null&&after.length()>0&&wordChar(Character.codePointAt(after,0))));
            if(midword)revisited=wordAtCursor(ic);
            if(!midword&&resumedRevision())revisionTo=composing;else trackRevision(midword?revisited:null);
            history=revisited==null?contextOf(before):revisited.context;
            editorText=useEditor()?EditorMemory.bounded(before):"";
            shift=locked||(!midword&&composing.isEmpty()&&prefs.getBoolean("capital",true)&&
                (before.isEmpty()||before.matches("(?s).*[.!?]\\s+$")||before.endsWith("\n")));
        }else shift=locked;
        if(board!=null&&oldShift!=shift)board.render();predict();
    }
    /** A word changed in place (the cursor moved into it, by tapping or sliding on the space bar, and letters were
     *  added or removed there): once the cursor leaves it, an unknown old spelling that looks like a typo of the new one
     *  counts as a repair, as a word deleted and typed again does. Its old form then never shows or protects itself. */
    private int revisionStart=-1;private String revisionFrom="",revisionTo="";
    /** The word under revision taken up again as composing text (Delete at its end): still the same word, not left. */
    private boolean resumedRevision(){return revisionStart>=0&&resumed&&!composing.isEmpty()&&expected>=0&&expected-composing.length()==revisionStart;}
    /** A cursor move resets the pending state but not the word under revision: the move is how the writer leaves it,
     *  and syncEditor afterwards sees whether it was left. Letters retyped as composing text are taken first. */
    private int keepRevision(){if(resumedRevision())revisionTo=composing;return revisionStart;}
    private void trackRevision(RevisitedWord at){
        if(revisionStart>=0&&(at==null||at.start!=revisionStart)){
            String from=revisionFrom,to=revisionTo;revisionStart=-1;
            if(!from.equals(to)&&!to.isEmpty()&&memoryLearning()&&spelling!=null&&!spelling.known(from)
                &&vault.selectableRepair(from,to))vault.practiceError(from,to,Vault.day());
        }
        if(at==null||at.selected)return;
        if(revisionStart!=at.start){revisionStart=at.start;revisionFrom=at.word;}
        revisionTo=at.word;
    }
    /** Learned words on, and personal details (e-mail addresses, names, addresses) not switched off on their own. */
    private boolean entriesOn(){return prefs.getBoolean("learn",true)&&prefs.getBoolean("learnEntries",true);}
    /** Entries offered beside the autofill chips (#77), in the strip's order. While Satz itself is the autofill service, an
     *  entry equal to one of the writer's own details ("Meine Angaben") is left out, since Satz's chip shows that value already.
     *  The details are only compared here, never kept or shown by the keyboard. */
    List<String> entriesBesideChips(List<String> candidates){
        List<String> out=new ArrayList<>();for(String w:candidates)if(entryOffers.contains(w))out.add(w);
        if(out.isEmpty()||Build.VERSION.SDK_INT<26)return out;
        android.view.autofill.AutofillManager manager=getSystemService(android.view.autofill.AutofillManager.class);
        if(manager==null||!manager.hasEnabledAutofillServices())return out;
        out.removeIf(Profile.get(this)::shows);
        return out;
    }
    /** An e-mail field whose entries are learned: the strip's hint names the field instead of saying learning is off. */
    boolean learnsEntries(){return entryLearning&&entryKind==EntryMemory.Kind.EMAIL&&!privateMode;}
    /** Private mode can be turned on wherever Satz learns from the field, also in e-mail and web address fields (#66), and off wherever it is on. */
    boolean privacyOffered(){return !restricted||privateMode||entryLearning;}
    private boolean entryLearning(EditorInfo e){
        boolean noSuggestions=(e.inputType&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)!=0&&(entryKind==EntryMemory.Kind.NAME||entryKind==EntryMemory.Kind.POSTAL);
        return entryKind!=null&&!noSuggestions&&!privateMode&&entriesOn()&&(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0&&!passwordField(e) // also by its hint (QA of #566)
            &&!"ink.satz.practice".equals(e.privateImeOptions);
    }
    private static EntryMemory.Kind entryKindOf(EditorInfo e){
        int type=e.inputType,v=type&InputType.TYPE_MASK_VARIATION;
        if((type&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT)return null;
        if(v==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS||v==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)return EntryMemory.Kind.EMAIL;
        if(v==InputType.TYPE_TEXT_VARIATION_PERSON_NAME)return EntryMemory.Kind.NAME;
        if(v==InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)return EntryMemory.Kind.POSTAL;
        if(v==InputType.TYPE_TEXT_VARIATION_URI)return EntryMemory.Kind.WEB;
        return null;
    }
    /** The whole field as it stands, if it is short enough to be one entry. */
    private void readEntry(boolean own){
        // A field that was private at some point is never handed over, even after private mode is turned off in it.
        if(entryWasPrivate){entryVisit.forget();return;}
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        // Text before and after the cursor leave out a selection; the whole field includes it.
        CharSequence before=ic.getTextBeforeCursor(EntryMemory.MAX_LENGTH+1,0),after=ic.getTextAfterCursor(EntryMemory.MAX_LENGTH+1,0);
        CharSequence selected=selectionStart!=selection?ic.getSelectedText(0):"";
        entryVisit.seen(before==null||after==null||selected==null||before.length()+selected.length()+after.length()>EntryMemory.MAX_LENGTH?null
            :before.toString()+selected+after,own);
    }
    /** The field's text as the editor reported it on entering (API 30 on), so a value autofill or the app put in before is known. */
    private static String initialText(EditorInfo e){
        if(Build.VERSION.SDK_INT<30)return null;
        CharSequence before=e.getInitialTextBeforeCursor(EntryMemory.MAX_LENGTH+1,0),after=e.getInitialTextAfterCursor(EntryMemory.MAX_LENGTH+1,0);
        CharSequence selected=e.initialSelStart!=e.initialSelEnd?e.getInitialSelectedText(0):"";
        return before==null||after==null||selected==null?null:before.toString()+selected+after;
    }
    /** Leaving a field hands its entry to EntryMemory, which keeps it as text only from the second use on another day; only a
     *  value typed here counts, not one autofill, the app or a web page put in. */
    private void finishEntry(){
        String typed=entryVisit.leave();
        if(typed!=null&&entryLearning&&entryKind!=null&&!privateMode&&entriesOn())vault.entries.observe(entryKind,typed);
    }
    /** Entries to offer: in a field of their kind, those that begin with the field's text before the cursor, ahead of
     *  the rest; in ordinary text after four letters of a fresh word (six for an e-mail address; entries_bench.py, tune), one e-mail address for a small first letter or
     *  one name for a capital, as a single slot. */
    private List<String> entryOffers(String composing,boolean engine){
        List<String> offers=new ArrayList<>();
        if(privateMode||!entriesOn())return offers;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return offers;
        if(entryKind!=null){
            // A postal field shows ordinary word suggestions only (maintainer's decision): its entries wait for filling a whole form.
            if(!entryLearning||entryKind==EntryMemory.Kind.POSTAL||secret()&&!addressSuggestions)return offers;
            CharSequence before=ic.getTextBeforeCursor(EntryMemory.MAX_LENGTH+1,0);if(before==null||before.length()>EntryMemory.MAX_LENGTH)return offers;
            offers.addAll(vault.entries.complete(entryKind,before.toString(),2));
        }else if(engine&&composing.length()>=4&&Character.isLetter(composing.codePointAt(0))){
            CharSequence gap=ic.getTextBeforeCursor(composing.length()+1,0);
            if(gap==null||gap.length()>composing.length()&&!Character.isWhitespace(gap.charAt(0)))return offers;
            EntryMemory.Kind kind=Character.isUpperCase(composing.codePointAt(0))?EntryMemory.Kind.NAME:EntryMemory.Kind.EMAIL;
            // An address whose start is an ordinary word (schatz@, info@) would show while that word is written: six letters (tune).
            // Before that only one whose first part is the whole word and ends at a dot, hyphen or underscore (henrik.beispiel@),
            // since that sign would end the word; not when that word is an ordinary lowercase word (will.smith@, ernst.x@).
            if(kind==EntryMemory.Kind.EMAIL&&composing.length()<6){
                SpaceCorrection model=spelling;
                if(model!=null&&!model.lowercaseWord(composing))offers.addAll(vault.entries.completeFirstPart(composing,1));
                return offers;
            }
            offers.addAll(vault.entries.complete(kind,composing,1));
        }
        return offers;
    }
    /**
     * Puts value in place of the field's text before the cursor (at most an entry's length), as one batch. Nothing is written
     * when the editor declines the deletion, so the entry never stands next to the old text twice (#255, PR #257 reworked);
     * true only when both steps were taken. On a phone both calls report success unless the connection is gone, since the
     * keyboard's side of them does not wait for the app (review of PR #257): what this guards is an editor that says no.
     */
    static boolean replaceBeforeCursor(InputConnection ic,String value){
        CharSequence before=ic.getTextBeforeCursor(EntryMemory.MAX_LENGTH+1,0);if(before==null||before.length()>EntryMemory.MAX_LENGTH)return false;
        ic.beginBatchEdit();
        try{ic.finishComposingText();return (before.length()==0||ic.deleteSurroundingText(before.length(),0))&&ic.commitText(value,1);}
        finally{ic.endBatchEdit();}
    }
    private void chooseEntry(InputConnection ic,String value){
        clearUndo();clearTouchDraft();
        if(entryKind!=null){
            // The entry takes the place of the field's text before the cursor as it is now, not as it was when offered.
            if(replaceBeforeCursor(ic,value))countActivity(Vault.ActivityCount.ACCEPTED);
            invalidatePending();syncEditor();return;
        }
        // In ordinary text the entry replaces the word being composed like a suggestion and confirms the word before it.
        // The entry itself is not counted as a word; choosing it is one more use of it.
        // Like a chosen suggestion: a space already after the cursor is taken instead of adding a second one.
        // Before punctuation (Henrik Beispiel, …) no space is added, as for a chosen suggestion.
        CharSequence after=ic.getTextAfterCursor(1,0);boolean existingSpace=after!=null&&after.length()>0&&after.charAt(0)==' ';
        String end=existingSpace||after==null||after.length()==0||Character.isLetterOrDigit(after.charAt(0))?" ":"";
        int old=composing.length();ic.beginBatchEdit();
        try{if(existingSpace)ic.deleteSurroundingText(0,1);if(!ic.commitText(value,1))return;ic.finishComposingText();
            if(!end.isEmpty())ic.commitText(end,1);}finally{ic.endBatchEdit();} // the space on its own, in the same batch (see SPACE_IN_BATCH)
        countActivity(Vault.ActivityCount.ACCEPTED);
        commitPending();learningContext="";restoredWord="";
        if(memoryLearning()&&entriesOn())vault.entries.observe(value.indexOf('@')>=0?EntryMemory.Kind.EMAIL:EntryMemory.Kind.NAME,value);
        moved(value.length()+end.length()-old);if(end.equals(" ")&&expected>=0){autoSpaceEnd=expected;halfway=expected-1;if(!existingSpace)ownSpaceEnd=expected;}
        composing="";resumed=false;midword=false;history=contextOf(history+" "+value+" ");shift=locked;clearDecoder();entryOffers.clear();
        refreshEditor(ic);board.render();predict();
    }
    static String contextOf(String before){
        String[] parts=BREAK.split(before,-1);Matcher m=WORD.matcher(parts[parts.length-1]);
        ArrayDeque<String> list=new ArrayDeque<>();while(m.find()){list.add(Predictor.norm(m.group()));if(list.size()>Predictor.WINDOW)list.remove();}
        return String.join(" ",list);
    }
    private boolean useEditor(){return !secret()&&prefs.getBoolean("learn",true)&&prefs.getBoolean("editorContext",true);}
    private void refreshEditor(InputConnection ic){
        if(!useEditor()){editorText="";return;}
        CharSequence text=ic.getTextBeforeCursor(EditorMemory.LIMIT,0);
        editorText=text==null?"":EditorMemory.bounded(text.toString());
    }
    @Override public void onUpdateSelection(int os,int oe,int ns,int ne,int cs,int ce){
        super.onUpdateSelection(os,oe,ns,ne,cs,ce);selectionStart=ns;selection=ne;selectionRange=ns!=ne;track.reported(ns,ne,cs,ce);
        if(entryLearning)readEntry(SystemClock.uptimeMillis()-ownEditAt<OWN_EDIT_MS); // also while the keyboard is hidden (a hardware keyboard edits on)
        if(!active||os==ns&&oe==ne)return;
        if(dictation.showing()&&!dictation.verifying())dictation.leave(true);
        if(ns==ne&&halfway>=0&&ne==halfway&&expected==halfway+1){halfway=-1;return;}
        if(ns==ne&&(ne==expected||(!composing.isEmpty()&&ce==ne))){halfway=-1;return;}
        if(ns!=ne||ce<0||ce!=ne){
            ui.removeCallbacks(externalSelection);
            // Coalesced callbacks can refer to an older local key. Recheck the live cursor before discarding composition.
            ui.postDelayed(externalSelection,SELECTION_CHECK_MS);selectionCheck=true;
        }
    }
    private static String withoutRevisitedPart(String text,RevisitedWord target){
        if(target==null||target.selected)return text;int k=target.cursor-target.start;
        return k>0&&k<=target.word.length()&&text.endsWith(target.word.substring(0,k))?text.substring(0,text.length()-k):text;
    }
    private void moved(int by){expected=(expected>=0?expected:selection);if(expected>=0)expected+=by;}
    private static String appendLearningCue(String context,String word){
        // A word shaped like a secret (plan F3) is not learned itself and must not ride along as the cue of the next word
        // either (Vault keeps the cue, WordMemory the pair): the context starts afresh after it. Checked before norm(),
        // which would lose the case that tells a letter run from a word.
        if(word!=null&&SecretShape.word(word))return "";
        return (Vault.last(context)+" "+Predictor.norm(word)).trim();
    }
    private void commitPending(){
        if(!secret()&&prefs.getBoolean("learn",true)){
            if(!confirmedWrong.isEmpty())vault.practiceError(confirmedWrong,confirmedRight,Vault.day());
            if(!pending.isEmpty())vault.observe(pendingCtx,pending,Vault.day());
        }
        commitObservation();
        confirmedWrong="";confirmedRight="";pending="";pendingCtx="";
    }
    void letter(String value,TouchTap touch){
        if(sentenceOffer!=null){sentenceOffer=null;checkTicket++;}
        // A letter right behind a full stop that replaced a word: the word comes back first (unmarks). One batch, one change for the app.
        if(!board.searching&&unmarks(value)){InputConnection field=getCurrentInputConnection();
            if(field!=null){field.beginBatchEdit();try{undoCorrection(field,true);letter(value,touch);}finally{field.endBatchEdit();}return;}}
        clipTyped(false);
        restoredSpelling=false;
        if(board.searching){board.search(value);return;}board.typing();track.kind(EditHistory.Kind.TYPE);
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        unglue(ic,value,!shift&&value.equals(value.toLowerCase(Locale.ROOT)));
        commitPending();
        clearUndo();
        if(composing.isEmpty())autoCapital=shift&&!locked&&!manualShift;
        manualShift=false;
        if(selectionRange&&composing.isEmpty()){
            // Replacing a selection places the new text at its left edge.
            expected=Math.min(selectionStart,selection);
            selectionRange=false;midword=false;revisited=null;ui.removeCallbacks(externalSelection);selectionCheck=false;
        }
        if(midword||resumed){
            RevisitedWord prior=wordAtCursor(ic);
            editedWordStart=prior==null?-1:prior.start;
        }
        String text=shift?value.toUpperCase(Locale.ROOT):value;
        boolean written=false;int touchIndex=-1;
        // An apostrophe joins the word being typed on either layer: committed outside it, it would replace that word (#241).
        if((!secret()||addressSuggestions)&&!midword&&((!symbols&&Character.isLetter(text.codePointAt(0)))||(!composing.isEmpty()&&text.equals("'")))){
            if(composing.length()+text.length()>64){ic.finishComposingText();composing="";midword=true;wordTaps.clear();}
            if(!midword){
                String next=composing+text;
                if(ic.setComposingText(next,1)){
                    written=true;touchIndex=composing.length();composing=next;
                }else{written=ic.commitText(text,1);composing="";midword=true;wordTaps.clear();}
            }else written=ic.commitText(text,1);
        }else if(raw){legacyText(ic,text);}else written=ic.commitText(text,1);
        if(written){
            if(play!=null)play.letter();
            confirmTouchWord();
            if(touch!=null&&touchIndex>=0&&text.length()==1&&everydayTouch())wordTaps.add(new WordTap(touchIndex,touch));
            if(touchIndex>=0&&text.length()==1){
                if(!composing.regionMatches(0,decoderWord,0,touchIndex)||decoderWord.length()!=touchIndex){decoderTaps=new ArrayList<>();for(int i=0;i<touchIndex;i++)decoderTaps.add(null);}
                if(decoderTaps.isEmpty())refreshTouchModel();
                decoderTaps.add(secret()?null:tapPoint);decoderWord=composing;
            }
        }
        moved(text.length());if(shift&&!locked){shift=false;board.render();}if(midword)syncEditor();else predict();
    }
    void separator(String text){
        if(sentenceOffer!=null){sentenceOffer=null;checkTicket++;}
        if(!board.searching&&unmarks(text)){InputConnection field=getCurrentInputConnection(); // a digit right behind that full stop
            if(field!=null){field.beginBatchEdit();try{undoCorrection(field,true);separator(text);}finally{field.endBatchEdit();}return;}}
        clipTyped(true);
        if(board.searching){board.search(text);return;}InputConnection ic=getCurrentInputConnection();if(ic==null)return;track.kind(EditHistory.Kind.TYPE);
        // A Space pressed out of habit after a chosen suggestion or glued punctuation writes nothing and leaves the space as it
        // was: punctuation still takes its place. A space wanted before punctuation: Delete right after the swap, or Delete and Space.
        // After glued punctuation that Space confirms the space as typed: Delete then removes it, and a further mark stays apart.
        if(" ".equals(text)&&spaceAlreadyAdded(ic)){autoSpaceEnd=-1;if(glueEnd>=0){glueEnd=-1;ownSpaceEnd=-1;}return;}
        unglue(ic,text,true);
        boolean glue=gluesToOwnSpace(ic,text);
        // Marks glued one after the other ("...", "?!") are one run: Delete gives back all of them at once.
        String run=glue&&glueEnd>=0&&glueEnd==(expected>=0?expected:selection)?glueMark:"";
        // Before whitespace that was already there a swap wrote no space: a further mark joins its run ("gut..." stays one swap).
        String unspacedRun=!glue&&glueEnd>=0&&!glueSpaced&&glueEnd==(expected>=0?expected:selection)&&text.length()==1&&GLUES.indexOf(text.charAt(0))>=0?glueMark:"";
        // A space typed by hand right after a word typed in one go may swap with punctuation as well (not after a word taken up
        // again with Delete, not after a digit).
        boolean typedWord=!composing.isEmpty()&&!resumed&&!midword&&Character.isLetter(composing.codePointBefore(composing.length()));
        clearUndo();commitPending();
        boolean edited=!editedFrom.isEmpty();
        if(edited&&!secret()&&prefs.getBoolean("learn",true)&&!composing.isEmpty()&&
            !Predictor.norm(composing).startsWith(Predictor.norm(editedFrom))&&
            !PracticeSet.signature(editedFrom,composing).isEmpty()){
            confirmedWrong=editedFrom;confirmedRight=composing;
        }
        editedFrom="";
        boolean changedExisting=editedWordStart>=0;
        RevisitedWord target=changedExisting?wordAtCursor(ic):null;
        boolean atEditedEnd=target!=null&&target.start==editedWordStart&&target.cursor==target.start+target.word.length();
        editedWordStart=-1;
        if(" ".equals(text)&&!plainSpace&&(!edited||atEditedEnd)&&applyCorrection(ic,atEditedEnd?target:null))return;
        // A mark right behind a word typed in one go asks the same question as Space (#179): "fraeg." becomes "Frage.".
        if(text.length()==1&&MARKS.indexOf(text.charAt(0))>=0&&!edited&&!changedExisting&&applyCorrection(ic,null,text))return;
        // While finishing a repair in an existing sentence, Space can advance over its separator.
        CharSequence next=atEditedEnd&&" ".equals(text)?ic.getTextAfterCursor(1,0):null;
        boolean reuseSpace=next!=null&&next.length()==1&&next.charAt(0)==' ';
        String finishedWord=composing;boolean finished=false,glued=false;
        if(!composing.isEmpty()){
            boolean canLearn=(!resumed||restoredSpelling)&&!secret()&&prefs.getBoolean("learn",true);
            finished=ic.finishComposingText();pending=canLearn?composing:"";pendingCtx=learningContext;
            stageObservation(canLearn?composing:"",memoryCue(learningContext),composing.equals(restoredWord)?WordMemory.Origin.RESTORED:WordMemory.Origin.TYPED);restoredWord="";
            if(finished&&!resumed)noteCheckWord(composing,composing);
            learningContext=canLearn?appendLearningCue(learningContext,composing):"";resumed=false;
            history=contextOf(history+" "+composing+" ");composing="";clearDecoder();
        }else if(midword&&!secret()){CharSequence s=ic.getTextBeforeCursor(192,0);history=contextOf(s==null?"":s.toString());learningContext="";}
        restoredSpelling=false;
        boolean written=reuseSpace&&ic.setSelection(target.cursor+1,target.cursor+1);
        if(written)expected=target.cursor+1;
        else if(glue){
            // The punctuation swaps with the space before it ("gut ." becomes "gut. "); one edit, so the app sees no step in between.
            // A space or line break already after the cursor serves as the one after the punctuation.
            CharSequence after=ic.getTextAfterCursor(1,0);boolean spaced=after==null||after.length()==0||!Character.isWhitespace(after.charAt(0)),removed=false,spaceWritten=false;
            ic.beginBatchEdit();
            try{removed=ic.deleteSurroundingText(1,0);if(removed)moved(-1);written=ic.commitText(text,1);
                // The space on its own, in the same batch (see SPACE_IN_BATCH).
                if(written&&removed&&spaced)spaceWritten=ic.commitText(" ",1);}
            finally{ic.endBatchEdit();}
            moved(text.length());
            if(spaceWritten){moved(1);halfway=expected-1;glued=true;glueEnd=expected;glueMark=run+text;glueSpaced=true;autoSpaceEnd=expected;ownSpaceEnd=expected;}
            else if(written&&removed&&!spaced){glueEnd=expected;glueMark=run+text;glueSpaced=false;} // Delete still gives back the typed order
        }else{
            if(raw)legacyText(ic,text);else written=ic.commitText(text,1);
            moved(text.length());
            if(written&&!unspacedRun.isEmpty()){glueEnd=expected;glueMark=unspacedRun+text;glueSpaced=false;}
            if(written&&" ".equals(text)&&typedWord&&finished&&!raw&&!secret()&&correctableField&&prefs.getBoolean("autocorrect",true))ownSpaceEnd=expected;
        }
        if(written)confirmTouchWord();
        if(play!=null){if(finished)play.word(finishedWord);if(written&&text.length()==1)play.separator(text.charAt(0));}
        if(written&&finished)stageTouchWord(finishedWord,finishedWord);
        else wordTaps.clear();
        midword=false;revisited=null;
        if(!" ".equals(text))learningContext="";
        if(BREAK.matcher(text).find()){history="";learningContext="";}
        // A capital follows a sentence end only with the space after it, or a new line, as syncEditor counts it:
        // "www.google.de", "gut.und" and "z.b." go on in small letters (#177). Glued punctuation brings its own space.
        if(text.indexOf('\n')>=0||(" ".equals(text)||glued)&&!secret()&&sentenceEndBefore(ic)){shift=!secret()&&prefs.getBoolean("capital",true);board.render();}
        // Satz-Check: a sentence ended with its mark and a space; a new line ends it unchecked.
        if(text.indexOf('\n')>=0)checkWords.clear();
        else if(written&&(" ".equals(text)||glued)&&checkable()&&sentenceEndBefore(ic))checkSentence(ic);   // no read for it in a protected field (#598)
        // A digit takes the capital as a letter does: "5 km" at the start stays small, as it does in the middle and as syncEditor
        // finds it after "5 " (#352).
        else if(shift&&!locked&&!text.isEmpty()&&Character.isDigit(text.codePointBefore(text.length()))){shift=false;board.render();}
        refreshEditor(ic);
        predict();
    }
    private static final int SENTENCE_READ=600;
    private static final Pattern SENTENCE_END=Pattern.compile("[.!?]\\s+$");
    private static boolean sentenceEndBefore(InputConnection ic){CharSequence b=ic.getTextBeforeCursor(8,0);return b!=null&&SENTENCE_END.matcher(b).find();}
    /** Marks that ask for a correction of the word right before them as Space does. A lone "i" before a full stop stays (i.e.). */
    static final String MARKS=".,!?:;";
    private boolean applyCorrection(InputConnection ic,RevisitedWord target){return applyCorrection(ic,target,null);}
    /** mark: the punctuation mark typed right behind the word instead of Space (only for a word typed in one go), or null. */
    private boolean applyCorrection(InputConnection ic,RevisitedWord target,String mark){
        SpaceCorrection model=spelling;
        // The practice field takes no correction (the typing is what it measures), only the lone English "i" as "I": its sentences
        // are the app's own and it compares them ignoring case, so its words may be read for that (G, 09.12.2026).
        boolean practiceI=target==null&&"i".equals(composing)&&practiceEditor();
        if(model==null||!vault.ready||privateMode||(restricted&&!addressSuggestions)||!correctableField&&!practiceI||selectionRange||restoredSpelling||target==null&&(resumed||midword||composing.isEmpty())
            ||!prefs.getBoolean("autocorrect",true))return false;
        String literal=target==null?composing:target.word;
        if(".".equals(mark)&&literal.equals("i"))return false;
        // Letters typed right after a digit are an ordinal or unit suffix (2nd, 4th, 3te, 10er), never a word to replace;
        // this also holds for learned practice repairs, which were learned on words without a digit.
        if(target==null){CharSequence lead=ic.getTextBeforeCursor(literal.length()+1,0);
            if(lead!=null&&lead.length()==literal.length()+1&&Character.isDigit(lead.charAt(0)))return false;}

        boolean personal=!secret()&&prefs.getBoolean("learn",true);
        boolean diagnose=personal&&!sensitiveField&&!prefs.getBoolean("private",false)&&prefs.getBoolean("correctionDiagnostics",true);
        SpaceCorrection.Trace trace=diagnose?new SpaceCorrection.Trace():null;
        long started=diagnose?System.nanoTime():0;
        String fixed=null;
        String normalized=Predictor.norm(literal);
        if(personal&&!model.known(literal)&&(literal.equals(normalized)||autoCapital&&literal.equals(Predictor.upper(normalized)))){
            fixed=vault.practiced(literal);
            if(fixed!=null)fixed=model.display(fixed,autoCapital);
        }
        boolean learned=fixed!=null;
        // Tap positions exist only for a word typed in one go; a revisited word and a protected field are judged by letters alone.
        List<float[]> taps=target==null&&!secret()&&decoderWord.equals(literal)&&decoderTaps.size()==literal.length()?decoderTaps:null;
        if(!learned)fixed=model.correct(literal,de(),autoCapital,personal?vault.practicePatterns():Collections.emptySet(),secret()&&!practiceI?"":target==null?history:target.context,trace,taps,de()&&prefs.getBoolean("umlautKeys",false),taps==null?null:touchModel);
        // A lone "i" that begins a sentence after an English one (SpaceCorrection.englishStart); not in protected fields.
        // At the start of a field (no sentence before) the English layout is the only sign of the language (#304, maintainer's
        // choice): with QWERTY switched on it becomes "I", with QWERTZ an "i" for "ich" stays as typed.
        if(fixed==null&&target==null&&literal.equals("i")&&history.isEmpty()&&(!secret()||practiceI)&&englishStart(ic,model,previousSentence(ic))){
            fixed="I";
        }
        String outcome=null;
        if(fixed!=null){
            if(!secret()&&(vault.keepsSpelling(literal,personal)||previouslyTyped(literal,target!=null)||personal&&vault.declined(literal,fixed,Vault.day())))outcome="protected-spelling";
            else outcome=commitCorrection(ic,target,literal,fixed,mark)?"applied":"editor-declined";
        }
        if(trace!=null)CorrectionDiagnostics.record(literal,fixed,learned,trace,started,outcome);
        return "applied".equals(outcome);
    }
    /**
     * SPACE_IN_BATCH: a replaced word and the space behind it go to the editor as two commits, the word first, then the space
     * on its own, both in one batch edit, as one key of AOSP LatinIME (Gboard) does. Sent as one "word " commit, the space was
     * missing in WhatsApp (maintainer's report of 2026-12-03, so two commits since 0.8.1). Sent as two commits in two batches,
     * an app saw two quick changes of the text, and the space was missing after a correction while editing a sent message in
     * a chat app (report of 2026-12-05): a field that hands each change to app state and writes that state back can drop
     * the second one. In one batch the app sees one change; an editor without batches gets the same two commits as before.
     * Neither editor's handling was observed directly. CheckSpaceBatch (app/qa/render) holds one app-visible change per key.
     */
    private boolean commitCorrection(InputConnection ic,RevisitedWord target,String literal,String fixed,String mark){
        // Before a mark (#179) the mark takes the place of the space: same batch, and Delete right after gives back the typed word.
        String tail=mark==null?" ":mark;
        CharSequence after=ic.getTextAfterCursor(1,0);
        if(after==null||after.length()>0&&!Character.isWhitespace(after.charAt(0)))return false;
        CharSequence before=ic.getTextBeforeCursor(literal.length(),0);
        if(before==null||!literal.contentEquals(before))return false;
        boolean reuse=target!=null&&after.length()>0&&after.charAt(0)==' ',spaced;
        ic.beginBatchEdit();
        try{
            if(target!=null){
                if(!target.same(wordAtCursor(ic))||!ic.setComposingRegion(target.start,target.cursor+(reuse?1:0)))return false;
            }
            EditHistory.Kind was=track.kind(EditHistory.Kind.CORRECT);boolean fixedIn;try{fixedIn=ic.commitText(fixed,1);}finally{track.kind(was);}
            if(!fixedIn){ic.finishComposingText();return false;}
            spaced=ic.commitText(tail,1); // the space on its own, in the same batch (see SPACE_IN_BATCH)
        }finally{ic.endBatchEdit();}
        if(target==null)noteCheckWord(literal,fixed);
        confirmTouchWord();
        if(target==null)stageTouchWord(literal,fixed);
        else wordTaps.clear();
        if(target!=null)expected=target.start+fixed.length()+1;else moved(fixed.length()+1-literal.length());
        countedCorrectionDay=countActivity(Vault.ActivityCount.APPLIED);
        reusedUndoSpace=reuse;revisited=null;
        undoLiteral=literal;undoWritten=fixed+tail;undoEnd=expected;
        // The space of a correction is Satz's own unless it was already in the text (a word repaired mid-sentence).
        if(!reuse&&mark==null)ownSpaceEnd=expected;
        if(spaced)halfway=expected-1;
        if(target==null)stageObservation(fixed,memoryCue(learningContext),WordMemory.Origin.CORRECTED);else dropObservation();
        composing="";pending="";learningContext="";resumed=false;midword=false;history=contextOf(history+" "+fixed+" ");clearDecoder();
        if(mark!=null&&BREAK.matcher(mark).find())history="";
        if(play!=null){play.word(fixed);play.corrected();if(mark!=null&&spaced)play.separator(mark.charAt(0));}
        refreshEditor(ic);predict();return true;
    }
    /** SpaceCorrection.englishStart, and at the start of a field (no letter before the "i") also the English layout (#304). */
    private boolean englishStart(InputConnection ic,SpaceCorrection model,String previous){
        if(model.englishStart(previous))return true;
        if(!previous.isEmpty()||de())return false;
        CharSequence s=ic.getTextBeforeCursor(192,0);String before=s==null?"":s.toString();
        if(!composing.isEmpty()&&before.endsWith(composing))before=before.substring(0,before.length()-composing.length());
        for(int i=0;i<before.length();i++)if(Character.isLetter(before.charAt(i)))return false;   // "Ich bin müde.\n- i" stays (review)
        return true;
    }
    /** The words of the sentence before the one the cursor is in (normalized as contextOf keeps them), "" without one. */
    private String previousSentence(InputConnection ic){
        CharSequence s=ic.getTextBeforeCursor(192,0);String before=s==null?"":s.toString();
        if(!composing.isEmpty()&&before.endsWith(composing))before=before.substring(0,before.length()-composing.length());
        Matcher m=BREAK.matcher(before);int last=-1;while(m.find())last=m.start();
        if(last<0)return "";
        int end=last;while(end>0&&(BREAK.matcher(before.substring(end-1,end)).matches()||Character.isWhitespace(before.charAt(end-1))))end--; // "...", "?!", ".\n"
        return contextOf(before.substring(0,end));
    }
    private boolean previouslyTyped(String literal,boolean editing){
        if(editorText.isEmpty())return false;
        Matcher words=WORD.matcher(editorText);
        // A lone "i" counts only as itself: an "I" earlier in the field (a sentence start, a corrected one) does not make a later
        // "i" a spelling of the writer's own (review of the English "I" rule, 08.12.2026); an "i" left standing earlier does.
        boolean exact=literal.equals("i");
        while(words.find())if((exact?literal.equals(words.group()):literal.equalsIgnoreCase(words.group()))&&(!editing||words.end()!=editorText.length()))return true;
        return false;
    }
    /**
     * A full stop that replaced the word before it (#179) and is followed at once by a letter or a digit stands inside a token
     * (idealo.de, datei.txt, v.2): the typed letters come back with the full stop, as if it had asked nothing. As a letter after a
     * full stop swapped with its space takes the swap back (unglue). Not the writer's Undo: nothing rests, nothing is counted.
     */
    private boolean unmarks(String next){
        return !undoLiteral.isEmpty()&&undoWritten.endsWith(".")&&!next.isEmpty()&&Character.isLetterOrDigit(next.codePointAt(0));
    }
    private boolean undoCorrection(InputConnection ic){return undoCorrection(ic,false);}
    /** inner: the keyboard takes its own replacement before a full stop back (unmarks); the full stop stays. */
    private boolean undoCorrection(InputConnection ic,boolean inner){
        if(undoLiteral.isEmpty())return false;
        EditHistory.Kind was=track.kind(EditHistory.Kind.CORRECT);try{return undoCorrectionNow(ic,inner);}finally{track.kind(was);}
    }
    private boolean undoCorrectionNow(InputConnection ic,boolean inner){
        org.json.JSONObject countedDay=countedCorrectionDay;
        String typed=undoLiteral,written=undoWritten;int end=undoEnd;clearUndo();
        if(end<written.length()||selectionRange)return false;
        if(secret()){
            if(Build.VERSION.SDK_INT<31)return false;
            SurroundingText near=ic.getSurroundingText(written.length(),0,0);
            if(near==null||near.getSelectionStart()!=near.getSelectionEnd()||near.getOffset()<0||
                near.getOffset()+near.getSelectionEnd()!=end||!written.contentEquals(near.getText()))return false;
        }else{
        ExtractedText snapshot=ic.getExtractedText(new ExtractedTextRequest(),0);
        if(snapshot==null||snapshot.text==null){
            if(end>2048||selection!=end&&expected!=end)return false;
            CharSequence before=ic.getTextBeforeCursor(end+1,0),selected=ic.getSelectedText(0);
            if(before==null||before.length()!=end||!before.toString().endsWith(written)||selected!=null&&selected.length()>0)return false;
        }else{
            if(snapshot.selectionStart!=snapshot.selectionEnd||snapshot.startOffset<0||snapshot.selectionEnd>snapshot.text.length()||
                snapshot.startOffset+snapshot.selectionEnd!=end||snapshot.selectionEnd<written.length())return false;
            if(!written.contentEquals(snapshot.text.subSequence(snapshot.selectionEnd-written.length(),snapshot.selectionEnd)))return false;
        }
        }
        ic.beginBatchEdit();
        try{
            if(!ic.setComposingRegion(end-written.length(),end-(reusedUndoSpace?1:0)))return false;
            if(inner){
                if(!ic.commitText(typed+".",1)){ic.finishComposingText();return false;}
                expected=end-written.length()+typed.length()+1;dropObservation();pendingWordTaps=null;
                if(active&&!secret())vault.uncountApplied(countedDay);
                CorrectionDiagnostics.undo(typed);return true;
            }
            if(!ic.setComposingText(typed,1)){ic.finishComposingText();return false;}
            expected=end-written.length()+typed.length();composing=typed;resumed=true;restoredSpelling=true;
            dropObservation();restoredWord=typed;
        }finally{ic.endBatchEdit();}
        if(active&&!secret())vault.countImmediateUndo(countedDay);
        // written ends with the space or, before a mark (#179), with the mark.
        String fixed=written.substring(0,written.length()-1);
        if(active&&!secret()&&prefs.getBoolean("learn",true)){vault.rejectRepair(typed,fixed,Vault.day());if(!privateMode)vault.declineCorrection(typed,fixed,Vault.day());}
        CorrectionDiagnostics.undo(typed);
        syncEditor();return true;
    }
    void changeShift(){manualShift=true;}
    void toggleAddressSuggestions(){
        if(!optionalFieldSuggestions||privateMode)return;
        InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.finishComposingText();
        invalidatePending();addressSuggestions=!addressSuggestions;board.reset();syncEditor();
    }
    private org.json.JSONObject countActivity(Vault.ActivityCount kind){
        return active&&!secret()&&!practiceEditor()?vault.countActivity(kind):null;
    }
    void choose(String value){
        editedFrom="";track.kind(EditHistory.Kind.PICK);
        if(value==null||value.isEmpty())return;
        InputConnection ic=getCurrentInputConnection();
        // A reading of the swipe is offered in a restricted field too, whatever its suggestion switch says (#310).
        if(ic!=null&&swipedWord.offers(value)){if(!replaceSwipe(ic,value)){swipedWord.left();syncEditor();}return;}
        if(secret()&&!addressSuggestions||ic==null)return;
        if(entryOffers.contains(value)){chooseEntry(ic,value);return;}
        if(value.equals(emojiOffer)){chooseEmoji(ic,value);return;}   // an emoji for another word than the one now typed writes nothing
        clearUndo();
        if(midword||resumed&&!restoredSpelling){
            clearTouchDraft();revisionStart=-1;
            pending="";pendingCtx="";learningContext="";dropObservation();
            RevisitedWord live=wordAtCursor(ic);
            RevisitedWord target=midword?revisited:live;
            if(target==null||!target.same(live)||(!midword&&(!target.word.equals(composing)
                    ||target.cursor!=target.start+target.word.length()))){syncEditor();return;}
            // A replaced last word gets the same trailing space as a freshly accepted suggestion, so the next word does not stick to it.
            boolean closes=!target.selected&&atFieldEnd(ic,target);
            ic.beginBatchEdit();boolean replaced=false,spaced=false;
            try{
                if((target.selected||resumed||ic.setComposingRegion(target.start,target.start+target.word.length()))&&ic.commitText(value,1)){
                    replaced=true;countActivity(Vault.ActivityCount.ACCEPTED);
                    expected=target.start+value.length();
                    editedWordStart=target.start;composing="";resumed=false;restoredSpelling=true;
                    if(target.selected){selectionRange=false;selectionStart=selection=expected;}
                    if(!secret()&&prefs.getBoolean("learn",true)&&spelling!=null&&!spelling.known(target.word)
                        &&vault.selectableRepair(target.word,value)){
                        confirmedWrong=target.word;confirmedRight=value;
                    }
                }
                ic.finishComposingText();
                // The space on its own, in the same batch (see SPACE_IN_BATCH).
                if(replaced&&closes)spaced=ic.commitText(" ",1);
            }finally{ic.endBatchEdit();}
            if(spaced){expected++;halfway=expected-1;editedWordStart=-1;autoSpaceEnd=expected;ownSpaceEnd=expected;}
            syncEditor();return;
        }
        restoredSpelling=false;
        CharSequence after=ic.getTextAfterCursor(1,0);
        boolean existingSpace=after!=null&&after.length()>0&&after.charAt(0)==' ';
        String end=existingSpace||after==null||after.length()==0||Character.isLetterOrDigit(after.charAt(0))?" ":"";
        // A next-word suggestion right after "Hallo," or "Satz." needs its own leading space.
        String lead=composing.isEmpty()?gapBefore(ic.getTextBeforeCursor(1,0)):"";
        int old=composing.length();ic.beginBatchEdit();
        try{if(existingSpace)ic.deleteSurroundingText(0,1);if(!ic.commitText(lead+value,1))return;ic.finishComposingText();
            if(!end.isEmpty())ic.commitText(end,1);}finally{ic.endBatchEdit();} // the space on its own, in the same batch (see SPACE_IN_BATCH)
        confirmTouchWord();
        // A phrase of several words (Predictor.phrase or the learned one of the Vault); its first word is what was typed toward.
        String[] parts=value.indexOf(' ')>0&&!vault.isShortcutExpansion(composing,value)?value.split(" "):null;
        if(parts!=null)for(String w:parts)if(!WORD.matcher(w).matches()){parts=null;break;}
        String head=parts==null?value:parts[0];
        if(play!=null){if(parts!=null)for(String w:parts)play.word(w);else play.word(value);}   // a word from the strip counts like a typed one
        if(vault.isShortcutExpansion(composing,value))wordTaps.clear();
        else{
            stageTouchWord(composing,head);
            confirmTouchWord();
        }
        countActivity(Vault.ActivityCount.ACCEPTED);
        // Choosing the next word confirms the preceding typed word. The selected word is not learned by the old
        // rule (Vault.observe), but the counting memory notes it as chosen or predicted.
        commitPending();
        boolean cue=!secret()&&!resumed&&!selectionRange&&prefs.getBoolean("learn",true)
            &&end.equals(" ")&&value.length()<=40&&(parts!=null||WORD.matcher(value).matches())
            &&!vault.isShortcutExpansion(composing,value);
        if(cue&&parts!=null){
            // Every word of a phrase is noted in order: the first as chosen (or predicted before a letter), the rest as
            // predicted, each after the word before it; the last stays staged like a single word. No shadow counters for them.
            String before=memoryCue(learningContext);
            for(int i=0;i<parts.length-1;i++){
                if(memoryLearning()&&!vault.knownMistake(parts[i]))vault.memory.observe(before,parts[i],i==0&&old>0?WordMemory.Origin.CHOSEN:WordMemory.Origin.PREDICTED,field);
                before=Predictor.norm(parts[i]);learningContext=appendLearningCue(learningContext,parts[i]);
            }
            stageObservation(parts[parts.length-1],before,WordMemory.Origin.PREDICTED);observedShadow=null;restoredWord="";
            learningContext=appendLearningCue(learningContext,parts[parts.length-1]);
        }else{
            stageObservation(cue?value:"",memoryCue(learningContext),old==0?WordMemory.Origin.PREDICTED:WordMemory.Origin.CHOSEN);restoredWord="";
            learningContext=cue?appendLearningCue(learningContext,value):"";
        }
        if(!secret()&&!resumed&&prefs.getBoolean("learn",true)&&spelling!=null&&!spelling.known(composing)
            &&composing.length()>=4&&!Predictor.norm(head).startsWith(Predictor.norm(composing))
            &&vault.selectableRepair(composing,head)){
            confirmedWrong=composing;confirmedRight=head;
        }
        moved(lead.length()+value.length()+end.length()-old);if(end.equals(" ")&&expected>=0){autoSpaceEnd=expected;halfway=expected-1;if(!existingSpace)ownSpaceEnd=expected;}composing="";resumed=false;midword=false;history=contextOf(history+" "+value+" ");shift=locked;clearDecoder();
        refreshEditor(ic);
        board.render();predict();
    }
    /** Space to put before an inserted next word: after a letter, digit or closing punctuation, never after a space, line break, bracket or hyphen. */
    static String gapBefore(CharSequence before){
        if(before==null||before.length()==0)return "";
        char c=before.charAt(before.length()-1);
        return Character.isLetterOrDigit(c)||mark(c)||",.;:!?)]}…".indexOf(c)>=0?" ":"";
    }
    /** A letter or a combining mark (the accent of a decomposed é, as WORD counts it): part of a word at the cursor (#562). */
    static boolean wordChar(int c){return Character.isLetter(c)||mark(c);}
    static boolean mark(int c){
        if(c>=0xFE00&&c<=0xFE0F||c==0x20E3||c>=0xE0100&&c<=0xE01EF)return false; // emoji presentation and keycap signs belong to the emoji (review)
        int t=Character.getType(c);return t==Character.NON_SPACING_MARK||t==Character.COMBINING_SPACING_MARK||t==Character.ENCLOSING_MARK;
    }
    /** Space right after an accepted suggestion's own space: the cursor has not moved and a space precedes it. */
    private boolean spaceAlreadyAdded(InputConnection ic){
        if(autoSpaceEnd<0||!composing.isEmpty()||selectionRange||midword||resumed)return false;
        if(autoSpaceEnd!=(expected>=0?expected:selection))return false;
        CharSequence before=ic.getTextBeforeCursor(1,0);
        return before!=null&&before.length()==1&&before.charAt(0)==' ';
    }
    /** Punctuation that sits directly on the word before it and may take the place of Satz's own space (review #143: no colon or semicolon). */
    static final String GLUES=".,!?\u2026";
    /** Closing brackets and quotes, which follow a mark directly ("wohl?)"). */
    static final String CLOSING=")]}\"'\u00bb\u00ab\u201c\u201d\u2018\u2019"; // not ":" and ";", which begin emoticons (":)", ";-)")
    /**
     * True when text is one such punctuation mark and the cursor still stands right after a space Satz wrote itself
     * (ownSpaceEnd), with a word end before that space and nothing but whitespace or the field's end after the cursor.
     */
    private boolean gluesToOwnSpace(InputConnection ic,String text){
        if(ownSpaceEnd<0||text.length()!=1||GLUES.indexOf(text.charAt(0))<0||raw||secret())return false;
        if(!composing.isEmpty()||selectionRange||midword||resumed)return false;
        if(ownSpaceEnd!=(expected>=0?expected:selection))return false;
        CharSequence before=ic.getTextBeforeCursor(2,0),after=ic.getTextAfterCursor(1,0);
        if(before==null||before.length()!=2||before.charAt(1)!=' '||Character.isWhitespace(before.charAt(0)))return false;
        return after!=null&&(after.length()==0||Character.isWhitespace(after.charAt(0)));
    }
    /**
     * The key right after punctuation that swapped with a space, with the cursor still there: a closing bracket or quote
     * takes the place of that space ("wohl ?)" gives "wohl?)"); after a single period behind a word a small letter
     * or a digit puts back the typed order (".de", ".txt", ".5"), since the capital after a sentence end has to be switched
     * off for it.
     */
    private void unglue(InputConnection ic,String next,boolean small){
        int end=glueEnd;
        if(end<0||next.isEmpty()||selectionRange||!composing.isEmpty()||end!=(expected>=0?expected:selection))return;
        int c=next.codePointAt(0);
        if(Character.isWhitespace(c)||next.length()==1&&GLUES.indexOf(c)>=0)return;
        boolean back=".".equals(glueMark)&&(small&&Character.isLetter(c)||Character.isDigit(c));
        // Only a single period right behind a word: after "..." or "?." the next word just follows the space.
        if(back){int n=glueSpaced?3:2;CharSequence word=ic.getTextBeforeCursor(n,0);back=word!=null&&word.length()==n&&Character.isLetter(word.charAt(0));}
        if(back){undoGlue(ic);return;}
        // Before whitespace that was already there the swap wrote no space: a word typed on right there gets one first.
        if(!glueSpaced&&Character.isLetterOrDigit(c)){glueEnd=-1;if(ic.commitText(" ",1))moved(1);return;}
        if(CLOSING.indexOf(c)<0||!glueSpaced)return;
        CharSequence before=ic.getTextBeforeCursor(1,0);glueEnd=-1;
        if(before!=null&&before.length()==1&&before.charAt(0)==' '&&ic.deleteSurroundingText(1,0)){moved(-1);autoSpaceEnd=-1;ownSpaceEnd=-1;}
    }
    /** Delete right after punctuation that swapped with a space gives back what was typed: "gut. " becomes "gut .". */
    private boolean undoGlue(InputConnection ic){
        int end=glueEnd;String mark=glueMark,glued=glueSpaced?mark+" ":mark;glueEnd=-1;
        if(end<0||selectionRange||!composing.isEmpty()||end!=(expected>=0?expected:selection))return false;
        CharSequence before=ic.getTextBeforeCursor(glued.length(),0);
        if(before==null||!glued.contentEquals(before))return false;
        boolean deleted=false,done=false;
        ic.beginBatchEdit();
        try{deleted=ic.deleteSurroundingText(glued.length(),0);done=deleted&&ic.commitText(" "+mark,1);}
        finally{ic.endBatchEdit();}
        // A deletion taken but a mark refused still counts as this key's whole work: a normal delete on top would take one
        // more letter of the word (#255, PR #256 reworked).
        if(deleted&&!done){confirmedWrong="";confirmedRight="";autoSpaceEnd=-1;ownSpaceEnd=-1;expected=-1;syncEditor();return true;}
        if(!done)return false;
        // Without a space of its own the swap given back is one longer than what it replaces.
        if(!glueSpaced)end++;
        confirmedWrong="";confirmedRight="";autoSpaceEnd=-1;ownSpaceEnd=-1;expected=end;if(mark.length()==1)reglue=end;
        syncEditor();return true;
    }
    /** True when nothing follows the word under the cursor, i.e. it is the last word of the field. */
    private static boolean atFieldEnd(InputConnection ic,RevisitedWord target){
        int rest=target.start+target.word.length()-target.cursor;
        if(rest<0)return false;
        CharSequence after=ic.getTextAfterCursor(rest+1,0);
        return after!=null&&after.length()==rest;
    }
    /** The try-out field on the dictation page: it asks not to learn (so the keyboard counts it as restricted), but it is Satz' own plain text field, where swiping may be tried like dictation. */
    boolean voicePreviewEditor(){
        EditorInfo info=getCurrentInputEditorInfo();
        return info!=null&&getPackageName().equals(info.packageName)&&"ink.satz.voicePreview".equals(info.privateImeOptions)&&
            (info.inputType&(InputType.TYPE_MASK_CLASS|InputType.TYPE_MASK_VARIATION))==InputType.TYPE_CLASS_TEXT;
    }
    boolean dictationAllowed(){
        EditorInfo info=getCurrentInputEditorInfo();
        return !privateMode&&!prefs.getBoolean("private",false)&&(!restricted||info!=null&&getPackageName().equals(info.packageName)
                &&"ink.satz.voicePreview".equals(info.privateImeOptions)&&
                (info.inputType&(InputType.TYPE_MASK_CLASS|InputType.TYPE_MASK_VARIATION))==InputType.TYPE_CLASS_TEXT);
    }
    boolean commitDictation(String value){
        InputConnection ic=getCurrentInputConnection();track.kind(EditHistory.Kind.INSERT);
        if(!active||!dictationAllowed()||ic==null||!ic.commitText(value,1))return false;
        invalidatePending();board.reset();syncEditor();return true;
    }
    void prepareDictation(InputConnection ic){
        ic.finishComposingText();invalidatePending();syncEditor();
    }
    void insert(String value){
        if(secret())return;InputConnection ic=getCurrentInputConnection();if(ic==null)return;track.kind(EditHistory.Kind.INSERT);
        ic.finishComposingText();ic.commitText(value,1);invalidatePending();expected=-1;board.reset();syncEditor();
    }
    // ---- Swipe typing (switch "swipe", Beta, off by default; docs/research/swipe-tippen.md) ----------------------
    // Board hands over a finished swipe as the model's input. The word is read on the prediction worker (SwipeModel,
    // Predictor.swipe) and written like a word chosen in the strip, with its own space. Until anything else happens
    // the strip offers the swipe's other readings, a tap on one replaces the word, and Delete takes the whole word
    // back. A swiped word left standing counts in the memory as swiped (half weight); one taken back or replaced
    // does not, and a reading tapped in the strip counts as chosen. Nothing of the trace is kept.
    private volatile SwipeModel swipeModel;private boolean swipeMissing;
    private final SwipeWord swipedWord=new SwipeWord();
    /** predict() runs for the swipe's own edit, so the swiped word stays what it is; plainSpace: Space without the correction. */
    private boolean swipeOwn,plainSpace;
    /** The swiped word as it stands: the cursor after it, the spaces written around it and the state before it. */
    private int swipeEnd=-1,swipeBack=-1;private String swipeLead="",swipeTail="",swipeLearning="",swipeHistory="",swipeCue;private boolean swipeKeptSpace,swipeInside;
    /** On the prediction worker: the swipe model, once. Without it swiping stays off. */
    private void loadSwipe(){
        if(swipeModel!=null||swipeMissing||destroyed)return;
        try(java.io.InputStream in=getAssets().open("swipe.onnx")){swipeModel=SwipeModel.open(in);}catch(java.io.IOException|RuntimeException ignored){}
        swipeMissing=swipeModel==null;
        if(swipeModel!=null&&swipeExtra==null){try(java.io.InputStream in=getAssets().open(SwipeExtra.ASSET)){swipeExtra=SwipeExtra.load(in);}catch(java.io.IOException|RuntimeException|OutOfMemoryError e){swipeExtra=SwipeExtra.NONE;}
            swipeExtraWords=swipeExtra::contains;vault.memory.extra(swipeExtraWords);if(destroyed)vault.memory.releaseExtra(swipeExtraWords);}   // chosen twice in the strip, one stays the writer's own word
    }
    /**
     * Swiping over the letters writes words here: the switch is on, model and lexicon are loaded, and the field is a text
     * field (swipeField: also a browser's address or search bar, #310; never a password, e-mail address, incognito field or
     * private mode). In a restricted field the swipe reads without the personal memory and nothing is learned.
     * Not with TalkBack's touch exploration, where a finger moving over the keys reads them out.
     */
    boolean swipeOn(){
        if(!active||!prefs.getBoolean("swipe",false)||swipeModel==null||spelling==null||!(swipeField||restricted&&voicePreviewEditor())||privateMode||prefs.getBoolean("private",false)||raw||numeric||symbols||dictation.showing()||practiceEditor()||Board.split(this,prefs))return false; // the swipe model knows no gap (#338)
        android.view.accessibility.AccessibilityManager a=getSystemService(android.view.accessibility.AccessibilityManager.class);
        return a==null||!a.isTouchExplorationEnabled();
    }
    /**
     * A swipe began (Board.swipeMove): what its answer needs is made ready while the finger is still on its way, so
     * the first swipe is answered as quickly as the later ones (the lexicon's keys once per layout, the model's first run).
     */
    private boolean swipeWarm;private SwipeWords swipeWords;private SwipeExtra swipeExtra;private java.util.function.Predicate<String> swipeExtraWords;   // on the prediction worker; swipeExtra: German words only for swiping, loaded with the model
    private SwipeWords swipeWords(){if(swipeWords==null||swipeWords.predictor!=predictor)swipeWords=new SwipeWords(predictor,swipeExtra);return swipeWords;}
    void swipeBegan(SwipeKeys keys){
        worker.post(()->{
            try{
                SwipeModel model=swipeModel;if(predictor==null||model==null)return;
                swipeWords().ready(keys.layout);
                if(!swipeWarm){swipeWarm=true;model.steps(new float[SwipeTrace.POINTS*SwipeTrace.FEATURES],keys.basis);}
            }catch(RuntimeException ignored){}
        });
    }
    /** A swipe over the letters ended (Board.swipeUp). */
    void swiped(float[] features,SwipeKeys keys){
        if(!swipeOn())return;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        passClipOffer();board.typing();
        // A word being typed is closed as it stands, with its space: the swipe is the next word. No correction runs here,
        // because Delete after the swipe takes the swiped word back and could no longer undo it. Only the lone English "i"
        // (SpaceCorrection.englishI) is asked as at Space: "i" tapped and the next word swiped stays "i" otherwise (G, 09.12.2026).
        if(!composing.isEmpty()){plainSpace=!composing.equals("i");try{separator(" ");}finally{plainSpace=false;}if(!composing.isEmpty())return;}
        int ticket=++revision;if(queued!=null)worker.removeCallbacks(queued);
        // Right behind a sentence end the swipe brings the space that makes its word begin a sentence.
        CharSequence behind=ic.getTextBeforeCursor(1,0),before=ic.getTextBeforeCursor(SwipeWords.BEFORE,0);String written=before==null?"":before.toString();
        CharSequence chosen=ic.getSelectedText(0);String at=before==null?null:written,marked=chosen==null?"":chosen.toString();   // where the finger lifted, for writeSwipe
        boolean sentence=prefs.getBoolean("capital",true)&&behind!=null&&behind.length()==1&&".!?".indexOf(behind.charAt(0))>=0;
        boolean engine=prefs.getBoolean("learn",true)&&(!secret()||voicePreviewEditor()),upper=shift||sentence,caps=locked;Set<String> mistakes=engine?vault.mistakes():null;   // restricted field (#310): no personal memory
        String h=history,document=useEditor()?editorText:"";
        worker.post(()->{
            List<String> words=Collections.emptyList();
            try{
                SwipeModel model=swipeModel;
                if(predictor!=null&&model!=null){
                    predictor.personal(engine?vault.memory.view():null,mistakes,false);predictor.context(h,document);
                    float[] steps=model.steps(features,keys.basis);
                    if(steps!=null)words=swipeWords().read(steps,upper,features,keys,written);
                }
            }catch(RuntimeException ignored){}
            // Anything written or moved since the finger lifted: the swipe is dropped rather than put in the wrong place.
            // A move reported since then is checked first (#294): the answer waits for that check, which drops it if the move was not the keyboard's own.
            List<String> read=words;ui.post(new Runnable(){@Override public void run(){
                if(ticket!=revision||!active)return;if(selectionCheck){ui.postDelayed(this,SELECTION_CHECK_MS+1);return;}writeSwipe(read,caps,at,marked);}});
        });
    }
    private void writeSwipe(List<String> words,boolean caps,String at,String marked){
        InputConnection ic=getCurrentInputConnection();track.kind(EditHistory.Kind.PICK);
        if(ic==null||!composing.isEmpty()||!swipeOn()){predict();return;}
        // A move whose report has not reached the keyboard yet (#294, review): the text before the cursor or the selection
        // is no longer what it was when the finger lifted. The swipe is dropped, the report then does the rest.
        CharSequence now=at==null?null:ic.getTextBeforeCursor(SwipeWords.BEFORE,0),chosen=ic.getSelectedText(0);
        if(now!=null&&!at.contentEquals(now)||!marked.contentEquals(chosen==null?"":chosen)){predict();return;}
        if(caps){List<String> all=new ArrayList<>();for(String w:words)all.add(w.toUpperCase(Locale.ROOT));words=all;}
        if(!swipeKept())swipedWord.left();
        String value=swipedWord.decoded(words);swipeBack=-1;swipeEnd=-1;if(value==null){predict();return;}
        // The Vault draws the strip again when it learns (commitPending): until the word stands, that is part of this edit.
        swipeOwn=true;
        try{
            editedFrom="";restoredSpelling=false;manualShift=false;commitPending();clearUndo();
            if(selectionRange){expected=Math.min(selectionStart,selection);selectionRange=false;ui.removeCallbacks(externalSelection);selectionCheck=false;}
            CharSequence after=ic.getTextAfterCursor(1,0);
            // Next to text already there (at a word's end, before a word) the editor says afterwards where the cursor stands.
            boolean keptSpace=after!=null&&after.length()>0&&after.charAt(0)==' ',inside=midword||after!=null&&after.length()>0&&Character.isLetterOrDigit(after.charAt(0));
            String tail=keptSpace||after==null||after.length()==0||Character.isLetterOrDigit(after.charAt(0))?" ":"",lead=gapBefore(ic.getTextBeforeCursor(1,0));
            // The word first: an editor that declines it has lost nothing. A space found after the cursor is then taken and
            // written again behind the cursor; if the editor keeps it, it stays where it is and the word gets none of its own.
            // Between the check above and the editor taking the word the writer can still move the cursor (#305, E: 1 of 21
            // taps 20 ms after lifting). So the word is read back before anything after the cursor is touched (landed): standing
            // elsewhere, it is taken out there again and the swipe is dropped; the move stands and no letter of the writer's goes.
            boolean written;ic.beginBatchEdit();
            try{written=ic.commitText(lead+value,1);
                if(written&&at!=null&&!landed(ic,at,lead+value))written=false;
                if(written&&keptSpace&&!ic.deleteSurroundingText(0,1)){keptSpace=false;tail="";}
                if(written&&!tail.isEmpty())ic.commitText(tail,1);}finally{ic.endBatchEdit();} // the space on its own, in the same batch (see SPACE_IN_BATCH)
            if(!written){swipedWord.left();syncEditor();return;}
            clearTouchDraft();clearDecoder();if(play!=null)play.word(value);
            swipeLearning=learningContext;swipeHistory=history;swipeCue=memoryCue(learningContext);swipeLead=lead;swipeTail=tail;swipeKeptSpace=keptSpace;swipeInside=inside;
            moved(lead.length()+value.length()+tail.length());
            swipeStood(ic,value,WordMemory.Origin.SWIPED);
        }finally{swipeOwn=false;}
    }
    /** How much of the text before the cursor at the lift landed compares (an editor may give less than asked, #305 review). */
    private static final int LANDED_BEFORE=16;
    /**
     * Whether the swiped text (lead and word) was written where the finger lifted: the text before the cursor is the end of the
     * one read then (at) followed by it, or a shorter part of that (an editor that gives less). When it is not, but the written
     * text stands right before the cursor, the editor took it at a place the writer moved to in the meantime: it is taken out
     * again and false is returned. Any other text (an editor that changed it) keeps the word: nothing of the writer's is deleted.
     */
    private boolean landed(InputConnection ic,String at,String wrote){
        String want=at.substring(Math.max(0,at.length()-LANDED_BEFORE))+wrote;
        CharSequence now=ic.getTextBeforeCursor(want.length(),0);
        if(now==null)return true;String live=now.toString();
        if(want.endsWith(live)||!live.endsWith(wrote))return true;
        ic.deleteSurroundingText(wrote.length(),0);
        return false;
    }
    /** The swiped word, or the reading chosen for it, stands in the text: what the memory counts once it is left standing, and the state after it. */
    private void swipeStood(InputConnection ic,String value,WordMemory.Origin origin){
        boolean cue=prefs.getBoolean("learn",true)&&swipeTail.equals(" ")&&value.length()<=40&&WORD.matcher(value).matches();
        stageObservation(cue?value:"",swipeCue,origin);observedShadow=null;restoredWord="";
        learningContext=cue?appendLearningCue(swipeLearning,value):"";
        if(swipeTail.equals(" ")&&expected>=0){autoSpaceEnd=expected;halfway=expected-1;if(!swipeKeptSpace)ownSpaceEnd=expected;}
        swipeEnd=expected;midword=false;revisited=null;history=contextOf(swipeHistory+" "+value+" ");shift=locked;
        refreshEditor(ic);
        if(swipeInside)syncEditor();else{board.render();predict();}
    }
    /** The swiped word still stands right before the cursor, untouched since it was written. */
    private boolean swipeStands(InputConnection ic){
        String word=swipedWord.word();
        if(word==null||swipeEnd<0||swipeEnd!=(expected>=0?expected:selection)||!composing.isEmpty()||selectionRange)return false;
        String text=swipeLead+word+swipeTail;CharSequence before=ic.getTextBeforeCursor(text.length(),0);
        return before!=null&&text.contentEquals(before);
    }
    /**
     * What is remembered of the last swipe still holds: its word stands as written, or it was taken back and the cursor
     * has not left that place (then the same swipe brings the next reading). The strip is also drawn again without
     * a key (a setting, the Vault), so this is asked of the text, not of who calls.
     */
    private boolean swipeKept(){
        InputConnection ic=getCurrentInputConnection();if(ic==null)return false;
        if(swipedWord.word()!=null)return swipeStands(ic);
        return swipeBack>=0&&composing.isEmpty()&&!selectionRange&&swipeBack==(expected>=0?expected:selection);
    }
    /** A reading of the swipe tapped in the strip takes the swiped word's place; the memory then counts it as chosen. */
    private boolean replaceSwipe(InputConnection ic,String value){
        if(!swipeStands(ic))return false;track.kind(EditHistory.Kind.PICK);
        swipeOwn=true;
        try{
            String old=swipedWord.word();boolean written;ic.beginBatchEdit();
            // Nothing is written when the editor declines the deletion (as replaceBeforeCursor, #255); a reading it
            // declines after that leaves the old word standing again.
            try{boolean gone=ic.deleteSurroundingText(old.length()+swipeTail.length(),0);written=gone&&ic.commitText(value,1);
                if(gone){if(!written)ic.commitText(old,1);if(!swipeTail.isEmpty())ic.commitText(swipeTail,1);}}finally{ic.endBatchEdit();}
            if(!written)return false;
            dropObservation();clearUndo();countActivity(Vault.ActivityCount.ACCEPTED);
            moved(value.length()-old.length());swipedWord.chosen(value);
            swipeStood(ic,value,WordMemory.Origin.CHOSEN);return true;
        }finally{swipeOwn=false;}
    }
    /** Delete right after a swipe takes the whole word back, with the spaces it brought; a space it found stays, after the cursor as before (#295). */
    private boolean takeBackSwipe(InputConnection ic){
        if(!swipeStands(ic))return false;
        swipeOwn=true;
        try{
            int n=swipeLead.length()+swipedWord.word().length()+swipeTail.length();boolean gone;ic.beginBatchEdit();
            try{gone=ic.deleteSurroundingText(n,0);if(gone&&swipeKeptSpace)ic.commitText(" ",0);}finally{ic.endBatchEdit();} // 0: the cursor stays before the space
            if(!gone){swipedWord.left();swipeEnd=-1;return false;} // the editor keeps the word: Delete goes on as for any other text
            moved(-n);clearUndo();confirmedWrong="";confirmedRight="";swipedWord.takenBack();swipeEnd=-1;swipeBack=expected;
            String learned=swipeLearning;syncEditor();learningContext=learned;return true;
        }finally{swipeOwn=false;}
    }
    void delete(){
        restoredSpelling=false;
        if(board.searching){board.searchBack();return;}
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;pending="";learningContext="";dropObservation();track.kind(EditHistory.Kind.DELETE);
        if(play!=null)play.deleted();
        if(takeBackSwipe(ic))return;
        int reglue=this.reglue;this.reglue=-1;
        if(undoGlue(ic))return;
        confirmedWrong="";confirmedRight="";autoSpaceEnd=-1;ownSpaceEnd=-1;
        touchDraftIsCurrent();
        List<WordTap> previousTouch=pendingWordTaps;pendingWordTaps=null;
        if(undoCorrection(ic)){
            if(previousTouch!=null&&everydayTouch())wordTaps=previousTouch;
            return;
        }
        if(midword||resumed){
            RevisitedWord prior=wordAtCursor(ic);
            editedWordStart=prior!=null&&prior.cursor>prior.start?prior.start:-1;
        }
        if(!composing.isEmpty()){
            if(editedFrom.isEmpty()&&!secret()&&prefs.getBoolean("learn",true)&&spelling!=null&&
                composing.length()>=3&&!spelling.known(composing))editedFrom=composing;
            int cut=previous(composing),removed=composing.length()-cut;moved(-removed);
            if(decoderWord.equals(composing)&&decoderTaps.size()==composing.length()){decoderTaps=new ArrayList<>(decoderTaps.subList(0,cut));decoderWord=composing.substring(0,cut);}
            composing=composing.substring(0,cut);
            wordTaps.removeIf(sample->sample.index>=cut);
            if(composing.isEmpty()){editedFrom="";resumed=false;ic.commitText("",1);ic.finishComposingText();}else ic.setComposingText(composing,1);predict();return;
        }
        if(raw||secret()){sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);return;}
        CharSequence selected=ic.getSelectedText(0);
        if(selected!=null&&selected.length()>0)ic.commitText("",1);
        boolean respace=false;
        if(selected==null||selected.length()==0){CharSequence s=ic.getTextBeforeCursor(96,0);if(s==null||s.length()==0)sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            else{
                // Delete after a swap given back ("gut .") removes the mark: the space before it may take the next one again ("gut ,").
                int n=s.length();respace=reglue>=0&&reglue==(expected>=0?expected:selection)&&n>=3&&s.charAt(n-2)==' '&&GLUES.indexOf(s.charAt(n-1))>=0&&!Character.isWhitespace(s.charAt(n-3));
                ic.deleteSurroundingText(n-previous(s.toString()),0);
            }}
        expected=-1;
        if(respace){expected=reglue-1;ownSpaceEnd=expected;}
        if(selected==null||selected.length()==0)resumeEditedWord(ic);
        syncEditor();
    }
    private void resumeEditedWord(InputConnection ic){
        RevisitedWord target=wordAtCursor(ic);
        if(target==null||target.cursor!=target.start+target.word.length())return;
        if(ic.setComposingRegion(target.start,target.cursor)){
            composing=target.word;resumed=true;expected=target.cursor;
        }
    }
    static int previous(String s){android.icu.text.BreakIterator it=android.icu.text.BreakIterator.getCharacterInstance();it.setText(s);it.last();return Math.max(0,it.previous());}
    private boolean learnAtSend(InputConnection ic,String word,boolean separated){
        if(!active||secret()||!correctableField||!vault.ready||spelling==null||!prefs.getBoolean("learn",true)
            ||midword||resumed||selectionRange||word.isEmpty())return false;
        int n=word.length()+(separated?1:0);
        CharSequence before=ic.getTextBeforeCursor(n,0);
        if(before==null||before.length()!=n||!word.contentEquals(before.subSequence(0,word.length())))return false;
        if(separated&&Character.isLetterOrDigit(before.charAt(n-1)))return false;
        return spelling.known(word)||vault.keepsSpelling(word,true)||
            spelling.correct(word,de(),autoCapital,Collections.emptySet(),history)==null;
    }
    void enter(){
        if(board.searching){board.stopSearch();return;}track.kind(EditHistory.Kind.TYPE);
        EditorInfo e=getCurrentInputEditorInfo();InputConnection ic=getCurrentInputConnection();if(ic==null||e==null)return;
        int action=e.imeOptions&EditorInfo.IME_MASK_ACTION;
        if((e.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0&&action!=EditorInfo.IME_ACTION_NONE&&action!=EditorInfo.IME_ACTION_UNSPECIFIED){
            boolean separated=composing.isEmpty();
            String ending=separated?pending:composing,cue=separated?pendingCtx:learningContext;
            boolean remember=action==EditorInfo.IME_ACTION_SEND&&learnAtSend(ic,ending,separated);
            boolean finished=ic.finishComposingText();
            boolean dispatched=ic.performEditorAction(e.actionId!=0?e.actionId:action);
            if(finished&&dispatched){
                confirmTouchWord();
                stageTouchWord(composing,composing);
                confirmTouchWord();
            }
            if(remember&&finished&&dispatched){
                if(!confirmedWrong.isEmpty()&&ending.equals(confirmedRight))vault.practiceError(confirmedWrong,confirmedRight,Vault.day());
                vault.observe(cue,ending,Vault.day());
            }
            if(play!=null&&dispatched){if(finished&&!separated&&!composing.isEmpty())play.word(composing);if(action==EditorInfo.IME_ACTION_SEND)play.send();}   // the last word counts with every action; only Send sends
            if(finished&&dispatched&&action==EditorInfo.IME_ACTION_SEND){
                // Sending confirms the last word. A typed one only where the old rule learns it; one from the strip always.
                if(!separated){if(remember)stageObservation(composing,memoryCue(learningContext),composing.equals(restoredWord)?WordMemory.Origin.RESTORED:WordMemory.Origin.TYPED);}
                else if(!remember&&(observedOrigin==WordMemory.Origin.TYPED||observedOrigin==WordMemory.Origin.RESTORED))dropObservation();
                commitObservation();
            }
            invalidatePending();
        }else if(raw)sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);else separator("\n");
    }
    /** A field of several lines of text (a chat, a mail), where a new line has a place even when Enter sends. */
    boolean multiLine(){EditorInfo e=getCurrentInputEditorInfo();return e!=null&&!raw&&(e.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT&&(e.inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0;}
    /** A new line by holding Enter (Board), as Enter writes it where it has no action. */
    void newline(){if(board.searching)return;separator("\n");}
    void cursor(int key){InputConnection ic=getCurrentInputConnection();if(ic==null)return;int revising=keepRevision();ic.finishComposingText();invalidatePending();revisionStart=revising;expected=-1;sendDownUpKeyEvents(key);ui.postDelayed(sync,30);}
    private void legacyText(InputConnection ic,String text){
        KeyEvent[] events=KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if(events==null){ic.commitText(text,1);return;}
        for(KeyEvent event:events)ic.sendKeyEvent(event);
    }
    void switchLayout(){if(englishOnly())return;prefs.edit().putString("layout",de()?"QWERTY":"QWERTZ").apply();board.render();predict();}
    void privacy(){
        // The field's protection follows private mode at once, so a copy after private mode went off in this field counts again (review of #504).
        privateMode=!privateMode;sensitiveField=privateMode||clipProtected||passwordHere;forgetSentence();if(privateMode){CorrectionDiagnostics.clear();entryVisit.forget();entryLearning=false;entryWasPrivate=true;track.clear();}
        // Turned off: offers return; readEntry keeps this field out.
        else{EditorInfo editor=getCurrentInputEditorInfo();entryLearning=editor!=null&&entryLearning(editor);}
        addressSuggestions=optionalFieldSuggestions&&!privateMode;(pausing?prefs.edit():prefs.edit().remove(LearnPause.PREF)).putBoolean("private",privateMode).apply(); // by hand, either way, ends a learning pause (#323)
        // Off: the field keeps a history again from here on; what came before (cleared when private input came on) stays gone (#563).
        if(!privateMode)track.field(autofillField,keepsHistory(),selectionStart,selection);
        InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.finishComposingText();
        invalidatePending();board.reset();syncEditor();listen();
        // Charakter keeps nothing from private writing: on, the play ends at once (what came before stays a best); off, it starts again.
        if(play!=null){play.finish();play=null;}if(!privateMode)play=CharakterPlay.open(this);board.stage(play);
    }
    // ---- learning pause (#323) -------------------------------------------------------------------
    /** Holding Private: private input for an hour (LearnPause); held again during the pause, the hour starts anew. Private input
     *  that is on for good stays so. Tapping Private works as before and also ends a pause. */
    void pausePrivacy(){
        if(privateMode&&LearnPause.until(prefs)==0)return;
        LearnPause.start(prefs,System.currentTimeMillis());
        if(!privateMode){pausing=true;try{privacy();}finally{pausing=false;}}else board.reset();
        schedulePauseEnd();
    }
    /** Private input changed outside the keyboard (#354): an open keyboard switches as by a tap, keeping a pause's end; a hidden
     *  one only takes the value, as onStartInputView would. */
    private final Runnable privateSync=()->{
        if(destroyed)return;boolean want=prefs.getBoolean("private",false);
        if(want!=privateMode){if(active){pausing=true;try{privacy();}finally{pausing=false;}}else privateMode=want;}
        schedulePauseEnd();
    };
    /** Set while pausePrivacy turns private input on, so privacy() keeps the pause's end. */
    private boolean pausing;
    /** End of the running pause, or 0. */
    long pauseUntil(){return privateMode?LearnPause.until(prefs):0;}
    private final Runnable pauseEnd=()->{
        // The pause is over: private input goes off as by a tap, also with the keyboard open; otherwise look again later.
        if(LearnPause.expire(prefs,System.currentTimeMillis())){if(privateMode&&active)privacy();else privateMode=prefs.getBoolean("private",false);}
        else schedulePauseEnd();
    };
    private void schedulePauseEnd(){
        ui.removeCallbacks(pauseEnd);long until=LearnPause.until(prefs);
        if(until>0)ui.postDelayed(pauseEnd,Math.max(0,Math.min(LearnPause.HOUR,until-System.currentTimeMillis()))+50);
    }

    // ---- Undo and Redo (the maintainer's choice A of 2026-12-10, docs/research/rueckgaengig.md) ---------------------------------------
    /** A history is kept where nothing protects the field: no password or protected field, no private input, no raw editor. */
    private boolean keepsHistory(){return !secret()&&!raw&&!offerless;}
    boolean canUndo(){EditHistory h=track.history();return active&&!secret()&&h!=null&&h.canUndo();}
    boolean canRedo(){EditHistory h=track.history();return active&&!secret()&&h!=null&&h.canRedo();}
    /** Changes with every new edit and with another field's history: the strip's Undo row stays until it changes. */
    long editMark(){EditHistory h=track.history();return h==null?-1:((long)System.identityHashCode(h)<<32)|(h.edits()&0xffffffffL);}
    /** The text a deletion of marked text took away, while nothing else happened after it and the offer was not put away. */
    String deletedOffer(){
        EditHistory h=track.history();EditHistory.Step last=active&&h!=null&&!board.searching?h.last():null;
        return last!=null&&last.kind==EditHistory.Kind.CUT&&!last.dismissed&&!last.removed.trim().isEmpty()?last.removed:null;
    }
    void dismissDeletedOffer(){EditHistory h=track.history();EditHistory.Step last=h==null?null:h.last();if(last!=null)last.dismissed=true;board.paintStrip();}
    /** Takes back (or does again) Satz's newest step in this field. The field must still show exactly what the step left, or
     *  nothing changes and the history ends there: no text is lost, nothing is written twice. */
    void undoEdit(boolean redo){
        InputConnection ic=getCurrentInputConnection();if(ic==null||!active||board.searching)return;
        if(secret()){track.clear();board.paintStrip();return;}
        int revising=keepRevision();
        EditHistory h=track.history();EditHistory.Step next=h==null?null:redo?h.nextRedo():h.newest();
        boolean tapped=next!=null&&next.tail>0&&next.inserted.equals(next.tailFor);int tail=tapped?next.tail:0;
        int at=track.undo(ic,redo);
        if(at>=0&&tapped&&ic.setSelection(at+tail,at+tail))at+=tail;   // back where the cursor stood after the tap (#595, #584)
        if(at>=0&&tapped&&!redo&&next.sentence)countActivity(Vault.ActivityCount.CHECK_UNDONE);
        // A taken sentence taken back: its pairs rest as a correction taken back does (review of #613, K1).
        if(at>=0&&!redo&&next!=null&&next.taught!=null&&!secret()&&prefs.getBoolean("learn",true))for(String[] p:next.taught)vault.rejectRepair(p[0],p[1],Vault.day());
        invalidatePending();revisionStart=revising;
        if(at>=0){expected=at;selectionStart=selection=at;selectionRange=false;}else expected=-1;
        syncEditor();board.paintStrip();
    }

    // ---- actions for marked text (#320) -----------------------------------------------------------
    /** The markings before each action of the row, newest last, while the field still shows the newest result (memory only).
     *  Undo takes them back one at a time and stays in the strip until the row is back at its start (maintainer, 2026-12-11). */
    private final java.util.ArrayDeque<TextActions.Undo> textUndo=new java.util.ArrayDeque<>();
    /** Marked text gets the actions in the strip; never in protected fields, never longer than TextActions.MAX. */
    boolean textActionsOffered(){
        int length=Math.abs(selection-selectionStart);
        // Private input and a learning pause keep them: they store and learn nothing (review of #353). Protected fields do not.
        return active&&selectionRange&&composing.isEmpty()&&!restricted&&!raw&&!numeric&&length<=TextActions.MAX&&!dictation.showing();
    }
    /** German quotes „…“ unless the typing language is English only; the layout does not decide (QWERTY with German, E of #353). */
    boolean germanQuotes(){return !englishOnly();}
    /** Undo is offered while the marking is still the result of the last action at the same place. */
    boolean textUndoOffered(){
        TextActions.Undo u=textUndo.peekLast();int start=Math.min(selectionStart,selection);
        return u!=null&&selectionRange&&start==u.start&&Math.abs(selection-selectionStart)==u.after.length();
    }
    void textAction(TextActions.Kind kind){
        InputConnection ic=getCurrentInputConnection();if(ic==null||!textActionsOffered())return;track.kind(EditHistory.Kind.INSERT);
        int start=Math.min(selectionStart,selection),end=Math.max(selectionStart,selection);
        // Read whole or not at all: a marking the editor gives back cut short is never rewritten.
        CharSequence marked=ic.getSelectedText(0);if(!TextActions.whole(marked,start,end))return;
        String before=marked.toString(),after=TextActions.apply(kind,before,germanQuotes());
        // A result past the limit could not be marked whole again, so neither undone nor taken further: not written (review).
        if(after==null||after.length()>TextActions.MAX)return;
        // The row goes on only while the marking is still the last result, also in its text (review of #353).
        // Each action of the row is one step back; a marking that is not the row's last result starts a new row.
        TextActions.Undo last=textUndo.peekLast();if(last==null||!textUndoOffered()||!last.after.contentEquals(marked))textUndo.clear();
        replaceMarking(ic,after,start);textUndo.addLast(new TextActions.Undo(before,after,start));
        while(textUndo.size()>TextActions.STEPS)textUndo.removeFirst();board.textActionDone();
    }
    void undoTextAction(){
        InputConnection ic=getCurrentInputConnection();TextActions.Undo u=textUndo.peekLast();if(ic==null||u==null||!textUndoOffered())return;track.kind(EditHistory.Kind.INSERT);
        int start=Math.min(selectionStart,selection),end=Math.max(selectionStart,selection);
        CharSequence marked=ic.getSelectedText(0);if(!TextActions.whole(marked,start,end))return;
        String back=u.back(marked,start);if(back==null)return;
        // The step before stays: its result is what the marking shows now, so Undo stays for it (three actions, three taps).
        replaceMarking(ic,back,start);textUndo.removeLast();board.textActionDone();
    }
    /** One batch: the marking becomes text and stays marked, so the next action takes it up. */
    private void replaceMarking(InputConnection ic,String text,int start){
        commitPending();clearUndo();invalidatePending();expected=-1;
        ic.beginBatchEdit();try{ic.finishComposingText();ic.commitText(text,1);ic.setSelection(start,start+text.length());}finally{ic.endBatchEdit();}
        selectionStart=start;selection=start+text.length();selectionRange=!text.isEmpty(); // as the editor will report it
    }

    /** Vibration strength 0–4. Levels 1–3 are the three earlier styles (tick, click, heavy click), which a stored hapticStyle 0–2 becomes. */
    static int hapticLevel(android.content.SharedPreferences prefs){
        return Math.max(0,Math.min(4,prefs.contains("hapticLevel")?prefs.getInt("hapticLevel",2):Math.max(0,Math.min(2,prefs.getInt("hapticStyle",1)))+1));
    }
    private boolean amplitude;
    private Vibrator vibrator;private Boolean motor;
    /**
     * Key feedback through the vibration motor (VIBRATE permission), like the system keyboards: Android's
     * touch feedback setting, which a normal app cannot override since Android 13, no longer silences the keys. Without a
     * motor (or the permission) it falls back to the view's haptic feedback.
     */
    void feedback(View v){if(prefs.getBoolean("haptic",true)){
        int level=hapticLevel(prefs);
        // Looked up once: a permission check and the motor query are calls into the system, too slow for every key.
        if(motor==null){vibrator=getSystemService(Vibrator.class);motor=vibrator!=null&&vibrator.hasVibrator()&&checkSelfPermission(android.Manifest.permission.VIBRATE)==android.content.pm.PackageManager.PERMISSION_GRANTED;
            amplitude=motor&&vibrator.hasAmplitudeControl();}
        if(motor){
            try{
                // The outer levels need a motor that can set its strength; without one they fall back to the nearest style.
                VibrationEffect effect=level==0&&amplitude?VibrationEffect.createOneShot(8,48):level==4&&amplitude?VibrationEffect.createOneShot(22,255)
                    :Build.VERSION.SDK_INT>=29?VibrationEffect.createPredefined(level<=1?VibrationEffect.EFFECT_TICK:level>=3?VibrationEffect.EFFECT_HEAVY_CLICK:VibrationEffect.EFFECT_CLICK)
                    :VibrationEffect.createOneShot(level<=1?8:level>=3?25:15,VibrationEffect.DEFAULT_AMPLITUDE);
                // Usage stated, not derived from the effect: a click left unclassified may be filed as touch feedback again. Its strength
                // then follows the media vibration setting (T).
                if(Build.VERSION.SDK_INT>=33)vibrator.vibrate(effect,VibrationAttributes.createForUsage(VibrationAttributes.USAGE_UNKNOWN));else vibrator.vibrate(effect);
                return;
            }catch(RuntimeException refused){motor=false;}
        }
        v.performHapticFeedback(level<=1?HapticFeedbackConstants.CLOCK_TICK:level>=3?HapticFeedbackConstants.VIRTUAL_KEY:HapticFeedbackConstants.KEYBOARD_TAP);
    }}
    /** Settings at their start page, whatever page was left open there (maintainer, 2026-12-11): an open Settings gets the
     * intent too (onNewIntent), as a task that is only brought to the front would show its last page. */
    void settings(){settings(null);}
    /** Nothing in the field around the cursor, read from the editor (the strip editor's Tools tap; not on every key). */
    boolean fieldEmpty(){
        InputConnection ic=getCurrentInputConnection();if(ic==null||!composing.isEmpty())return false;
        CharSequence before=ic.getTextBeforeCursor(1,0),after=ic.getTextAfterCursor(1,0);return (before==null||before.length()==0)&&(after==null||after.length()==0);
    }
    /** Settings at one of the pages the keyboard may open directly (Settings.asked), such as "Design" from the strip editor. */
    void settings(String page){startActivity(new Intent(this,Settings.class).putExtra("page",page).putExtra(Settings.FRESH,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
    void predict(){
        int ticket=++revision;if(queued!=null)worker.removeCallbacks(queued);
        if(!active||board==null)return;
        offer=findOffer();   // emojiOffer stays until the next strip: chooseEmoji checks it against the word typed
        // While the swiped word stands untouched the strip offers the swipe's other readings.
        if(!swipeOwn&&!swipeKept())swipedWord.left();
        if(swipedWord.word()!=null&&swipeEnd>=0){
            List<String> others=swipedWord.others();
            if(!others.isEmpty()){entryOffers.clear();board.suggestions(others.subList(0,Math.min(3,others.size())));return;}
        }
        if((secret()&&!addressSuggestions)||midword&&revisited==null||board.searching){entryOffers.clear();board.suggestions(Collections.emptyList());return;}
        boolean generic=addressSuggestions;
        RevisitedWord target=revisited;
        boolean reviewing=target!=null||resumed&&!restoredSpelling&&!secret();
        boolean manualCapitalOffer=!reviewing&&!secret()&&!autoCapital&&composing.length()>=4
            &&Character.isUpperCase(composing.codePointAt(0));
        String h=generic?"":history,p=target==null?composing:target.word;boolean german=de(),upper=shift,umlautKeys=german&&prefs.getBoolean("umlautKeys",false);
        // The letters of a revisited word before the cursor are no word of the text: "oth" in "oth|er" came back as an offer.
        String document=useEditor()?withoutRevisitedPart(editorText,target):"";
        List<float[]> taps=!generic&&target==null&&!reviewing&&!secret()&&decoderWord.equals(p)&&decoderTaps.size()==p.length()?new ArrayList<>(decoderTaps):null;
        TouchModel keys=taps==null?null:touchModel;
        List<String> personal=generic?Collections.emptyList():prefs.getBoolean("learn",true)?vault.personal(h,p):explicitOnly(p);
        // The switch "Suggest phrases" (off by default, maintainer's decision of 03.12.2026) covers the phrases of Predictor.phrase.
        // The learned phrase of the Vault stays as before, independent of it: switching it on adds, off removes nothing old.
        boolean phraseSlot=!generic&&!secret()&&!resumed&&!midword&&!selectionRange&&target==null&&!reviewing&&prefs.getBoolean("phrases",false);
        String phrase=!secret()&&!resumed&&!midword&&!selectionRange&&prefs.getBoolean("learn",true)
            ?vault.prefixedPhrase(h,p,personal):null;
        String repair=!generic&&personal.isEmpty()?vault.repair(p,prefs.getBoolean("learn",true)):null;
        boolean shadow=!generic&&target==null&&!reviewing;
        // Personal engine, stage 1: the counting memory ranks learned words in the predictor, so they no longer go first.
        // Dictionary entries and shortcuts keep their place; a learned phrase keeps the third slot it has today.
        boolean engine=!generic&&!secret()&&prefs.getBoolean("learn",true);
        List<String> first=personal;
        if(engine){
            first=explicitOnly(p);
            if(phrase==null)for(String w:personal)if(w.indexOf(' ')>0&&!first.contains(w))phrase=w;
        }
        Set<String> mistakes=engine?vault.mistakes():null;
        boolean keepGeneral=engine&&shadow&&memoryLearning()&&shadowCounting();
        final String learnedPhrase=phrase;final List<String> leading=first;
        final List<String> offers=target==null&&!reviewing?entryOffers(p,engine):Collections.emptyList();final boolean entryField=entryKind!=null;
        // Stage 2: at a sentence start the strip shows before a letter only the sentence starts the memory has learned, with
        // the switch "Suggestions at sentence start" (decision of 02.12.2026; off by default since 15.12.2026). After a
        // finished sentence general sentence starts fill it up to three (decision of 15.12.2026); an empty field stays as it was.
        boolean sentenceStart=p.isEmpty()&&h.isEmpty();
        WordMemory.View memoryView=engine&&sentenceStart&&prefs.getBoolean("sentenceStarts",false)?vault.memory.view():null;
        boolean starts=memoryView!=null&&memoryView.startRow>=0;
        InputConnection startIc=sentenceStart&&!generic&&!secret()&&target==null&&!reviewing?getCurrentInputConnection():null;
        // Only once the sentence end has its space or new line, as the automatic capital waits for it (#177): right after the
        // mark the strip would offer "ich" in small letters (#511), and "www.google." is no sentence end.
        final String previous=startIc==null||!sentenceEndBefore(startIc)?"":previousSentence(startIc);final boolean fill=!previous.isEmpty();
        if(sentenceStart&&!starts&&!fill&&personal.isEmpty()&&offers.isEmpty()){entryOffers.clear();board.suggestions(Collections.emptyList());if(shadow)recordShadow(p,Collections.emptyList(),Collections.emptyList());return;}
        queued=()->{
            if(ticket!=revision)return;List<String> base=Collections.emptyList(),general=null;
            if(predictor!=null){
                predictor.personal(engine?vault.memory.view():null,mistakes,keepGeneral);predictor.sentenceStarts(prefs.getBoolean("sentenceStarts",false));predictor.phrases(phraseSlot);
                predictor.context(h,document);updatePredictionHealth();
                // At a sentence start the general model knows no sentence starts (it offered "is", "and", "has"): only the learned
                // ones come from it, the general ones from generalStarts below.
                base=sentenceStart&&!starts?Collections.emptyList():predictor.suggest(p,german,umlautKeys,false,taps,keys);
                // Without the memory a sentence start shows the general sentence starts, so that is the general strip there.
                if(keepGeneral)general=sentenceStart?(fill?predictor.generalStarts(previous,german,3):Collections.emptyList()):predictor.withGeneral(()->predictor.suggest(p,german,umlautKeys,false,taps,keys));
                if(target!=null&&spelling!=null)base=spelling.rankForEdit(base,p,target.following);
            }
            LinkedHashMap<String,String> words=new LinkedHashMap<>();
            if(reviewing&&spelling!=null&&!p.isEmpty()){
                String correction=spelling.correct(p,german,Character.isUpperCase(p.codePointAt(0)),Collections.emptySet(),h);
                if(correction!=null)words.put(Predictor.norm(correction),correction);
            }
            for(String w:leading)words.putIfAbsent(Predictor.norm(w),w);
            String normalized=Predictor.norm(p);
            if(reviewing&&spelling!=null&&!p.isEmpty()&&p.equals(normalized)){
                String display=spelling.display(normalized,false);
                if(!display.equals(p))words.putIfAbsent(normalized,display);
            }
            // Keep the first ordinary completion available while offering a repair for a manually capitalized noun.
            String capitalRepair=manualCapitalOffer&&spelling!=null?
                spelling.correct(p,german,true,Collections.emptySet(),h):null;
            for(String w:base){
                if(capitalRepair!=null&&!words.isEmpty())words.putIfAbsent(Predictor.norm(capitalRepair),capitalRepair);
                if(repair!=null&&words.size()==2)words.putIfAbsent(Predictor.norm(repair),repair);
                words.putIfAbsent(Predictor.norm(w),upper?Predictor.upper(w):w);
            }
            if(capitalRepair!=null)words.putIfAbsent(Predictor.norm(capitalRepair),capitalRepair);
            if(repair!=null)words.putIfAbsent(Predictor.norm(repair),repair);
            if(target!=null){
                if(p.equals(words.get(normalized))||!p.equals(normalized))words.remove(normalized);
                if(predictor!=null&&words.size()<3&&p.length()>=4){
                    String prefix=p.substring(0,p.offsetByCodePoints(p.length(),-2));
                    for(String w:predictor.suggest(prefix,german,umlautKeys,false))
                        if(!w.equalsIgnoreCase(p))words.putIfAbsent(Predictor.norm(w),w);
                }
                // Still a free place (a known word like "other" has few longer forms): words one letter away, so no place stays empty.
                if(predictor!=null&&words.size()<3)for(String w:predictor.neighbours(p,3)){
                    if(words.size()>=3)break;if(!w.equalsIgnoreCase(p))words.putIfAbsent(Predictor.norm(w),w);
                }
            }
            if(predictor!=null&&fill&&words.size()<3)for(String w:predictor.generalStarts(previous,german,3+words.size())){
                if(words.size()>=3)break;words.putIfAbsent(Predictor.norm(w),upper?Predictor.upper(w):w);
            }
            if(predictor!=null&&words.size()<3){
                for(String candidate:predictor.wholeWordRepairs(p,german)){
                    words.putIfAbsent(Predictor.norm(candidate),candidate);
                    if(words.size()==3)break;
                }
            }
            // A long word has few forms and nothing one letter away ("Straftatbestand" showed one word, 16.12.2026): words
            // that begin like it fill what is still free, after everything else, so no word changes its place. A word the lexicon
            // hardly knows takes them from the first word of the strip when that one is known: "ausserhalb" gets "außerdem" and
            // "außerordentlich" from "außerhalb", not "aussehen".
            if(predictor!=null&&target!=null&&words.size()<3){
                String source=p;
                if(!predictor.known(p))for(String w:words.values()){if(predictor.known(w))source=w;break;}
                Set<String> shown=new HashSet<>();for(String k:words.keySet())shown.add(Predictor.fold(k));
                for(String w:predictor.relatives(source,h,3)){
                    // Also from another source no beginning of the word itself (#515); "California's" beside "California’s" is one word (#170).
                    String key=Predictor.norm(w);
                    if(words.size()>=3)break;if(!w.equalsIgnoreCase(p)&&!Predictor.norm(p).startsWith(key)&&shown.add(Predictor.fold(key)))words.putIfAbsent(key,w);
                }
            }
            List<String> result=new ArrayList<>(words.values());
            if(learnedPhrase!=null&&!result.contains(learnedPhrase))result.add(Math.min(2,result.size()),learnedPhrase);
            // Multi-word phrase (docs/research/mehrwort-wendungen.md): the first word carried on where the next words almost
            // always follow it, in the slot of the learned phrase, which keeps it where it has one. Only offered, never inserted.
            else if(learnedPhrase==null&&phraseSlot&&predictor!=null){
                String carried=predictor.phrase(result,p);
                if(carried!=null&&!result.contains(carried))result.add(Math.min(2,result.size()),carried);
            }
            // A word that clearly names an emoji brings it to the third place while it is typed (EmojiWords).
            String emoji=emojiFor(p,target==null&&!reviewing&&!generic);
            if(emoji!=null){result.remove(emoji);result.add(Math.min(2,result.size()),emoji);}
            final String emojiShown=emoji;
            List<String> generalStrip=general!=null?general:base;
            if(entryField){result.removeAll(offers);result.addAll(0,offers);}
            else for(String e:offers)if(!result.contains(e))result.add(Math.min(1,result.size()),e);
            ui.post(()->{if(active&&ticket==revision&&board!=null){entryOffers.clear();entryOffers.addAll(offers);emojiOffer=emojiShown;emojiWord=p;board.suggestions(result);if(shadow)recordShadow(p,emojiShown==null?result:withoutEmoji(result,emojiShown),generalStrip);}});
        };worker.post(queued);
    }
    // A date after "morgen" or "Freitag" (#322), a result after "12*7=" or "5 km in mi" (#321): one place in the strip, only on a tap.
    private StripOffer offer;
    /** A field that may be a password field (also one named so only by its placeholder): never an offer there. */
    private boolean offerless;
    StripOffer stripOffer(){return active&&offer!=null&&!secret()&&!offerless&&!selectionRange?offer:null;}
    /** Reads the end of the text before the cursor where an offer can be: after a word, a space or a sign, or at a unit after "in". */
    private StripOffer findOffer(){
        if(secret()||offerless||midword||selectionRange||revisited!=null||board.searching)return null;
        // While a word is typed the text is read only for a unit after "in" ("5 km in mi"), so not on every letter.
        if(!composing.isEmpty()&&(StripOffer.Unit.of(composing)==null||!history.matches("(?:.* )?(?:in|to|into|nach)")))return null;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return null;
        CharSequence before=ic.getTextBeforeCursor(64,0);if(before==null||before.length()==0)return null;
        String t=before.toString();if(t.length()==64){int cut=t.indexOf(' ');if(cut<0)return null;t=t.substring(cut+1);} // a whole start
        StripOffer o=composing.isEmpty()&&t.endsWith(" ")&&!t.endsWith("= ")?StripOffer.date(t,java.time.LocalDate.now()):null;
        return o!=null?o:StripOffer.calc(t,de());
    }
    /** The tap on the offer: what it names is checked against the text once more, then written as one edit. */
    void useStripOffer(StripOffer o){
        InputConnection ic=getCurrentInputConnection();if(ic==null||o==null||!o.toString().equals(String.valueOf(findOffer())))return;
        clearUndo();commitPending();track.kind(EditHistory.Kind.INSERT);
        ic.beginBatchEdit();
        try{
            if(!composing.isEmpty()){ic.finishComposingText();composing="";clearDecoder();}
            CharSequence gone=o.remove==0?"":ic.getTextBeforeCursor(o.remove,0);
            if(gone==null||gone.length()!=o.remove)return;
            // One replace where the editor confirms the place, so one Undo brings the text back whole (#584); otherwise as before.
            int cursor=expected>=0?expected:selection;
            if(o.remove>0&&cursor>=o.remove&&cursorAt(ic,cursor,gone.toString())&&ic.setComposingRegion(cursor-o.remove,cursor)){
                if(ic.commitText(o.insert,1)){moved(o.insert.length()-o.remove);noteTail(cursor-o.remove+o.insert.length(),o.insert.length(),false);}else ic.finishComposingText();
            }else if(o.remove==0||ic.deleteSurroundingText(o.remove,0)){moved(-o.remove);
                // An editor that took the deletion but refuses the text gets back what was there.
                if(ic.commitText(o.insert,1))moved(o.insert.length());else if(o.remove>0&&ic.commitText(gone,1))moved(o.remove);}
        }finally{ic.endBatchEdit();}
        offer=null;resumed=false;midword=false;CharSequence b=ic.getTextBeforeCursor(192,0);history=contextOf(b==null?"":b.toString());
        refreshEditor(ic);predict();
    }
    // Emoji in the strip (EmojiWords): read once on the worker, offered only for the word it was found for.
    private volatile java.util.Map<String,String> emojiWords;private boolean emojiWordsFailed;
    private String emojiOffer,emojiWord="";
    /** The word is written by choose() because its emoji was tapped: it was typed whole, so the memory counts it as typed. */
    /** The emoji for the word being typed, on the worker thread; null where none, off, or in a protected field. */
    private String emojiFor(String word,boolean plain){
        if(!plain||word.length()<2||secret()||offerless||!prefs.getBoolean("emojiSuggest",true))return null;
        if(emojiWords==null&&!emojiWordsFailed){
            try(java.io.InputStream in=getAssets().open("emoji.tsv")){emojiWords=EmojiWords.read(in);}catch(java.io.IOException e){emojiWordsFailed=true;}
        }
        java.util.Map<String,String> m=emojiWords;return m==null?null:m.get(word.toLowerCase(Locale.ROOT));
    }
    private static List<String> withoutEmoji(List<String> strip,String emoji){List<String> l=new ArrayList<>(strip);l.remove(emoji);return l;}
    /** The emoji tapped in the strip: the word is ended as if chosen, the emoji follows with its own space, in one edit. */
    private boolean chooseEmoji(InputConnection ic,String emoji){
        if(composing.isEmpty()||!composing.equals(emojiWord)||!emoji.equals(emojiOffer))return false;
        // Wahl des Maintainers (10.12.2026): das Emoji ersetzt das getippte Wort, es wird nicht gelernt und nicht gezählt.
        String word=composing;emojiOffer=null;clearUndo();clearTouchDraft();track.kind(EditHistory.Kind.PICK);
        if(!ic.commitText(emoji+" ",1))return true;
        moved(emoji.length()+1-word.length());autoSpaceEnd=expected;ownSpaceEnd=expected;halfway=expected-1;
        composing="";resumed=false;midword=false;history=contextOf(history+" ");shift=locked;clearDecoder();entryOffers.clear();
        predict();return true;
    }
    private List<String> explicitOnly(String p){
        if(p.isEmpty())return Collections.emptyList();return vault.explicit(p);
    }
    // The listener stays registered while the service lives, not only while the keyboard shows: what is copied with the keyboard
    // hidden (a copy button on a page, a selection's Copy) is captured then. Android lets only the selected keyboard read the
    // clipboard in the background; opening the keyboard reads the current clip once more in case a copy was missed.
    private void listen(){if(!prefs.getBoolean("clips",true)){unlisten();return;}if(!listening){clipboard.addPrimaryClipChangedListener(clipListener);listening=true;}}
    private void unlisten(){if(listening){clipboard.removePrimaryClipChangedListener(clipListener);listening=false;}}
    // Quick paste (maintainer's wish of 2026-12-04). Holding the clipboard tool inserts what was copied last; for three minutes
    // after a copy or a cut the copied text stands in the strip until the next key, and leaves it by itself when the time is up.
    // Both read the clipboard when asked and keep no text: in memory only the time stamps of the clip whose offer was used
    // (gone everywhere) and of the clip whose offer a key passed over (gone in that field; another field offers it again), and
    // for one minute after a use a hash and a SHA-256 of the used text (see markUsed), then cleared; while text is offered in a
    // field, the same two values of it (forgetOffered: gone with the use, the field or the end of the offer).
    private long clipOffered,clipUsed,clipPassed,clipSecret;private long clipUsedAt;private int clipUsedHash,clipOfferedHash;private byte[] clipUsedDigest,clipOfferedDigest;private int clipWords;private boolean clipLetter;private boolean offeredSecret;static final long CLIP_OFFER_MS=180000L;static final int CLIP_OFFER_CHARS=65536;
    private final ClipboardManager.OnPrimaryClipChangedListener offerListener=()->{if(active&&composing.isEmpty()&&board!=null)board.suggestionsAgain();};
    private final Runnable clipOfferEnds=()->{forgetOffered();if(active&&board!=null)board.suggestionsAgain();};
    /** The check values of the text on offer, needed only while it is offered (dismissClipOffer); memory only. */
    private void forgetOffered(){clipOfferedHash=0;clipOfferedDigest=null;}
    /** Where copied text may be pasted: every field that takes text, also those without suggestions (an address, an email, a
     * search, a number), but not a password field (also one known only by its placeholder), a field that asks not to learn (an
     * incognito tab) or private mode. A field that takes only numbers takes only a clip without letters. */
    private boolean clipField(CharSequence t){
        EditorInfo e=getCurrentInputEditorInfo();
        return !raw&&!clipProtected&&(e==null||!passwordField(e))&&!privateMode&&!prefs.getBoolean("private",false)&&(!numeric||t==null||t.codePoints().noneMatch(Character::isLetter));
    }
    /** Where the key preview stays off: a password field (also one known only by its placeholder), a field that asks not to learn
     * (an incognito tab), a field that hands over raw keys (a terminal may ask for a password there) and private mode. Everywhere
     * else it shows, also in fields without suggestions (an address, an email, a search): up to 0.8.12 it followed {@link #secret()},
     * so it stayed off in many apps' search and address fields and seemed to come and go (07.12.2026). */
    boolean previewHidden(){
        EditorInfo e=getCurrentInputEditorInfo();
        return raw||clipProtected||(e!=null&&passwordField(e))||privateMode||prefs.getBoolean("private",false);
    }
    /** The text copied last, or null when there is none (or the clipboard cannot be read). */
    /** The copied text a new snippet may start from: plain text, not marked sensitive, not from a protected field (null else). */
    String snippetClip(){
        if(secret())return null;
        try{ClipData clip=clipboard.getPrimaryClip();ClipDescription d=clip==null?null:clip.getDescription();
            if(d==null||!d.hasMimeType("text/*")||d.getExtras()!=null&&d.getExtras().getBoolean("android.content.extra.IS_SENSITIVE",false))return null;
        }catch(SecurityException e){return null;}
        String t=copied();return t==null||t.trim().isEmpty()?null:t.trim();
    }
    String copied(){
        try{ClipData clip=clipboard.getPrimaryClip();if(clip==null||clip.getItemCount()==0)return null;CharSequence t=clip.getItemAt(0).coerceToText(this);
            return t==null||t.length()==0?null:t.toString();}catch(SecurityException e){return null;}
    }
    /** Inserts what was copied last and passes its strip offer over, as tapping the offer would (#183). */
    void quickPaste(){
        String t=copied();if(t==null||!clipField(t))return;
        try{ClipData clip=clipboard.getPrimaryClip();ClipDescription d=clip==null?null:clip.getDescription();if(d!=null&&d.getTimestamp()>0)markUsed(d.getTimestamp(),t);}catch(SecurityException e){}
        paste(t);
    }
    /** The text to offer in the strip: copied or cut in the last three minutes, plain text, not marked sensitive, not yet used
     * or passed over, and only where nothing is being typed in a field that may take it (clipField), also one without
     * suggestions (an address, an e-mail), where Board keeps the Private switch beside it. */
    String clipOffer(){
        boolean secretField=secretClipField();
        if(!active||!composing.isEmpty()||!secretField&&!clipField(null)||!prefs.getBoolean("clipOffer",true))return null;
        try{
            ClipData clip=clipboard.getPrimaryClip();if(clip==null||clip.getItemCount()==0)return null;
            ClipDescription d=clip.getDescription();if(d==null||!d.hasMimeType("text/*"))return null;
            // A clip an app marks as sensitive (a password manager's) is offered only in a password field, and there as dots.
            if(!secretField&&d.getExtras()!=null&&d.getExtras().getBoolean("android.content.extra.IS_SENSITIVE",false))return null;
            long stamp=d.getTimestamp(),now=System.currentTimeMillis(),limit=secretField?SecretClip.MS:CLIP_OFFER_MS;
            if(stamp<=0||stamp==clipUsed||stamp==clipPassed||now-stamp>limit||stamp>now+60000L)return null;
            // A clip offered once as a password never shows as text in another field (the user name before it, or the same
            // field after "show password" makes it an ordinary one).
            if(!secretField&&stamp==clipSecret)return null;
            // A copy button (a code block in a chat app) often gives long text: offered too (maintainer's finding of 2026-12-05).
            // The 2048 limit of the history does not apply here; nothing is stored.
            CharSequence t=clip.getItemAt(0).getText();
            if(secretField?!SecretClip.text(t,numeric):t==null||t.toString().trim().isEmpty()||t.length()>CLIP_OFFER_CHARS||!clipField(t))return null;
            // The same copy set again (Samsung reports each copy twice, the second time with a new time stamp, sometimes only
            // after the pill was used): the same text, set at most a minute after an offer was used or put away, is that copy and
            // is not offered as new (a finding on the phone, 16.12.2026). The minute counts from the use and does not start
            // again with each report; the text is compared by its SHA-256, kept in memory only (#570).
            if(stamp-clipUsedAt<=CLIP_SAME_MS&&sameAsUsed(t)){clipUsed=stamp;return null;}
            // The strip is drawn again when the time is up, so the offer does not wait for the next key to leave.
            ui.removeCallbacks(clipOfferEnds);ui.postDelayed(clipOfferEnds,stamp+limit-now+50);
            if(secretField)clipSecret=stamp;if(clipOffered!=stamp){clipWords=0;clipLetter=false;}if(clipOffered!=stamp||clipOfferedDigest==null){clipOfferedHash=t.toString().hashCode();clipOfferedDigest=digest(t);}clipOffered=stamp;offeredSecret=secretField;return t.toString();
        }catch(SecurityException e){return null;}
    }
    /** The offer is a copied password (clipOffer in a password field): the strip shows it as dots and names it without its text. */
    boolean secretClipField(){return active&&SecretClip.field(getCurrentInputEditorInfo(),privateMode||prefs.getBoolean("private",false));}
    void useClipOffer(String t){if(clipOffered==clipUsed||clipOffered==clipPassed||offeredSecret!=secretClipField())return;markUsed(clipOffered,t);paste(t);}
    /** How long after an offer was used or put away the same text set again counts as the same copy (see clipOffer). */
    static final long CLIP_SAME_MS=60000L;
    /** The clip of this offer was used or put away: its time stamp, when, and its text as a hash and a SHA-256, in memory only. */
    private void markUsed(long stamp,CharSequence t){
        clipUsed=stamp;clipUsedAt=System.currentTimeMillis();clipUsedHash=t==null?0:t.toString().hashCode();clipUsedDigest=t==null?null:digest(t);
        ui.removeCallbacks(forgetUsed);if(t!=null)ui.postDelayed(forgetUsed,CLIP_SAME_MS+50);forgetOffered();
    }
    /** The check values are needed only for the minute after a use: then they go (the time stamp alone stays, as before). */
    private final Runnable forgetUsed=()->{clipUsedHash=0;clipUsedDigest=null;};
    private boolean sameAsUsed(CharSequence t){
        // The cheap hash first; the SHA-256 only when it matches, so two different texts with the same hash stay two copies.
        return clipUsedDigest!=null&&t.toString().hashCode()==clipUsedHash&&java.security.MessageDigest.isEqual(clipUsedDigest,digest(t));
    }
    private static byte[] digest(CharSequence t){
        try{return java.security.MessageDigest.getInstance("SHA-256").digest(t.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        catch(java.security.NoSuchAlgorithmException e){return null;}
    }
    /** Pastes copied text as insert does, also in a field without suggestions (insert leaves those alone), and a copied password
     * in a password field: that field stays restricted (secret), so the text reaches no learning, no statistics and no history. */
    private void paste(String value){
        if(secretClipField()?!SecretClip.text(value,numeric):!clipField(value))return;InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        // Pasted, not typed: the field's value is not learned as a typed entry (EntryMemory learns only what was typed).
        track.kind(EditHistory.Kind.INSERT);ic.finishComposingText();ic.commitText(value,1);entryVisit.pasted();invalidatePending();expected=-1;board.reset();syncEditor();
    }
    /** A key typed while the offer shows passes it over in this field; it comes back in another field until its time is up.
     * Moving the cursor, or the selection a copy leaves behind, does not pass it over. */
    /** Typing passes the offer over only once it is real writing: a second finished word since the copy. A single key, a space or a delete leaves it standing (maintainer's wish of 2026-12-08, docs/research/kopier-vorschlag-verweildauer.md). A counter in memory only. */
    static final int CLIP_PASS_WORDS=2;
    void clipTyped(boolean separator){
        if(clipOffered==0)return;
        if(!separator){clipLetter=true;return;}
        if(!clipLetter)return;clipLetter=false;if(++clipWords>=CLIP_PASS_WORDS)passClipOffer();
    }
    /** Put away on purpose (holding the pill, its cross): unlike passing it over by typing, which ends with the field, the clip
     *  is not offered again in any field (a finding on the phone, 16.12.2026: it came back after leaving the field). Memory only. */
    void dismissClipOffer(){if(clipOffered!=0&&clipOffered!=clipUsed){
        // The clip now: the offered one, or the same text reported again with a new time stamp while the finger was down (#571).
        CharSequence t=null;try{ClipData clip=clipboard.getPrimaryClip();ClipDescription d=clip==null||clip.getItemCount()==0?null:clip.getDescription();
            if(d!=null){long st=d.getTimestamp();CharSequence c=clip.getItemAt(0).getText();
                if(st==clipOffered||c!=null&&st>clipOffered&&st-clipOffered<=CLIP_SAME_MS&&clipOfferedDigest!=null&&c.toString().hashCode()==clipOfferedHash&&java.security.MessageDigest.isEqual(clipOfferedDigest,digest(c)))t=c;}}catch(SecurityException e){}
        markUsed(clipOffered,t);if(board!=null)board.suggestionsAgain();}}
    void passClipOffer(){if(clipOffered!=0&&clipOffered!=clipPassed&&clipOffered!=clipUsed){clipPassed=clipOffered;forgetOffered();if(board!=null)board.suggestionsAgain();}}
    private boolean clipWaiting;private final Runnable clipReady=()->{if(clipWaiting&&vault.ready){clipWaiting=false;captureClip();}};
    void enableClips(){prefs.edit().putBoolean("clips",true).apply();listen();captureClip();}
    void captureClip(){
        if(destroyed||!prefs.getBoolean("clips",true))return;
        try{
            // Check the description of the same clip that is read, not a separately fetched one.
            ClipData clip=clipboard.getPrimaryClip();if(clip==null||clip.getItemCount()==0)return;
            ClipDescription d=clip.getDescription();if(d==null)return;
            // Each clip is looked at once (its time stamp, in memory only): a clip removed from the history does not come back
            // when the keyboard opens again, and one copied in a protected field is not taken in later from another field.
            long stamp=d.getTimestamp();if(stamp!=0&&stamp==seenClip)return;
            // What protects the copied content counts, shown or hidden: private mode and the field's protection of its content (a
            // password, a field that asks not to learn); such a clip is dropped, not taken in later from another field. A field that
            // only takes no suggestions (an address bar, a search, an e-mail field, a terminal) does not protect what is copied:
            // the strip offers such a clip in the next field, so the history keeps it as well. A field known as a password only by
            // its hint protects it too while it stays the current field, also with the keyboard hidden (#564).
            if(privateMode||prefs.getBoolean("private",false)||clipProtected||passwordHere||active&&sensitiveField){seenClip=stamp;return;}
            // A clip older than this process that is more than an hour old was there before: after the keyboard was restarted
            // it is not taken in again (a removed entry would otherwise come back as new).
            if(stamp!=0&&stamp<started&&System.currentTimeMillis()-stamp>3600000L){seenClip=stamp;return;}
            // A clip that comes before the store is open is taken in once it is (clipReady), not dropped.
            if(!vault.ready){clipWaiting=true;return;}seenClip=stamp;
            // Text of any kind: a selection copied in a browser is text/html, whose item also carries the plain text.
            if(!d.hasMimeType("text/*")||(d.getExtras()!=null&&d.getExtras().getBoolean("android.content.extra.IS_SENSITIVE",false)))return;
            CharSequence s=clip.getItemAt(0).getText();if(s==null||s.length()>2048)return;String t=s.toString();
            if(t.matches("(?is).*BEGIN .*PRIVATE KEY.*")||t.matches("[\\s\\d-]{4,24}")||t.matches("[A-Za-z0-9_+/=-]{24,}"))return;
            vault.clip(t,stamp>0&&stamp<=System.currentTimeMillis()?stamp:System.currentTimeMillis());if(active&&board!=null&&board.panel.equals("Clipboard"))board.render();
        }catch(SecurityException ignored){}
    }
    Vault vault(){return vault;}
    EmojiCatalog emojis;boolean emojiLoading,emojiFailed;
    void loadEmojis(){
        if(emojis!=null||emojiLoading||emojiFailed)return;emojiLoading=true;
        new Thread(()->{
            EmojiCatalog result=null;try{result=new EmojiCatalog(getApplicationContext());}catch(java.io.IOException unavailable){}
            EmojiCatalog loaded=result;ui.post(()->{emojis=loaded;emojiFailed=loaded==null;emojiLoading=false;
                if(active&&board!=null&&board.panel.equals("Emoji"))board.render();});
        },"Satz emoji index").start();
    }
    void chooseEmoji(EmojiCatalog.Item item){
        if(secret())return;InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        ic.finishComposingText();if(!ic.commitText(item.glyph,1))return;
        if(prefs.getBoolean("learn",true))vault.usedEmoji(item.glyph);
        if(play!=null)play.emoji(item.glyph);
        invalidatePending();expected=-1;syncEditor();
    }
}

