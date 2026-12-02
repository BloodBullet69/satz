package ink.satz;

/** Letter-key weights as used by the board's horizontal LinearLayouts. */
final class LetterGeometry {
    static final float CONTROL_WEIGHT = 1.45f;
    static final float LETTER_WEIGHT = 1f;

    static final class Row {
        final String letters;
        // Symmetric on the three supported letter rows (space, Shift or Delete).
        final float sideWeight;

        Row(String letters, float sideWeight) {
            this.letters = letters;
            this.sideWeight = sideWeight;
        }

        float totalWeight() {
            return letters.length() * LETTER_WEIGHT + 2 * sideWeight;
        }
    }

    private static final LetterGeometry DE = new LetterGeometry("qwertzuiop", "asdfghjkl", "yxcvbnm", .5f);
    private static final LetterGeometry DE_UMLAUT = new LetterGeometry("qwertzuiopü", "asdfghjklöä", "yxcvbnm", 0);
    private static final LetterGeometry EN = new LetterGeometry("qwertyuiop", "asdfghjkl", "zxcvbnm", .5f);

    final Row top, middle, bottom;

    private LetterGeometry(String top, String middle, String bottom, float inset) {
        this.top = new Row(top, 0);
        this.middle = new Row(middle, inset);
        this.bottom = new Row(bottom, CONTROL_WEIGHT);
    }

    static LetterGeometry of(boolean german, boolean dedicatedUmlauts) {
        if (!german) return EN;
        return dedicatedUmlauts ? DE_UMLAUT : DE;
    }
}
