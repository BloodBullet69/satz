package ink.satz;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * The words a swipe can mean, best first (docs/research/swipe-tippen.md): the word search over the swipe model's steps
 * (SwipeDecoder) weighed with what Predictor knows of the words, the scores of the context last given to its
 * context() and the writer's own words. It stands beside Predictor rather than in it, so the replays that compile
 * Predictor alone need nothing of swiping. Used on the prediction worker only; nothing of a swipe is kept.
 */
final class SwipeWords {
    /** How much the context counts against the fit of the keys: the exponent of a word's share in the context scores.
     *  Chosen with KEYS and SHAPE on the dev parts of the public swipe traces in their sentences (app/swipe/replay.py,
     *  results/swipe/aug30mix/replay-*.json), never on the held-out test part. With the geometry beside it the context
     *  may count in full: German gains a good point over .75, English stays within a tenth. */
    static final double CONTEXT = 1;
    /** What every key a word passes adds to its score (ln). Without it short words win too often ("to" for a swipe over
     *  "today"): a frequent short word needs only part of the way to fit. At 2.5 English is at its best and German
     *  within noise of it; words of up to three keys read as well as without. */
    static final double KEYS = 2.5;
    /** How much the plain geometry counts: taken off for every key width the swipe runs, in the mean, from the straight
     *  way through the word's keys (SwipeDecoder.away). The model reads word shapes it has seen and leans to English
     *  ones ("heute" as "here"); the way itself knows no language. At 4 every group of the dev replays reads better
     *  than without, German by two to three points; 3 and the squared form at 1 lie within noise of it. 0: not used. */
    static final double SHAPE = 4;
    static final boolean SHAPE_SQUARE = false;
    /** Words given back, and the best by fit, context and keys among which the geometry is asked. */
    static final int WORDS = 8, POOL = 32;
    /**
     * Whether the words the lexicon has only from its sentences take part, not just those of its frequency list. That
     * list writes every ß as ss ("strasse", "ausserdem"), so the words with ß are among the others, and with them many
     * joined words. Where the lexicon has a word both ways the two count as one word, shown in the spelling its
     * sentences use at least three times as often ("außerdem", but "dass"); closer than that, both stay ("Maße", "Masse").
     * On dev German reads half a point better with them and English no worse.
     */
    static final boolean WIDE = true;
    /**
     * With both languages: how much it counts that a word belongs to the language of the words before it. The model
     * leans to English shapes, and many German and English words lie on the same keys ("Wahl", "wall"). A word gets
     * LANGUAGE times ln of how well its English share (lang.share) agrees with that of the last LANGUAGE_WORDS words
     * written before it (english, the sentence before counts too), at least LANGUAGE_FLOOR: a word of the other
     * language stays possible, as in a sentence that mixes the two. Nothing where no word stands before. 0: not used.
     * Replay (aug30mix, weight 1, shape 4): German top-1 of swipe-5 dev 81.67 -> 82.49 % (n 2564), English swipe-1 dev 91.76 -> 91.88 %.
     */
    static final double LANGUAGE = 3, LANGUAGE_FLOOR = .1;
    static final int LANGUAGE_WORDS = 5;
    /** How much of the text before the cursor is looked at for that, in characters. */
    static final int BEFORE = 96;

    /** Every weight of a reading, as the constants above have them; the replay app/swipe/replay.py tries others on dev. */
    static final class Tuning {
        double context = CONTEXT, keys = KEYS, shape = SHAPE, language = LANGUAGE, languageFloor = LANGUAGE_FLOOR, extraEnglish = EXTRA_ENGLISH;
        boolean square = SHAPE_SQUARE;
        int languageWords = LANGUAGE_WORDS;
    }
    private static final Tuning FIXED = new Tuning();

    /**
     * Up to this English share of the words before the swipe the words of SwipeExtra take part (German ones the lexicon
     * lacks); above it the sentence is English and they stay out. Chosen on dev (docs/research/swipe-komposita.md).
     */
    static final double EXTRA_ENGLISH = .5;

    final Predictor predictor;
    private final boolean wide;
    /** The extra words; NONE once building with them ran out of memory. Only on the thread that reads swipes. */
    private SwipeExtra extra;
    private int[] twin;
    /** The lexicon words with ß, set with the search (build). */
    private boolean[] eszett;
    private SwipeDecoder decoder;
    private String decoderKeys;
    private final int[] ids = new int[POOL];
    private final double[] scores = new double[POOL];

    SwipeWords(Predictor predictor) { this(predictor, WIDE, SwipeExtra.NONE); }

    SwipeWords(Predictor predictor, SwipeExtra extra) { this(predictor, WIDE, extra); }

    /** With other choices of the words that take part (the replay compares them). */
    SwipeWords(Predictor predictor, boolean wide) { this(predictor, wide, SwipeExtra.NONE); }

    SwipeWords(Predictor predictor, boolean wide, SwipeExtra extra) { this.predictor = predictor; this.wide = wide; this.extra = extra == null ? SwipeExtra.NONE : extra; }

    /**
     * Builds what reading a swipe on these keys needs, if it is not there yet (once per layout, on the worker: a few
     * hundred milliseconds with the extra words on a desktop, more on a phone). Should the memory not suffice for the
     * extra words, it is built without them from then on, as before they existed.
     */
    void ready(String layout) {
        if (decoder != null && layout.equals(decoderKeys)) return;
        decoder = null; decoderKeys = null;   // the old keys' search first, so that two never take memory at once
        try {
            build(layout);
        } catch (OutOfMemoryError e) {
            if (extra.size() == 0) throw e;
            extra = SwipeExtra.NONE; twin = null;
            build(layout);
        }
    }

    private void build(String layout) {
        String[] words = predictor.lexicon();
        int lexicon = words.length, size = lexicon + extra.size();
        boolean[] use = new boolean[size];
        for (int i = 0; i < lexicon; i++) use[i] = (predictor.weighted(i) || wide && predictor.corpus(i) > 0) && !stretched(words[i]);
        // the extra words are German: not with "English only", and never one stretched by a repeated letter
        if (!predictor.englishOnly()) for (int i = lexicon; i < size; i++) use[i] = !stretched(extra.word(i - lexicon));
        boolean[] withEszett = new boolean[lexicon];
        for (int i = 0; i < lexicon; i++) withEszett[i] = words[i].indexOf('ß') >= 0;
        eszett = withEszett;
        twin = new int[lexicon];
        java.util.Arrays.fill(twin, -1);
        if (wide) for (int i = 0; i < lexicon; i++) {
            if (!use[i] || words[i].indexOf('ß') < 0) continue;
            int other = predictor.lexiconId(words[i].replace("ß", "ss"));
            if (other < 0 || !use[other]) continue;
            double sharp = predictor.corpus(i), plain = predictor.corpus(other);
            if (sharp >= 3 * plain) { twin[i] = other; use[other] = false; } else if (plain >= 3 * sharp) { twin[other] = i; use[i] = false; }
        }
        decoder = new SwipeDecoder(size, i -> i < lexicon ? words[i] : extra.word(i - lexicon), use, layout); decoderKeys = layout;
    }

    /** Drawn-out writing the lists hold ("nooooo", "hmmmm", "waaas"): a letter four times in a row, or three times in a
     *  word of fewer than eight letters (longer ones are joined words: "Schritttempo", "Brennnessel"). A swipe cannot
     *  tell them from the plain word, they would only fill the strip. */
    static boolean stretched(String word) {
        for (int k = 2, run = word.length() > 1 && word.charAt(1) == word.charAt(0) ? 2 : 1; k < word.length(); k++) {
            run = word.charAt(k) == word.charAt(k - 1) ? run + 1 : 1;
            if (run >= 4 || run == 3 && word.length() < 8) return true;
        }
        return false;
    }

    /** How English the last words before the swipe are, between 0 and 1: the mean English share of the last {@code most}
     *  words the lexicon knows, with one word's worth of "cannot tell" (.5) mixed in; .5 with no such word. */
    double english(String before, int most) {
        double sum = .5; int n = 1;
        for (int end = before == null ? 0 : before.length(); end > 0 && n <= most; ) {
            while (end > 0 && !Character.isLetter(before.charAt(end - 1))) end--;
            int start = end;
            while (start > 0 && (Character.isLetter(before.charAt(start - 1)) || start > 1 && "'\u2019".indexOf(before.charAt(start - 1)) >= 0 && Character.isLetter(before.charAt(start - 2)))) start--;
            if (start == end) break;
            int id = start == 0 && before.length() >= BEFORE ? -1 : predictor.lexiconId(Predictor.fold(Predictor.norm(before.substring(start, end))));   // not a word cut off where the look back ends
            if (id >= 0) { sum += english(id); n++; }
            end = start;
        }
        return sum / n;
    }

    /** A lexicon word's English share (lang.share), but 0 for a word with ß: no English word has one, yet lang.share gives
     *  some the share of their ss spelling ("aß" that of "ass", .88), so they came into the strip of English sentences (#285). */
    double english(int id) {
        return eszett != null && eszett[id] ? 0 : predictor.english(id);
    }

    /** ln of how well a word with this English share fits a sentence that is this English so far, at least ln floor. */
    static double agrees(double sentence, double word, double floor) {
        return Math.log(Math.max(floor, sentence * word + (1 - sentence) * (1 - word)));
    }

    /**
     * At most WORDS words: the fit of each word's keys to the swipe model's steps (SwipeModel.steps) plus CONTEXT times
     * ln of the word's share in the context scores plus KEYS for every key the word passes, less SHAPE times how far
     * the swipe runs from the word's own way. Lexicon words with a weight and the writer's own words outside the
     * lexicon compete on that one scale. Words that share their keys ("schon", "schön") differ only by the context.
     *
     * @param upper the word begins a sentence, or shift is on
     * @param trace the swipe as the model saw it (SwipeTrace.features)
     * @param keys  the keys it ran over; the steps' key columns follow keys.layout
     * @param before the text before the swipe, for the language of what is being written (nothing of it is kept)
     */
    List<String> read(float[] steps, boolean upper, float[] trace, SwipeKeys keys, String before) {
        return read(steps, keys.layout, upper, FIXED, before, trace, keys.width, keys.cu, keys.cv);
    }

    /** The same with every weight given (the replay app/swipe/replay.py compares them on dev); u, v: the key centres in
     *  key widths and rows in the order of the layout. Without trace or centres the geometry is left out. */
    List<String> read(float[] steps, String layout, boolean upper, Tuning tuning, String before, float[] trace, double width, double[] u, double[] v) {
        double context = tuning.context, bonus = tuning.keys, shape = tuning.shape;
        boolean square = tuning.square;
        ready(layout);
        String[] words = predictor.lexicon(), ownKeys = predictor.ownKeys(), ownShown = predictor.ownShown();
        SwipeExtra extra = this.extra;
        double[] extraWeight = extra.weight;
        final int lexicon = words.length, own = lexicon + extra.size();   // ids: lexicon words, then extra words, then the writer's own
        float[] share = predictor.contextScores();
        double[] ownWeights = predictor.ownWeights();
        double all = predictor.contextTotal();
        int count = steps.length / (layout.length() + 1);
        SwipeDecoder d = decoder;
        boolean geometry = shape != 0 && trace != null && u != null && v != null;
        int[] twin = this.twin;
        // how English the text is so far; a word of the other language loses up to language * ln(1 / floor)
        double english = tuning.language != 0 && predictor.english(0) >= 0 ? english(before, tuning.languageWords) : .5, language = english == .5 ? 0 : tuning.language, floor = tuning.languageFloor;
        // an extra word counts with its share of the frequency list (SwipeExtra.weight) and as German; in an English sentence it is out
        final boolean extraOut = english > tuning.extraEnglish;
        int found = d.decode(steps, count, id -> id >= lexicon
            ? (extraOut ? Double.NEGATIVE_INFINITY : context * extraWeight[id - lexicon] + bonus * d.length(id) + (language == 0 ? 0 : language * agrees(english, 0, floor)))
            : extraOut && eszett[id] && twin[id] < 0 ? Double.NEGATIVE_INFINITY   // no word with ß in an English sentence (#285)
            : context * Math.log(Math.max(share[id] + (twin[id] < 0 ? 0 : share[twin[id]]), 1e-12f) / all) + bonus * d.length(id)
            + (language == 0 ? 0 : language * agrees(english, english(extraOut && eszett[id] ? twin[id] : id), floor)), ids, scores);
        // one that stands for its ss spelling too ("groß" for "gross") is that spelling there: same keys, same counts
        if (extraOut) for (int i = 0; i < found; i++) if (ids[i] < lexicon && eszett[ids[i]]) ids[i] = twin[ids[i]];
        if (geometry) {
            for (int i = 0; i < found; i++) scores[i] -= shape * d.away(trace, width, u, v, ids[i] < lexicon ? words[ids[i]] : extra.word(ids[i] - lexicon), square);
            for (int i = 1; i < found; i++) {
                double score = scores[i]; int id = ids[i], at = i;
                while (at > 0 && scores[at - 1] < score) { scores[at] = scores[at - 1]; ids[at] = ids[at - 1]; at--; }
                scores[at] = score; ids[at] = id;
            }
        }
        for (int i = 0; i < ownKeys.length; i++) {
            if (ownWeights[i] <= 0) continue;
            double score = d.fit(steps, count, ownKeys[i]);
            if (score == Double.NEGATIVE_INFINITY) continue;
            score += context * Math.log(Math.max(ownWeights[i], 1e-12) / all) + bonus * d.length(ownKeys[i]);
            if (language != 0) score += language * Math.log(Math.max(english, 1 - english));   // the writer's own words belong to every sentence of theirs
            if (geometry) score -= shape * d.away(trace, width, u, v, ownKeys[i], square);
            if (found == POOL && score <= scores[found - 1]) continue;
            int at = found < POOL ? found++ : found - 1;
            while (at > 0 && scores[at - 1] < score) { scores[at] = scores[at - 1]; ids[at] = ids[at - 1]; at--; }
            scores[at] = score; ids[at] = own + i;
        }
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < found && out.size() < WORDS; i++) {
            int id = ids[i];
            String w = id < lexicon ? words[id] : id < own ? extra.word(id - lexicon) : ownShown[id - own];
            out.putIfAbsent(Predictor.fold(id < lexicon ? w : id < own ? w : ownKeys[id - own]),
                upper || id < lexicon && predictor.capital(id) ? Predictor.upper(w) : w);
        }
        return new ArrayList<>(out.values());
    }
}
