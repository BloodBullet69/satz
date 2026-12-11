package ink.satz;

import java.util.Locale;

/**
 * Actions for marked text in the strip (#320, maintainer's go of 2026-12-10): case (Abc, ABC, abc), quotes and brackets.
 * Only ever on a tap, never by itself; the text changed is the marking as read whole, nothing else. A second tap on quotes or
 * brackets takes off the pair that encloses the whole marking. Stores nothing; the way back lives in memory (Undo).
 */
final class TextActions {
    enum Kind{TITLE,UPPER,LOWER,QUOTES,PARENS}
    /** Longest marking the actions take: longer ones may come back cut short from the editor and are never rewritten. */
    static final int MAX=2000;
    /** Actions of one row Undo can take back one by one; older ones drop off. */
    static final int STEPS=20;
    private static final String OPEN="„“\"‚‘«»",CLOSE="“”\"‘’»«";
    private TextActions(){}

    /** True if the editor gave the marking from start to end in full (selection in UTF-16 units, as the editor counts). */
    static boolean whole(CharSequence selected,int start,int end){
        int length=Math.abs(end-start);
        return selected!=null&&length>0&&length<=MAX&&selected.length()==length;
    }
    /** The marking after the action, or null when there is nothing to do (no letters for case, only spaces, no change). */
    static String apply(Kind kind,String text,boolean german){
        if(text==null||text.trim().isEmpty())return null;
        String out;
        switch(kind){
            case UPPER:out=text.replace("ß","ẞ").toUpperCase(Locale.ROOT);break;
            case LOWER:out=text.toLowerCase(Locale.ROOT);break;
            case TITLE:out=title(text);break;
            case QUOTES:out=german?wrap(text,"„","“",true):wrap(text,"“","”",true);break;
            default:out=wrap(text,"(",")",false);
        }
        return out.equals(text)?null:out;
    }
    private static String title(String text){
        StringBuilder b=new StringBuilder(text.length());boolean inWord=false;
        for(int i=0;i<text.length();){
            int c=text.codePointAt(i);
            if(Character.isLetter(c)){b.append(inWord?new String(Character.toChars(c)).toLowerCase(Locale.ROOT):new String(Character.toChars(c)).toUpperCase(Locale.ROOT));inWord=true;}
            else{b.appendCodePoint(c);
                // An apostrophe keeps the word going (Don't), a hyphen starts the next part (Go-Kart, E-Mail); a digit is no letter to raise.
                inWord=Character.isDigit(c)||(c=='\''||c=='’')&&inWord;}
            i+=Character.charCount(c);
        }
        return b.toString();
    }
    /** Pair around the marking, inside spaces at its edges; off again if one pair already encloses the whole of it. */
    private static String wrap(String text,String open,String close,boolean quotes){
        int a=0,z=text.length();
        while(a<z&&Character.isWhitespace(text.charAt(a)))a++;
        while(z>a&&Character.isWhitespace(text.charAt(z-1)))z--;
        String core=text.substring(a,z),edge=text.substring(0,a),tail=text.substring(z);
        if(core.length()>=2&&(quotes?quoted(core):bracketed(core)))return edge+core.substring(1,core.length()-1)+tail;
        return edge+open+core+close+tail;
    }
    /** Starts and ends with usual quotes and has no other quote inside, so the two belong together. */
    private static boolean quoted(String s){
        int o=OPEN.indexOf(s.charAt(0)),c=CLOSE.indexOf(s.charAt(s.length()-1));if(o<0||c<0)return false;
        for(int i=1;i<s.length()-1;i++){
            char ch=s.charAt(i);
            // An apostrophe inside a word (don’t, geht’s) is no quote (review of #353).
            if((ch=='’'||ch=='\'')&&Character.isLetter(s.charAt(i-1))&&Character.isLetter(s.charAt(i+1)))continue;
            if(OPEN.indexOf(ch)>=0||CLOSE.indexOf(ch)>=0)return false;
        }
        return true;
    }
    /** The first bracket closes only at the last character: (a) und (b) is not one pair. */
    private static boolean bracketed(String s){
        if(s.charAt(0)!='('||s.charAt(s.length()-1)!=')')return false;
        int depth=0;
        for(int i=0;i<s.length();i++){char ch=s.charAt(i);if(ch=='(')depth++;else if(ch==')'&&--depth==0&&i<s.length()-1)return false;}
        return depth==0;
    }

    /** The marking before the last action, offered while the field still shows that action's result at the same place. */
    static final class Undo {
        final String before,after;final int start;
        Undo(String before,String after,int start){this.before=before;this.after=after;this.start=start;}
        String back(CharSequence marked,int at){return marked!=null&&at==start&&after.contentEquals(marked)?before:null;}
    }
}
