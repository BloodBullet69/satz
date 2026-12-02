package ink.satz;

import android.os.Build;
import android.view.inputmethod.*;

/** Bounded, session-only editor fingerprint. Never handed to the speech process. */
final class DictationTarget {
    final int start,end;
    final String left,right,selected;
    private DictationTarget(int offset,CharSequence text,int a,int b){
        start=offset+a;end=offset+b;
        left=text.subSequence(Math.max(0,a-32),a).toString();
        selected=text.subSequence(a,b).toString();
        right=text.subSequence(b,Math.min(text.length(),b+32)).toString();
    }
    private static DictationTarget from(int offset,CharSequence text,int first,int last){
        int a=Math.min(first,last),b=Math.max(first,last);
        if(offset<0||text==null||a<0||b>text.length()||b-a>4096)return null;
        return new DictationTarget(offset,text,a,b);
    }
    static DictationTarget read(InputConnection editor){
        if(Build.VERSION.SDK_INT>=31){
            SurroundingText text=editor.getSurroundingText(32,32,0);
            if(text!=null){
                DictationTarget target=from(text.getOffset(),text.getText(),text.getSelectionStart(),text.getSelectionEnd());
                if(target!=null)return target;
            }
        }
        ExtractedTextRequest request=new ExtractedTextRequest();request.hintMaxChars=4160;
        ExtractedText t=editor.getExtractedText(request,0);
        return t==null?null:from(t.startOffset,t.text,t.selectionStart,t.selectionEnd);
    }
    boolean matches(DictationTarget current){
        return current!=null&&start==current.start&&end==current.end&&left.equals(current.left)
                &&right.equals(current.right)&&selected.equals(current.selected);
    }
    boolean containsInsertion(DictationTarget current,String inserted){
        if(current==null||current.start!=current.end||current.end!=start+inserted.length()||!right.equals(current.right))return false;
        String suffix=inserted.length()>=32?inserted.substring(inserted.length()-32):left+inserted;
        return current.left.equals(suffix.substring(Math.max(0,suffix.length()-32)));
    }
    String spaced(String text){
        int first=text.codePointAt(0),last=text.codePointBefore(text.length());
        boolean before=!left.isEmpty()&&Character.isLetterOrDigit(left.codePointBefore(left.length()))&&Character.isLetterOrDigit(first);
        boolean after=!right.isEmpty()&&Character.isLetterOrDigit(right.codePointAt(0))
                &&(Character.isLetterOrDigit(last)||".!?;,:".indexOf(last)>=0);
        return (before?" ":"")+text+(after?" ":"");
    }
}
