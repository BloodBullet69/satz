package ink.satz;

import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Actions for marked text (#320), desktop check R: case and wrapping as TextActions computes them, and when a selection
 * counts as read whole. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckTextActions render.sh x x <out>
 */
public class CheckTextActions {
    private static String a(TextActions.Kind k,String s){return TextActions.apply(k,s,true);}
    @Test public void caseOfWords(){
        assertEquals("MORGEN BEIM BAHNHOF",a(TextActions.Kind.UPPER,"morgen beim Bahnhof"));
        assertEquals("morgen beim bahnhof",a(TextActions.Kind.LOWER,"MORGEN Beim bahnhof"));
        assertEquals("Morgen Beim Bahnhof",a(TextActions.Kind.TITLE,"MORGEN beim bAHNHOF"));
        // An apostrophe or a hyphen inside a word starts no new word for Abc; a digit is no letter to raise.
        assertEquals("Don't Go-Kart 3d",a(TextActions.Kind.TITLE,"don't go-kart 3d"));
        // ß becomes the capital ẞ, so ABC then abc gives the word back as it was.
        assertEquals("STRAẞE",a(TextActions.Kind.UPPER,"Straße"));
        assertEquals("straße",a(TextActions.Kind.LOWER,"STRAẞE"));
        assertEquals("ÄRGER ÜBER ÖL",a(TextActions.Kind.UPPER,"ärger über öl"));
        // Not the Turkish rules whatever the phone's language: I stays i.
        assertEquals("illinois",a(TextActions.Kind.LOWER,"ILLINOIS"));
    }
    @Test public void wrapAndUnwrap(){
        assertEquals("„bis gleich“",a(TextActions.Kind.QUOTES,"bis gleich"));
        assertEquals("“see you”",TextActions.apply(TextActions.Kind.QUOTES,"see you",false));
        assertEquals("(siehe oben)",a(TextActions.Kind.PARENS,"siehe oben"));
        // A second tap takes them away again, whichever usual quotes the text has.
        assertEquals("bis gleich",a(TextActions.Kind.QUOTES,"„bis gleich“"));
        assertEquals("see you",a(TextActions.Kind.QUOTES,"“see you”"));
        assertEquals("ok",a(TextActions.Kind.QUOTES,"\"ok\""));
        assertEquals("siehe oben",a(TextActions.Kind.PARENS,"(siehe oben)"));
        // An apostrophe inside a word is no quote: the pair still comes off.
        assertEquals("„don’t forget“",a(TextActions.Kind.QUOTES,"don’t forget"));
        assertEquals("don’t forget",a(TextActions.Kind.QUOTES,"„don’t forget“"));
        assertEquals("Wie geht's",a(TextActions.Kind.QUOTES,"„Wie geht's“"));
        // Spaces at the edges of a marking stay outside.
        assertEquals(" „wort“ ",a(TextActions.Kind.QUOTES," wort "));
        // Only a pair that encloses the whole comes off: (a) und (b) gets new brackets, „a“ und „b“ new quotes.
        assertEquals("((a) und (b))",a(TextActions.Kind.PARENS,"(a) und (b)"));
        assertEquals("„„a“ und „b““",a(TextActions.Kind.QUOTES,"„a“ und „b“"));
        // A lone mark or a mismatched pair is wrapped, never cut.
        assertEquals("„„nur auf“",a(TextActions.Kind.QUOTES,"„nur auf"));
        assertEquals("(x])",a(TextActions.Kind.PARENS,"x]"));
    }
    @Test public void emptyOrBlankIsLeft(){
        assertNull(a(TextActions.Kind.UPPER,""));
        assertNull(a(TextActions.Kind.QUOTES,"   "));
        assertNull(a(TextActions.Kind.UPPER,"123 !?"));
        // Nothing to change: no action, so nothing is rewritten in the field.
        assertNull(a(TextActions.Kind.UPPER,"ABC"));
    }
    @Test public void readWhole(){
        assertTrue(TextActions.whole("abc",10,13));
        assertTrue(TextActions.whole("ab😀",3,7));
        // Cut short by the editor, or longer than the actions take: never replaced.
        assertFalse(TextActions.whole("ab",10,13));
        assertFalse(TextActions.whole(null,10,13));
        assertFalse(TextActions.whole("",4,4));
        StringBuilder big=new StringBuilder();for(int i=0;i<=TextActions.MAX;i++)big.append('a');
        assertFalse(TextActions.whole(big,0,big.length()));
        assertTrue(TextActions.whole(big.substring(1),0,TextActions.MAX));
    }
    @Test public void undo(){
        TextActions.Undo u=new TextActions.Undo("morgen","MORGEN",5);
        assertEquals("morgen",u.back("MORGEN",5));
        // Once the text or the place changed, there is nothing to take back.
        assertNull(u.back("MORGEN!",5));
        assertNull(u.back("MORGEN",6));
    }
}
