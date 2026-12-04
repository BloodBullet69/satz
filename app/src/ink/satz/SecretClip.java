package ink.satz;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

/** The copied password offered in a password field (maintainer's wish of 2026-12-04): shown as dots only, for 45 seconds
 *  after the copy, read from the clipboard when the strip is drawn and kept nowhere. The keyboard holds the text only while
 *  the strip shows it (the tap that pastes it); nothing goes to disk, to learning, to statistics or to a log. */
final class SecretClip {
    private SecretClip(){}
    /** How long after the copy a password is offered (an ordinary clip: three minutes). */
    static final long MS=45000L;
    /** What the strip shows in place of the password: always eight dots, so not even its length shows. */
    static final String MASK="••••••••";
    static final int MAX_LENGTH=256;
    /** A field known by its type as a password field (not only by its placeholder, where Satz cannot be sure it is one), that
     *  does not ask not to learn (an incognito tab) and is not written in private mode. */
    static boolean field(EditorInfo e,boolean privateMode){
        if(e==null||privateMode||(e.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return false;
        int cls=e.inputType&InputType.TYPE_MASK_CLASS,v=e.inputType&InputType.TYPE_MASK_VARIATION;
        return cls==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
            v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)||cls==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }
    /** A text that can be a password: one line of at most 256 characters, without control characters or white space at its
     *  ends (a selection that took a line break or a space with it); in a PIN field digits and signs only. Spaces inside are
     *  kept (pass phrases). */
    static boolean text(CharSequence t,boolean numeric){
        if(t==null||t.length()==0||t.length()>MAX_LENGTH)return false;
        if(Character.isWhitespace(t.charAt(0))||Character.isWhitespace(t.charAt(t.length()-1)))return false;
        return t.codePoints().noneMatch(c->Character.isISOControl(c)||c==0x2028||c==0x2029||c==0x85||numeric&&Character.isLetter(c));
    }
}
