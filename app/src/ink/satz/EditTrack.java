package ink.satz;

import android.os.Build;
import android.os.SystemClock;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.SurroundingText;
import android.view.inputmethod.InputConnection;
import java.util.ArrayDeque;

/**
 * Follows the edits Satz makes through its editor wrapper (SatzIME.Own) and notes them in the field's EditHistory, for Undo and
 * Redo (docs/research/rueckgaengig.md). Nothing here is written to disk or logged; the histories live in memory only and only
 * for fields where SatzIME allows it (never protected fields, private input or raw editors).
 *
 * It keeps its own picture of the field: where the selection and the composing text are, and the composing text itself, updated
 * by every edit as Android defines it. The editor's reports (onUpdateSelection) arrive late; a report that matches a selection
 * one of Satz's edits leads to is one of ours, any other means the writer moved the cursor or the app changed the field, and the
 * picture is taken from the report. Text is read only to learn what an edit removes (a selection, a deletion) and, once per
 * step, the little text around it; typing on in a word reads nothing.
 */
final class EditTrack {
    final EditHistory.Fields fields=new EditHistory.Fields();
    private EditHistory history;
    private boolean known;private int s0,s1,c0=-1,c1=-1;private String comp; // comp null: the composing text is not known
    private EditHistory.Kind kind=EditHistory.Kind.TYPE;
    private boolean replaying;
    /** Asked before every step is noted: false once private input came on while the field stays open (review B3). */
    java.util.function.BooleanSupplier allowed;
    private final ArrayDeque<int[]> expect=new ArrayDeque<>();
    private static final int EXPECT_MAX=64;

    static long now(){return SystemClock.elapsedRealtime();}

    /** A field was started; keep is false where no history is kept (protected fields, private input, raw editors). */
    void field(String key,boolean keep,int selStart,int selEnd){field(key,keep,selStart,selEnd,null);}
    /** As above; e gives the text the field starts with, so a history it no longer shows is forgotten (#357). */
    void field(String key,boolean keep,int selStart,int selEnd,EditorInfo e){
        fields.expire(now());history=keep?fields.of(key):null;if(history!=null)history.close();
        if(history!=null&&(history.canUndo()||history.canRedo())){EditHistory.Editor start=initial(e,selStart,selEnd);if(start!=null)history.verify(start);}
        expect.clear();c0=c1=-1;comp=null;
        known=selStart>=0&&selEnd>=0;s0=Math.min(selStart,selEnd);s1=Math.max(selStart,selEnd);
    }
    /** The most text an EditorInfo keeps around the cursor (EditorInfo.MEMORY_EFFICIENT_TEXT_LENGTH, not public). */
    private static final int KEPT=2048;
    /** The field's text as its EditorInfo gives it at the start (Android 11+, no call to the app), or null if it gives none.
     *  Positions are absolute; read answers null outside what it holds, unless the field ends there. */
    static EditHistory.Editor initial(EditorInfo e,int selStart,int selEnd){
        if(e==null||Build.VERSION.SDK_INT<30||selStart<0||selEnd<0)return null;
        int a=Math.min(selStart,selEnd),b=Math.max(selStart,selEnd);
        CharSequence before=e.getInitialTextBeforeCursor(KEPT,0),after=e.getInitialTextAfterCursor(KEPT,0);
        CharSequence selected=a==b?"":e.getInitialSelectedText(0);
        if(before==null||after==null||selected==null||selected.length()!=b-a)return null;
        final String text=before.toString()+selected+after;final int from=a-before.length();
        // Shorter than the most an EditorInfo keeps: the whole field is there, both of its ends.
        final boolean whole=from==0&&text.length()<KEPT;
        if(from<0)return null;
        return new EditHistory.Editor(){
            public String read(int start,int end){
                if(start<from||end<start)return null;int x=start-from,y=end-from;
                if(y<=text.length())return text.substring(x,y);
                return whole&&x<=text.length()?text.substring(x):null;
            }
            public boolean replace(int start,int end,String t){return false;}
        };
    }
    /** No history for now (private input came on in this field). */
    void off(){history=null;}
    /** Everything forgotten: the screen was locked, private input came on, the keyboard ends. */
    void clear(){fields.clear();history=null;}
    /** The field's history, if one is kept and it is not past its time. */
    EditHistory history(){EditHistory h=history;if(h!=null)h.expire(now());return h;}
    /** What the next edits are, set where an action starts (a letter, Delete, a word from the strip, a correction). */
    EditHistory.Kind kind(EditHistory.Kind k){EditHistory.Kind old=kind;kind=k;return old;}
    /** The writer moved on without an edit (the cursor keys): the step being written ends. */
    void close(){EditHistory h=history;if(h!=null&&!replaying)h.close();}

    /** The editor's report of where the selection now is. */
    void reported(int ns,int ne,int cs,int ce){
        int a=Math.min(ns,ne),b=Math.max(ns,ne),i=0;boolean ours=false;
        for(int[] e:expect){i++;if(e[0]==a&&e[1]==b){ours=true;break;}}
        if(ours){for(int k=0;k<i;k++)expect.removeFirst();return;}
        boolean moved=!known||a!=s0||b!=s1;
        if(expect.isEmpty()&&!moved){if(cs<0||ce<=cs){c0=c1=-1;comp=null;}else if(cs!=c0||ce!=c1){c0=cs;c1=ce;comp=null;}return;}
        expect.clear();known=true;s0=a;s1=b;
        if(cs>=0&&ce>cs){if(cs!=c0||ce!=c1)comp=null;c0=cs;c1=ce;}else{c0=c1=-1;comp=null;}
        if(moved)close();
    }
    private void expectNow(){expect.addLast(new int[]{s0,s1});while(expect.size()>EXPECT_MAX)expect.removeFirst();}
    /** The picture is lost (a key event or a menu action of the app): wait for the editor's next report. */
    void lost(){known=false;expect.clear();c0=c1=-1;comp=null;close();}

    // ---- the edits, each noted just before it is passed on to the editor ---------------------------------------------------
    void commit(InputConnection ic,CharSequence t,int p){replace(ic,t==null?"":t.toString(),p,false);}
    void compose(InputConnection ic,CharSequence t,int p){replace(ic,t==null?"":t.toString(),p,true);}
    private void replace(InputConnection ic,String text,int p,boolean composing){
        if(!known)return;
        int a,b;String removed=null;
        if(c0>=0){a=c0;b=c1;if(history!=null&&!replaying)removed=comp!=null?comp:range(ic,a,b);}
        else{a=s0;b=s1;if(history!=null&&!replaying)removed=a==b?"":range(ic,a,b);}
        if(history!=null&&!replaying){
            if(removed==null||removed.length()!=b-a)history.clear();else note(ic,a,removed,text);
        }
        int end=a+text.length(),cursor=Math.max(0,p>0?end+p-1:a+p);
        s0=s1=cursor;if(composing&&!text.isEmpty()){c0=a;c1=end;comp=text;}else{c0=c1=-1;comp=null;}
        expectNow();
    }
    void delete(InputConnection ic,int before,int after){
        if(!known)return;before=Math.max(0,Math.min(before,s0));after=Math.max(0,after);
        if(before==0&&after==0)return;
        String goneAfter="";
        if(after>0){goneAfter=range(ic,s1,s1+after);if(goneAfter==null){lost();return;}}
        if(history!=null&&!replaying){
            // Satz deletes on one side at a time; both at once would need the context between them.
            if(before>0&&after>0)history.clear();
            else if(before>0){String gone=range(ic,s0-before,s0);if(gone==null||gone.length()!=before)history.clear();else note(ic,s0-before,gone,"");}
            else note(ic,s1,goneAfter,"");
        }
        int from=s0-before,to=s1+goneAfter.length(),cut=before+goneAfter.length();
        if(c0>=0){
            int a=map(c0,from,s0,s1,to,before),b=map(c1,from,s0,s1,to,before);
            if(c1<=from){}else if(c0>=to){c0-=cut;c1-=cut;}else{c0=a;c1=b;comp=null;if(c0>=c1){c0=c1=-1;}}
        }
        s0=from;s1-=before;expectNow();
    }
    private static int map(int x,int from,int s0,int s1,int to,int before){
        return x<=from?x:x<=s0?from:x<=s1?x-before:x<=to?s1-before:x-before-(to-s1);
    }
    void select(int a,int b){if(!known&&a>=0&&b>=0)known=true;s0=Math.min(a,b);s1=Math.max(a,b);close();expectNow();}
    void composeRegion(int a,int b){int x=Math.min(a,b),y=Math.max(a,b);if(x==y||x<0){c0=c1=-1;}else{c0=x;c1=y;}comp=null;}
    void finishComposing(){c0=c1=-1;comp=null;}

    /** Notes one edit with what both sides have in common taken off, so "Br" → "Bro" is the letter typed. */
    private void note(InputConnection ic,int at,String removed,String inserted){
        if(allowed!=null&&!allowed.getAsBoolean()){clear();return;}
        int pre=0,max=Math.min(removed.length(),inserted.length());
        while(pre<max&&removed.charAt(pre)==inserted.charAt(pre))pre++;
        // A strip word keeps its end: "other" → "Otter" noted as "oth" → "Ott" ended before the space that follows, so the
        // space became an Undo step of its own (#516).
        int post=0;while(kind!=EditHistory.Kind.PICK&&post<max-pre&&removed.charAt(removed.length()-1-post)==inserted.charAt(inserted.length()-1-post))post++;
        // Keep surrogate pairs whole.
        while(pre>0&&Character.isHighSurrogate(removed.charAt(pre-1)))pre--;
        while(post>0&&Character.isLowSurrogate(removed.charAt(removed.length()-post)))post--;
        String r=removed.substring(pre,removed.length()-post),n=inserted.substring(pre,inserted.length()-post);
        if(r.isEmpty()&&n.isEmpty())return;
        int where=at+pre;
        EditHistory.Kind k=kind;
        if(k==EditHistory.Kind.TYPE&&n.isEmpty())k=EditHistory.Kind.DELETE;
        else if(k==EditHistory.Kind.DELETE&&!n.isEmpty())k=EditHistory.Kind.CORRECT;  // Delete that brings back a typed word
        if(k==EditHistory.Kind.DELETE&&s0!=s1&&at==s0&&removed.length()==s1-s0)k=EditHistory.Kind.CUT;
        int end=where+r.length();
        history.record(k,where,r,n,new EditHistory.Around(){
            public String before(){return range(ic,Math.max(0,where-EditHistory.CONTEXT),where);}
            public String after(){return range(ic,end,end+EditHistory.CONTEXT);}
        },now());
    }

    /** The field's text from a to b, read around the selection; shorter where the field ends, null if the editor cannot say. */
    String range(InputConnection ic,int a,int b){
        if(!known||a<0||b<a)return null;if(a==b)return "";
        StringBuilder out=new StringBuilder();
        if(a<s0){
            int n=s0-a;CharSequence t=ic.getTextBeforeCursor(n,0);if(t==null||t.length()!=n)return null;
            out.append(t,0,Math.min(b,s0)-a);
        }
        if(s1>s0&&b>s0&&a<s1){
            CharSequence sel=ic.getSelectedText(0);if(sel==null||sel.length()!=s1-s0)return null;
            out.append(sel,Math.max(a,s0)-s0,Math.min(b,s1)-s0);
        }
        if(b>s1){
            CharSequence t=ic.getTextAfterCursor(b-s1,0);if(t==null)return null;
            int from=Math.max(a,s1)-s1;if(from<t.length())out.append(t,from,t.length());
        }
        return out.toString();
    }

    /** Undo (or Redo) of the field's newest step, through ic (Satz's wrapper). The cursor position after it, or -1.
     *  Steps are kept in absolute offsets, but the field is read around the cursor. So the editor is first asked where the
     *  selection really is: if the app changed the field and its report is still on the way, nothing is done (review B1). After
     *  the selection is set, the text around the step is read again from there: an editor that put it elsewhere or ignored it
     *  gets no text, and its selection is put back where it was. No batch edit around it: editors such as Jetpack Compose's text
     *  fields and Chrome apply a batch only when it ends and answer reads inside it from the old text, so the read after
     *  setSelection never matched there and the step's text was left marked (the maintainer's finding of 2026-12-11). */
    int undo(InputConnection ic,boolean redo){
        EditHistory h=history();if(h==null||!known||(redo?!h.canRedo():!h.canUndo()))return -1;
        int[] real=selection(ic);if(real!=null&&(real[0]!=s0||real[1]!=s1))return -1;
        final int was0=s0,was1=s1;final int[] read={-1};final String[] seen={null};
        EditHistory.Editor field=new EditHistory.Editor(){
            public String read(int start,int end){String t=range(ic,start,end);read[0]=start;seen[0]=t;return t;}
            public boolean replace(int start,int end,String text){
                String was=seen[0];int from=read[0];seen[0]=null;
                if(was==null||from<0||start<from||end-from>was.length())return false;
                if(c0>=0)ic.finishComposingText();
                if(!ic.setSelection(start,end))return false;
                // An editor may accept the move and keep its old selection; the same text can stand in another paragraph too.
                // Not written where the editor reports another selection than the one asked for (#583); an editor that reports
                // none keeps today's way, where the text around the place is still checked below.
                int[] now=selection(ic);
                if(now!=null&&(now[0]!=start||now[1]!=end)){ic.setSelection(was0,was1);return false;}
                if(!was.equals(range(ic,from,from+was.length()))){ic.setSelection(was0,was1);return false;}
                return ic.commitText(text,1);
            }
        };
        replaying=true;
        try{if(c0>=0)ic.finishComposingText();return redo?h.redo(field,now()):h.undo(field,now());}
        finally{replaying=false;}
    }
    /** The selection as the editor itself gives it, in absolute offsets, or null if it cannot say. */
    static int[] selection(InputConnection ic){
        if(Build.VERSION.SDK_INT>=31){
            SurroundingText t=ic.getSurroundingText(0,0,0);
            if(t!=null&&t.getOffset()>=0&&t.getSelectionStart()>=0&&t.getSelectionEnd()>=0)
                return new int[]{t.getOffset()+Math.min(t.getSelectionStart(),t.getSelectionEnd()),t.getOffset()+Math.max(t.getSelectionStart(),t.getSelectionEnd())};
        }
        ExtractedTextRequest request=new ExtractedTextRequest();request.hintMaxChars=64;
        ExtractedText t=ic.getExtractedText(request,0);
        if(t==null||t.startOffset<0||t.selectionStart<0||t.selectionEnd<0)return null;
        return new int[]{t.startOffset+Math.min(t.selectionStart,t.selectionEnd),t.startOffset+Math.max(t.selectionStart,t.selectionEnd)};
    }
}
