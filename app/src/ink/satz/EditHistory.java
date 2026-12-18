package ink.satz;

import java.util.*;

/**
 * Undo and Redo of the edits Satz itself makes in a field (the maintainer's choice of 2026-12-10, variant A of
 * /docs/research/rueckgaengig.md). Kept in memory only: never in the Vault, never in a log, never in a protected field or in
 * private mode (the caller does not record there). Plain Java, no Android, so the rules are checked on the desktop
 * (app/everyday/EditHistoryChecks.java).
 *
 * A step is what the writer thinks of as one thing: a word with the spaces and marks after it, a run of Delete, a deleted
 * selection, an insertion (clip, snippet, dictation), a word from the strip, a correction. Each step keeps the text it took
 * away, the text it put in and a little text on both sides. Before a step is taken back (or done again) the field must show
 * exactly that text at that place; otherwise nothing is changed and the history ends there, because the app has changed the
 * text under the keyboard's hands. So an Undo can fail, but it can never lose text or insert it twice.
 */
final class EditHistory {
    /** The field as far as Undo needs it. Positions are absolute offsets in the field's text. */
    interface Editor {
        /** The text from start to end, shorter where the field ends; null if the field cannot say. */
        String read(int start,int end);
        /** Replaces start..end with text as one edit and puts the cursor after it; false if the field refused. */
        boolean replace(int start,int end,String text);
    }
    enum Kind { TYPE, DELETE, CUT, INSERT, PICK, CORRECT }
    /** The text around an edit, read only when a step needs it (a new step, or Delete reaching further back). */
    interface Around { String before();String after(); }

    static final int MAX_STEPS=500,MAX_CHARS=1_000_000,CONTEXT=24;
    static final long IDLE_MS=30*60*1000L;

    static final class Step {
        final Kind kind;int at;String removed,inserted,before,after;
        /** Letters deleted from the end of a word step while it was typed; kept until they are typed over (a typo fixed) or
         *  something else happens, then they become a Delete step of their own, so no deleted text drops out of the history. */
        String erased="";
        /** The writer put the offer to bring this deleted text back away (Board). */
        boolean dismissed;
        /** Set by the keyboard for a tap in the strip (checked sentence, date, sum): how far the cursor stood behind the step,
         *  for the text the step wrote (tailFor), and whether it was a taken sentence. Each step keeps its own, so Undo of an
         *  older one also puts the cursor back (#595). */
        int tail=-1;String tailFor;boolean sentence;
        /** Slip and repair pairs a taken sentence taught (Satz-Check): Undo of the step takes them back as with a correction. */
        String[][] taught;
        Step(Kind kind,int at,String removed,String inserted,String before,String after){this.kind=kind;this.at=at;this.removed=removed;this.inserted=inserted;this.before=before;this.after=after;}
        int size(){return removed.length()+inserted.length()+before.length()+after.length()+erased.length();}
    }

    private final ArrayDeque<Step> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private boolean open; // the newest step may still grow
    private int chars;
    private long used;
    private int edits; // new edits recorded, not Undo or Redo: the strip leaves its Undo row at the next one

    boolean canUndo(){return !undo.isEmpty();}
    boolean canRedo(){return !redo.isEmpty();}
    int steps(){return undo.size();}
    /** Counts the edits recorded so far; Undo and Redo do not count. */
    int edits(){return edits;}
    /** The newest step, while nothing else happened after it (for the offer to bring back a deleted selection). */
    Step last(){return open?undo.peekLast():null;}
    /** The step Undo would take back next, and the one Redo would do again next (the Satz-Check puts the cursor back after them). */
    Step newest(){return undo.peekLast();}
    Step nextRedo(){return redo.peekLast();}
    /** Ends the newest step: the next edit starts a new one (the cursor moved, the field restarted). */
    void close(){settle();open=false;}
    void clear(){undo.clear();redo.clear();chars=0;open=false;}
    /** Forgets everything after IDLE_MS without use; true if it did. */
    boolean expire(long now){if(used!=0&&now-used>IDLE_MS&&(canUndo()||canRedo())){clear();return true;}return false;}

    /**
     * Notes one edit: at 'at' the field held 'removed' and now holds 'inserted'. 'before' is the text just before 'at'
     * (up to CONTEXT, the end of it counts), 'after' the text just after the edit (up to CONTEXT, the start counts). The caller
     * passes at least CONTEXT characters wherever the field has them: shorter context means the field begins or ends there.
     * Returns false if the edit is too large to keep; the history then ends, so no older step can be taken back across it.
     */
    boolean record(Kind kind,int at,String removed,String inserted,String before,String after,long now){
        String b=before==null?"":before,a=after==null?"":after;
        return record(kind,at,removed,inserted,new Around(){public String before(){return b;}public String after(){return a;}},now);
    }
    /** As above; the context is read only if the edit needs it. A context that cannot be read (null) ends the history. */
    boolean record(Kind kind,int at,String removed,String inserted,Around around,long now){
        if(removed==null||inserted==null||at<0)return barrier();
        if(removed.isEmpty()&&inserted.isEmpty())return true;
        used=now;edits++;
        redo.clear();
        if(open&&!typedOver(kind,at,removed))settle();
        if(open){int merged=merge(kind,at,removed,inserted,around);if(merged>0){trim();return true;}if(merged<0)return barrier();}
        String before=around.before(),after=around.after();if(before==null||after==null)return barrier();
        before=tail(before);after=head(after);
        Step s=new Step(kind,at,removed,inserted,before,after);
        if(s.size()>MAX_CHARS)return barrier();
        undo.addLast(s);chars+=s.size();
        // A correction and a deleted selection stand alone; everything else may grow with the next edit.
        open=kind!=Kind.CORRECT&&kind!=Kind.INSERT;
        trim();return true;
    }
    private boolean barrier(){clear();return false;}
    /** The edit continues the word step at its end: more letters, or Delete of its last letters. */
    private boolean typedOver(Kind kind,int at,String removed){
        Step p=undo.peekLast();if(p==null||p.kind!=Kind.TYPE)return false;int end=p.at+p.inserted.length();
        return kind==Kind.TYPE&&removed.isEmpty()&&at==end||kind==Kind.DELETE&&at>=p.at&&at+removed.length()==end;
    }
    /** Letters deleted from the word step and not typed over become a Delete step: the word step gets them back. */
    private void settle(){
        Step p=undo.peekLast();if(p==null||p.erased.isEmpty())return;
        String erased=p.erased,kept=p.inserted;p.erased="";
        grow(p,p.removed,kept+erased,p.before,p.after);
        Step d=new Step(Kind.DELETE,p.at+kept.length(),erased,"",tail(p.before+kept),p.after);
        undo.addLast(d);chars+=d.size();open=true;
    }

    /** 1 merged into the newest step, 0 not, -1 it should have but its context could not be read. */
    private int merge(Kind kind,int at,String removed,String inserted,Around around){
        Step p=undo.peekLast();if(p==null)return 0;
        int end=p.at+p.inserted.length();
        // Typing on at the end of a word step: a word ends with the spaces and marks after it. A word from the strip after
        // those starts its own step too (review B2).
        boolean next=(p.kind==Kind.TYPE||p.kind==Kind.PICK)&&removed.isEmpty()&&at==end&&!p.inserted.isEmpty()&&!inserted.isEmpty()
            &&Character.isWhitespace(p.inserted.charAt(p.inserted.length()-1))&&!Character.isWhitespace(inserted.charAt(0));
        if(next)return 0;
        if((kind==Kind.TYPE||kind==Kind.PICK)&&(p.kind==Kind.TYPE||p.kind==Kind.PICK)&&removed.isEmpty()&&at==end){
            p.erased="";grow(p,p.removed,p.inserted+inserted,p.before,p.after);return 1;
        }
        // Delete, a strip word or a correction of letters inside the word still being typed changes that step instead
        // of making one of its own (Brto, Delete twice, ot: one step "Brot").
        if(p.kind==Kind.TYPE&&(kind==Kind.TYPE||kind==Kind.DELETE||kind==Kind.PICK)&&at>=p.at&&at+removed.length()<=end
            &&p.inserted.startsWith(removed,at-p.at)){
            int from=at-p.at;String now=p.inserted.substring(0,from)+inserted+p.inserted.substring(from+removed.length());
            if(kind==Kind.DELETE&&inserted.isEmpty()&&from+removed.length()==p.inserted.length())p.erased=removed+p.erased;else p.erased="";
            grow(p,p.removed,now,p.before,p.after);
            if(p.removed.isEmpty()&&p.inserted.isEmpty()&&p.erased.isEmpty()){undo.removeLast();chars-=p.size();open=false;}
            return 1;
        }
        // Delete held or tapped again right before the last deleted text: one run.
        if(kind==Kind.DELETE&&p.kind==Kind.DELETE&&inserted.isEmpty()&&p.inserted.isEmpty()&&at+removed.length()==p.at){
            String before=around.before();if(before==null)return -1;
            grow(p,removed+p.removed,"",tail(before),p.after);p.at=at;return 1;
        }
        return 0;
    }
    private void grow(Step p,String removed,String inserted,String before,String after){chars-=p.size();p.removed=removed;p.inserted=inserted;p.before=before;p.after=after;chars+=p.size();}
    private void trim(){while(!undo.isEmpty()&&(undo.size()>MAX_STEPS||chars>MAX_CHARS)){Step s=undo.removeFirst();chars-=s.size();}}

    /** Where the cursor stands after an Undo or Redo, or -1 if nothing was changed. */
    int undo(Editor field,long now){
        settle();
        Step s=undo.peekLast();if(s==null||field==null)return -1;
        if(!shows(field,s.at,s.before,s.inserted,s.after)){clear();return -1;}
        if(!field.replace(s.at,s.at+s.inserted.length(),s.removed)){clear();return -1;}
        undo.removeLast();chars-=s.size();redo.addLast(s);open=false;used=now;
        return s.at+s.removed.length();
    }
    int redo(Editor field,long now){
        Step s=redo.peekLast();if(s==null||field==null)return -1;
        if(!shows(field,s.at,s.before,s.removed,s.after)){clear();return -1;}
        if(!field.replace(s.at,s.at+s.removed.length(),s.inserted)){clear();return -1;}
        redo.removeLast();undo.addLast(s);chars+=s.size();open=false;used=now;trim();
        return s.at+s.inserted.length();
    }
    /** The field started again (a return to it, or the app was started anew, #357): if the field visibly no longer shows what
     *  the newest Undo or Redo step left there, the history is forgotten now, as a tap on it would do, so no button is offered
     *  that can do nothing. Where field.read cannot say (null), the history stays. */
    void verify(Editor field){
        Step u=undo.peekLast(),r=redo.peekLast();
        if(u!=null&&differs(field,u.at,u.before,u.inserted,u.after)||r!=null&&differs(field,r.at,r.before,r.removed,r.after))clear();
    }
    private static boolean differs(Editor field,int at,String before,String middle,String after){
        int from=at-before.length();if(from<0||before.length()<CONTEXT&&from!=0)return true;
        boolean end=after.length()<CONTEXT;int to=at+middle.length()+after.length();
        String seen=field.read(from,end?to+1:to);
        return seen!=null&&!seen.equals(before+middle+after);
    }
    /** Context shorter than CONTEXT means the field began or ended there, and must still. */
    private static boolean shows(Editor field,int at,String before,String middle,String after){
        int from=at-before.length();if(from<0||before.length()<CONTEXT&&from!=0)return false;
        boolean end=after.length()<CONTEXT;int to=at+middle.length()+after.length();
        String seen=field.read(from,end?to+1:to);
        return seen!=null&&seen.equals(before+middle+after);
    }
    private static String tail(String s){return s.length()<=CONTEXT?s:s.substring(s.length()-CONTEXT);}
    private static String head(String s){return s.length()<=CONTEXT?s:s.substring(0,CONTEXT);}

    /** The histories of the last few fields, so a short trip to another app keeps them. Keyed by the caller (app and field). */
    static final class Fields {
        static final int KEEP=3;
        private final LinkedHashMap<String,EditHistory> map=new LinkedHashMap<>(8,.75f,true);
        EditHistory of(String key){
            EditHistory h=map.get(key);
            if(h==null){h=new EditHistory();map.put(key,h);while(map.size()>KEEP){Iterator<String> it=map.keySet().iterator();it.next();it.remove();}}
            return h;
        }
        void expire(long now){map.values().removeIf(h->{h.expire(now);return !h.canUndo()&&!h.canRedo();});}
        /** The screen was locked, private mode came on, or the writer deleted their data. */
        void clear(){map.clear();}
        int size(){return map.size();}
    }
}
