package ink.satz;

import android.content.Context;
import android.os.Parcel;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import ink.satz.keyboard.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Names of the keyboard's keys (#103, evidence level R): in English every spoken name is the id it had before, in German
 * the fixed names are translated, and the id reaches an accessibility client (through a parcel, as across processes)
 * whatever TalkBack speaks. Board itself needs the running keyboard service; its keys use the same KeyNames calls.
 * Run: SATZ_RENDER_CLASS=ink.satz.CheckKeyNames render.sh empty x /tmp/x
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckKeyNames {
    static final String[] IDS={"Shift","Delete","Enter","Symbols","More symbols","Comma","Slash","Period","Space","Minus","Decimal","Go","Search","Send","Next","Done",
        "Move left","Move up","Move down","Move right","Return to keys","Back","Search emoji","Browse emoji","Tools","Settings","Layout","Private","Microphone",
        "Clipboard","Snippets","Emoji","Cursor","Empty suggestion","Hide suggestions","Suggest words","Enable clipboard history","Pin clip","Unpin clip",
        "Add to favorites","Remove from favorites","Remove clip","Keep audio","Discard recording","Cancel retry","Confirm retry","Cancel dictation",
        "Retry dictation here","Finish recording","Recording audio","Transcribing offline"};
    /** German names that are the same word in both languages. */
    static final java.util.Set<String> SAME=new java.util.HashSet<>(java.util.Arrays.asList("Emoji","Minus","Cursor"));
    static String extra(View v){
        AccessibilityNodeInfo info=v.createAccessibilityNodeInfo();Parcel p=Parcel.obtain();
        try{info.writeToParcel(p,0);p.setDataPosition(0);return AccessibilityNodeInfo.CREATOR.createFromParcel(p).getExtras().getString(KeyNames.EXTRA);}finally{p.recycle();}
    }
    @Test public void english(){
        RuntimeEnvironment.setQualifiers("en");Context c=RuntimeEnvironment.getApplication();
        for(String id:IDS)assertEquals(id,id,KeyNames.spoken(c,id));
        assertEquals("Suggest tomorrow",c.getString(R.string.kb_a11y_suggest,"tomorrow"));
        assertEquals("Insert hello",c.getString(R.string.kb_a11y_insert,"hello"));
        assertEquals("a",KeyNames.spoken(c,"a"));
        System.out.println("CheckKeyNames en: "+IDS.length+" names unchanged");
    }
    @Test public void german(){
        RuntimeEnvironment.setQualifiers("de");Context c=RuntimeEnvironment.getApplication();
        StringBuilder all=new StringBuilder();
        for(String id:IDS){String spoken=KeyNames.spoken(c,id);all.append(id).append(" -> ").append(spoken).append('\n');
            if(SAME.contains(id))assertEquals(id,spoken);else assertNotEquals(id,id,spoken);}
        System.out.print(all);
        LinearLayout bar=new LinearLayout(c);
        View finish=Dictation.control(bar,"Finish recording","■",true);
        assertEquals("Aufnahme beenden",String.valueOf(finish.getContentDescription()));
        assertEquals("Finish recording",KeyNames.id(finish));assertEquals("Finish recording",extra(finish));
        View trace=new VoiceTrace(c,new VoiceTrace.Tape(),true,0);
        assertEquals("Aufnahme läuft",String.valueOf(trace.getContentDescription()));assertEquals("Recording audio",extra(trace));
        View chip=KeyNames.name(new android.widget.TextView(c),"Suggest morgen",c.getString(R.string.kb_a11y_suggest,"morgen"));
        assertEquals("Vorschlag morgen",String.valueOf(chip.getContentDescription()));assertEquals("Suggest morgen",extra(chip));
        assertNull(extra(new View(c)));assertEquals("",KeyNames.id(new View(c)));
        System.out.println("CheckKeyNames de: ids survive the parcel");
    }
}
