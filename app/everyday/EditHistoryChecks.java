package ink.satz;

import java.util.*;

/** Desktop checks of EditHistory (edit_history_checks.py): steps, Undo, Redo, refusal after the app changed the text, limits. */
final class EditHistoryChecks {
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}

    /** A field like an app's: the keyboard edits it through record(), the app may change it behind the keyboard's back. */
    static final class Field implements EditHistory.Editor {
        final StringBuilder text=new StringBuilder();int cursor;boolean refuse;final EditHistory h=new EditHistory();long now=1;
        public String read(int start,int end){if(start<0||start>text.length())return null;return text.substring(start,Math.min(end,text.length()));}
        public boolean replace(int start,int end,String t){if(refuse)return false;text.replace(start,end,t);cursor=start+t.length();return true;}
        /** The keyboard replaces start..end with t and notes it, as SatzIME will. */
        boolean edit(EditHistory.Kind kind,int start,int end,String t){
            String removed=text.substring(start,end),before=text.substring(Math.max(0,start-40),start);
            text.replace(start,end,t);cursor=start+t.length();
            String after=text.substring(cursor,Math.min(text.length(),cursor+40));
            return h.record(kind,start,removed,t,before,after,now);
        }
        void type(String s){for(char c:s.toCharArray())edit(EditHistory.Kind.TYPE,cursor,cursor,String.valueOf(c));}
        void delete(int n){for(int i=0;i<n;i++)edit(EditHistory.Kind.DELETE,cursor-1,cursor,"");}
        int undo(){return h.undo(this,now);}
        int redo(){return h.redo(this,now);}
        String s(){return text.toString();}
    }

    public static void main(String[] args){
        // Words are steps: the word with the spaces and marks after it.
        Field f=new Field();f.type("Bin gleich da, ich bringe noch Brot mit.");
        check("one step per word",f.h.steps()==8);
        f.undo();check("undo takes the last word",f.s().equals("Bin gleich da, ich bringe noch Brot ")&&f.cursor==f.text.length());
        f.undo();check("undo takes the word before with its space",f.s().equals("Bin gleich da, ich bringe noch "));
        f.redo();f.redo();check("redo puts both back",f.s().equals("Bin gleich da, ich bringe noch Brot mit.")&&!f.h.canRedo());

        // Delete inside the word being typed belongs to that word.
        f=new Field();f.type("Ich ");f.type("Brto");f.delete(2);f.type("ot ");
        check("typo fixed while typing is one step",f.h.steps()==2);
        f.undo();check("undo takes the fixed word whole",f.s().equals("Ich "));

        // A word from the strip replaces the letters typed so far: still one step.
        f=new Field();f.type("Ich Br");f.edit(EditHistory.Kind.PICK,4,6,"Brot ");
        check("strip word joins the typed letters",f.h.steps()==2&&f.s().equals("Ich Brot "));
        f.undo();check("undo of a strip word removes it whole",f.s().equals("Ich "));

        // A correction stands alone: undo first takes back the space, then the correction, then the word.
        f=new Field();f.type("Brto");f.edit(EditHistory.Kind.CORRECT,0,4,"Brot");f.type(" ");
        f.undo();check("undo after a correction takes the space",f.s().equals("Brot"));
        f.undo();check("then the correction",f.s().equals("Brto"));
        f.undo();check("then the typed word",f.s().isEmpty());

        // Select all and Delete: one step, all of it comes back, and Redo deletes it again.
        f=new Field();f.type("Lieber Paul, danke für gestern. Bis bald!");String all=f.s();
        f.edit(EditHistory.Kind.CUT,0,f.text.length(),"");
        check("deleted selection is offered back",f.h.last()!=null&&f.h.last().kind==EditHistory.Kind.CUT&&f.h.last().removed.equals(all));
        int at=f.undo();check("undo brings the whole text back",f.s().equals(all)&&at==all.length());
        f.redo();check("redo deletes it again",f.s().isEmpty());
        f.undo();f.type(" P.S.");check("typing after undo ends redo",!f.h.canRedo());
        f=new Field();f.type("Lieber Paul");f.edit(EditHistory.Kind.CUT,0,f.text.length(),"");f.type("H");
        check("offer ends with the next edit",f.h.last()==null||f.h.last().kind!=EditHistory.Kind.CUT);

        // A run of Delete back across words is one step.
        f=new Field();f.type("eins zwei drei");f.delete(9);
        f.undo();check("delete run comes back in one step",f.s().equals("eins zwei drei"));

        // The app changed the text: nothing is taken back, nothing is inserted twice.
        f=new Field();f.type("Hallo du");f.text.insert(0,">> ");
        String seen=f.s();check("app put text before: undo refuses",f.undo()==-1&&f.s().equals(seen)&&!f.h.canUndo());
        f=new Field();f.type("Bis gleich ");f.text.setLength(0);
        check("app emptied the field after Send: undo refuses",f.undo()==-1&&f.s().isEmpty());
        f=new Field();f.type("Wort ");f.edit(EditHistory.Kind.CUT,0,5,"");f.text.append("Wort ");
        check("app put the same text back itself: no second copy",f.undo()==-1&&f.s().equals("Wort "));
        f=new Field();f.type("ha ha ha ");f.text.delete(0,3);
        check("repeated words shifted by the app: undo refuses",f.undo()==-1&&f.s().equals("ha ha "));
        f=new Field();f.type("Text");f.refuse=true;
        check("field refuses the edit: nothing changes",f.undo()==-1&&f.s().equals("Text"));

        // Limits: the oldest steps go first; one huge step ends the history instead of being kept.
        f=new Field();for(int i=0;i<600;i++)f.type("w"+i+" ");
        check("at most 500 steps",f.h.steps()==EditHistory.MAX_STEPS);
        int n=0;while(f.undo()>=0)n++;check("all 500 come back in order",n==500&&f.s().equals(join(0,100)));
        f=new Field();f.type("klein ");char[] big=new char[EditHistory.MAX_CHARS+1];Arrays.fill(big,'x');f.text.append(big);f.cursor=f.text.length();
        boolean kept=f.edit(EditHistory.Kind.CUT,0,f.text.length(),"");
        check("too large a deletion is not kept and ends the history",!kept&&!f.h.canUndo());

        // Forgotten after 30 minutes without use; the last three fields keep theirs.
        f=new Field();f.type("alt ");check("kept within 30 min",!f.h.expire(f.now+EditHistory.IDLE_MS-1));
        check("forgotten after 30 min",f.h.expire(f.now+EditHistory.IDLE_MS+1)&&!f.h.canUndo());
        EditHistory.Fields fields=new EditHistory.Fields();
        fields.of("a").record(EditHistory.Kind.TYPE,0,"","x","","",1);fields.of("b");fields.of("c");fields.of("d");
        check("three fields kept",fields.size()==3&&!fields.of("a").canUndo());
        fields.clear();check("lock clears all fields",fields.size()==0);

        // Random edits: undoing all of them gives the empty field, redoing all gives the text again.
        boolean roundTrip=true;int runs=0;
        for(int seed=1;seed<=2000;seed++){
            Random r=new Random(seed);f=new Field();
            for(int i=0;i<60;i++){
                int k=r.nextInt(10),len=f.text.length();
                if(k<5)f.type(r.nextBoolean()?"ab":" ");
                else if(k<7){if(f.cursor>0)f.delete(1+r.nextInt(Math.min(3,f.cursor)));}
                else if(k<8){int a=r.nextInt(len+1),b=a+r.nextInt(len-a+1);f.edit(EditHistory.Kind.CUT,a,b,"");}
                else if(k<9){int a=r.nextInt(len+1);f.edit(EditHistory.Kind.INSERT,a,a,"«"+i+"»");}
                else{int a=r.nextInt(len+1);f.cursor=a;f.h.close();}
            }
            if(f.h.steps()==0)continue;runs++;
            String end=f.s();while(f.undo()>=0){}
            boolean back=f.s().isEmpty();while(f.redo()>=0){}
            if(!back||!f.s().equals(end)){roundTrip=false;System.err.println("seed "+seed+" back="+back+" end="+f.s()+" want="+end);break;}
        }
        check("2000 random edit runs: undo all and redo all",roundTrip&&runs>1500);

        int passed=0;for(boolean ok:checks.values())if(ok)passed++;
        StringBuilder out=new StringBuilder("{\"passed\":"+passed+",\"total\":"+checks.size()+",\"checks\":{");
        int i=0;for(Map.Entry<String,Boolean> e:checks.entrySet())out.append(i++>0?",":"").append('"').append(e.getKey()).append("\":").append(e.getValue());
        System.out.println(out.append("}}"));
        System.exit(passed==checks.size()?0:1);
    }
    static String join(int from,int to){StringBuilder b=new StringBuilder();for(int i=from;i<to;i++)b.append("w").append(i).append(' ');return b.toString();}
}
