package ink.satz;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.util.*;

/** Desktop checks of SecretClip (secret_clip_checks.py): which fields offer a copied password, which texts can be one, and
 *  that every such field is one Satz already treats as a password field (no chips, no learning, no history). */
final class SecretClipChecks {
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static EditorInfo editor(int type,int options,String hint){EditorInfo e=new EditorInfo();e.inputType=type;e.imeOptions=options;e.hintText=hint;return e;}
    public static void main(String[] args){
        int T=InputType.TYPE_CLASS_TEXT,N=InputType.TYPE_CLASS_NUMBER,NO_LEARN=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        check("password field",SecretClip.field(editor(T|InputType.TYPE_TEXT_VARIATION_PASSWORD,0,null),false));
        check("visible password field",SecretClip.field(editor(T|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,0,null),false));
        check("web password field",SecretClip.field(editor(T|InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,0,null),false));
        check("PIN field",SecretClip.field(editor(N|InputType.TYPE_NUMBER_VARIATION_PASSWORD,0,null),false));
        check("not incognito",!SecretClip.field(editor(T|InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,NO_LEARN,null),false));
        check("not private mode",!SecretClip.field(editor(T|InputType.TYPE_TEXT_VARIATION_PASSWORD,0,null),true));
        check("not without editor",!SecretClip.field(null,false));
        check("not by placeholder only",!SecretClip.field(editor(T,0,"Passwort"),false));
        boolean others=true;
        for(int v:new int[]{InputType.TYPE_TEXT_VARIATION_NORMAL,InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME,InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT})
            others&=!SecretClip.field(editor(T|v,0,null),false);
        others&=!SecretClip.field(editor(N,0,null),false)&&!SecretClip.field(editor(InputType.TYPE_NULL,0,null),false)&&!SecretClip.field(editor(InputType.TYPE_CLASS_PHONE,0,null),false);
        check("no other field",others);
        // Every field that offers a password is one Satz treats as a password field everywhere else (no chips, no autofill
        // chips, clipboard history drops what is copied there); all 4096 class and variation pairs, with and without flags.
        boolean subset=true;
        for(int cls=0;cls<16;cls++)for(int v=0;v<256;v++)for(int o:new int[]{0,NO_LEARN}){
            EditorInfo e=editor(cls|(v<<4),o,null);if(SecretClip.field(e,false))subset&=SatzIME.passwordField(e)&&!SatzIME.chipsAllowed(e);
        }
        check("only fields Satz treats as password fields",subset);
        check("password",SecretClip.text("Zq7!x-Lp",false));
        check("pass phrase with spaces",SecretClip.text("correct horse battery staple",false));
        check("umlauts and signs",SecretClip.text("Größe#2026€",false));
        check("not empty",!SecretClip.text("",false)&&!SecretClip.text(null,false));
        check("not with space at the start",!SecretClip.text(" geheim",false));
        check("not with line break at the end",!SecretClip.text("geheim\n",false));
        check("not several lines",!SecretClip.text("Zeile eins\nZeile zwei",false)&&!SecretClip.text("a\r\nb",false)&&!SecretClip.text("a b",false));
        check("not with tab",!SecretClip.text("a\tb",false));
        char[] longest=new char[256];Arrays.fill(longest,'x');
        check("at most 256 characters",SecretClip.text(new String(longest),false)&&!SecretClip.text(new String(longest)+"x",false));
        check("PIN digits",SecretClip.text("4711",true)&&!SecretClip.text("47a1",true));
        check("mask is eight dots",SecretClip.MASK.length()==8&&SecretClip.MASK.chars().allMatch(c->c==0x2022));
        check("45 seconds",SecretClip.MS==45000L&&SecretClip.MS<SatzIME.CLIP_OFFER_MS);
        StringBuilder out=new StringBuilder("{\"checks\":{");int passed=0;
        for(Map.Entry<String,Boolean> c:checks.entrySet()){if(out.charAt(out.length()-1)!='{')out.append(',');out.append('"').append(c.getKey()).append("\":").append(c.getValue());if(c.getValue())passed++;}
        out.append("},\"passed\":").append(passed).append(",\"total\":").append(checks.size()).append('}');
        System.out.println(out);System.exit(passed==checks.size()?0:1);
    }
}
