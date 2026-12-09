package ink.satz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the keyboard remembers about the word just swiped, until anything else happens: the word that went in, the
 * other readings of the swipe for the strip, and the words taken back with backspace so that swiping again right
 * away brings the next reading instead of the same word. Held in memory only, never stored or logged.
 */
final class SwipeWord {
    private final List<String> readings = new ArrayList<>(), skipped = new ArrayList<>();
    private String word;
    private boolean tookBack;

    /** The word in the text that came from the last swipe; null when there is none (any more). */
    String word() { return word; }

    /**
     * A swipe was read, best word first. Returns the word to put in, or null when the swipe gave none. Words taken
     * back just before are passed over unless nothing else is left.
     */
    String decoded(List<String> words) {
        if (!tookBack) skipped.clear();                 // the swipe before was kept: a new word begins
        tookBack = false; readings.clear(); word = null;
        for (String w : words) if (!skipped(w)) readings.add(w);
        if (readings.isEmpty()) skipped.clear();        // every reading was taken back: the writer means one of them
        for (String w : words) if (!readings.contains(w)) readings.add(w);
        if (readings.isEmpty()) return null;
        return word = readings.get(0);
    }

    /** The other readings for the strip, best first. */
    List<String> others() {
        List<String> out = new ArrayList<>();
        for (String w : readings) if (!w.equals(word)) out.add(w);
        return out;
    }

    /** Whether tapping this in the strip would replace the swiped word. */
    boolean offers(String value) { return word != null && !value.equals(word) && readings.contains(value); }

    /** A reading tapped in the strip replaced the word; the replaced word counts as taken back. */
    void chosen(String value) {
        if (word == null) return;
        skipped.add(word); word = value;
    }

    /** Backspace removed the swiped word. */
    void takenBack() {
        if (word == null) return;
        skipped.add(word); word = null; readings.clear(); tookBack = true;
    }

    /** Anything else happened (a key, a tap in the strip that is no reading, the cursor moved, the field changed). */
    void left() { word = null; readings.clear(); skipped.clear(); tookBack = false; }

    private boolean skipped(String w) {
        String low = w.toLowerCase(Locale.ROOT);
        for (String s : skipped) if (s.toLowerCase(Locale.ROOT).equals(low)) return true;
        return false;
    }
}
