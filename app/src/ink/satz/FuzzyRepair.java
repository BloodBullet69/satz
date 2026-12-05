package ink.satz;

import java.util.Arrays;

/** Local, full-word suggestions for multiple typing errors in the bilingual lexicon. */
final class FuzzyRepair {
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzäöüß";
    private static final int SHORT_WORD_EDITS = 2;
    private static final int MAX_CHANGES = 5;
    private static final int MIN_LENGTH = 5;
    private static final int MAX_LENGTH = 24;
    private static final int UNREACHABLE = 1_000;
    private static final int TRANSPOSE = 57;
    private static final int REPEATED_LETTER = 57;
    private static final int MISSING_LETTER = 86;
    private static final int EXTRA_LETTER = 89;
    private static final int[][] ENGLISH = keyboardCosts(false);
    private static final int[][] GERMAN = keyboardCosts(true);
    private static final int[] EMPTY = new int[0];

    private final String[] words;
    private final double[] priorCosts;
    private final LengthGroup[] groups = new LengthGroup[MAX_LENGTH + MAX_CHANGES + 1];

    FuzzyRepair(String[] words, float[] frequencies) {
        this(words, frequencies, null);
    }

    /** As above; with English shares (Predictor, English only) a word whose share is 0 is never a repair. */
    FuzzyRepair(String[] words, float[] frequencies, float[] english) {
        this.words = words;
        this.priorCosts = new double[frequencies.length];
        int[] counts = new int[groups.length];
        for (int id = 0; id < words.length; id++) if (indexable(words[id]) && (english == null || english[id] > 0)) counts[words[id].length()]++;
        for (int length = MIN_LENGTH - SHORT_WORD_EDITS; length < groups.length; length++) {
            if (counts[length] > 0) groups[length] = new LengthGroup(counts[length]);
        }
        Arrays.fill(counts, 0);
        for (int id = 0; id < words.length; id++) {
            String word = words[id];
            if (indexable(word) && (english == null || english[id] > 0)) {
                groups[word.length()].add(counts[word.length()]++, id, word);
                priorCosts[id] = -8 * Math.log(Math.max(1e-10, frequencies[id]));
            }
        }
    }

    /** Bound the distance of an explicitly selected whole-word repair before recording the pair. */
    static boolean plausiblePersonalPair(String typed,String target) {
        if(typed.length()<7||typed.length()>MAX_LENGTH||target.length()<7||target.length()>MAX_LENGTH
                ||target.startsWith(typed)||typed.startsWith(target)||!indexable(typed)||!indexable(target))return false;
        int changes=Math.min(5,typed.length()/3);
        int ceiling=changes*90;
        // A stored pair remains valid if the user later changes the physical layout.
        return new Distance(typed,GERMAN).cost(target,changes,ceiling)<=ceiling
            || new Distance(typed,ENGLISH).cost(target,changes,ceiling)<=ceiling;
    }

    int[] suggest(String lower, boolean german) {
        return suggest(lower, german, null);
    }

    /** As suggest(), and copies each returned candidate's score (edit cost plus tempered prior, lower is better). */
    int[] suggest(String lower, boolean german, double[] scoresOut) {
        int length = lower.length();
        if (length < MIN_LENGTH || length > MAX_LENGTH || !indexable(lower)) return EMPTY;
        // Seven-letter unknowns can contain three nearby-key errors. Keep the
        // wider search manual-only and use the conservative longer-word cost budget.
        int changes = length <= 6 ? SHORT_WORD_EDITS : Math.min(MAX_CHANGES, (length + 1) / 2 - 1);
        int maxCost = length <= 6 ? SHORT_WORD_EDITS * 113 : changes * 90;
        int[] letters = letterCounts(lower);
        int[] masks = masks(letters);
        int[] selected = rareLetters(letters, length, changes);
        int[][] costs = german ? GERMAN : ENGLISH;
        Distance distance = length <= 7 ? null : new Distance(lower, costs);
        int[] best = new int[3];
        double[] scores = new double[best.length];
        Arrays.fill(best, -1);
        Arrays.fill(scores, Double.POSITIVE_INFINITY);
        for (int candidateLength = length - changes; candidateLength <= length + changes; candidateLength++) {
            LengthGroup group = groups[candidateLength];
            if (group == null) continue;
            for (int block = 0; block < group.blocks; block++) {
                long candidates = 0L;
                for (int letter : selected) {
                    if (letter < 0) break;
                    candidates |= group.postings[letter * group.blocks + block];
                }
                while (candidates != 0L) {
                    int slot = (block << 6) + Long.numberOfTrailingZeros(candidates);
                    candidates &= candidates - 1;
                    int letterDifference = group.letterDifference(slot, masks, changes);
                    if (letterDifference > changes) continue;
                    int id = group.ids[slot];
                    String word = words[id];
                    if (word.equals(lower)) return EMPTY;
                    // Temper the corpus prior so spelling evidence can outrank a much more common word.
                    double prior = priorCosts[id];
                    int ceiling = (int) Math.min(maxCost, scores[best.length - 1] - prior);
                    if (letterDifference * 51 > ceiling) continue;
                    int cost = distance == null ? editCost(lower, 0, word, 0, changes, costs)
                            : distance.cost(word, changes, ceiling);
                    if (cost > ceiling) continue;
                    double score = cost + prior;
                    for (int rank = 0; rank < best.length; rank++) {
                        if (score > scores[rank] || (score == scores[rank] && id > best[rank])) continue;
                        for (int move = best.length - 1; move > rank; move--) {
                            best[move] = best[move - 1];
                            scores[move] = scores[move - 1];
                        }
                        best[rank] = id;
                        scores[rank] = score;
                        break;
                    }
                }
            }
        }
        int count = 0;
        while (count < best.length && best[count] >= 0) count++;
        if (scoresOut != null) System.arraycopy(scores, 0, scoresOut, 0, Math.min(scoresOut.length, best.length));
        return count == best.length ? best : count == 0 ? EMPTY : Arrays.copyOf(best, count);
    }

    /** Corpus prior component of a candidate's score. */
    double priorCost(int id) {
        return priorCosts[id];
    }

    private int[] rareLetters(int[] letters, int length, int changes) {
        // Cover more input positions than the multiset change budget. A transposition
        // can move those positions without removing them from the union of postings.
        int[] selected = new int[changes + 1];
        Arrays.fill(selected, -1);
        int positions = 0;
        int used = 0;
        for (int slot = 0; positions <= changes; slot++) {
            int best = -1;
            int lowest = Integer.MAX_VALUE;
            for (int letter = 0; letter < letters.length; letter++) {
                if (letters[letter] == 0 || (used & (1 << letter)) != 0) continue;
                int count = 0;
                for (int len = length - changes; len <= length + changes; len++) {
                    if (groups[len] != null) count += groups[len].counts[letter];
                }
                // Prefer a rare posting that covers multiple occurrences in the input.
                int estimated = count / letters[letter];
                if (estimated < lowest) {
                    best = letter;
                    lowest = estimated;
                }
            }
            selected[slot] = best;
            used |= 1 << best;
            positions += letters[best];
        }
        return selected;
    }

    private static final class LengthGroup {
        final int[] ids, present, repeated, triples;
        final int[] counts = new int[ALPHABET.length()];
        final int blocks;
        final long[] postings;

        LengthGroup(int size) {
            ids = new int[size];
            present = new int[size];
            repeated = new int[size];
            triples = new int[size];
            blocks = (size + 63) >>> 6;
            postings = new long[ALPHABET.length() * blocks];
        }

        void add(int slot, int id, String word) {
            ids[slot] = id;
            int once = 0, twice = 0, three = 0;
            for (int i = 0; i < word.length(); i++) {
                int bit = 1 << letter(word.charAt(i));
                three |= twice & bit;
                twice |= once & bit;
                once |= bit;
            }
            present[slot] = once;
            repeated[slot] = twice;
            triples[slot] = three;
            while (once != 0) {
                int letter = Integer.numberOfTrailingZeros(once);
                once &= once - 1;
                counts[letter]++;
                postings[letter * blocks + (slot >>> 6)] |= 1L << (slot & 63);
            }
        }

        int letterDifference(int slot, int[] masks, int changes) {
            // Count missing and extra copies up to the third occurrence of each letter.
            // A substitution accounts for one missing and one extra letter at the same time.
            int once = present[slot], twice = repeated[slot], three = triples[slot];
            int missing = Integer.bitCount(masks[0] & ~once) + Integer.bitCount(masks[1] & ~twice);
            int extra = Integer.bitCount(once & ~masks[0]) + Integer.bitCount(twice & ~masks[1]);
            if (missing > changes || extra > changes) return changes + 1;
            return Math.max(missing + Integer.bitCount(masks[2] & ~three),
                    extra + Integer.bitCount(three & ~masks[2]));
        }
    }

    private static boolean indexable(String word) {
        if (word.length() < MIN_LENGTH - SHORT_WORD_EDITS || word.length() > MAX_LENGTH + MAX_CHANGES) return false;
        for (int i = 0; i < word.length(); i++) if (letter(word.charAt(i)) < 0) return false;
        return true;
    }

    private static int letter(char ch) {
        if (ch >= 'a' && ch <= 'z') return ch - 'a';
        int special = "äöüß".indexOf(ch);
        return special < 0 ? -1 : 26 + special;
    }

    private static int[] letterCounts(String word) {
        int[] counts = new int[ALPHABET.length()];
        for (int i = 0; i < word.length(); i++) counts[letter(word.charAt(i))]++;
        return counts;
    }

    private static int[] masks(int[] counts) {
        int[] masks = new int[3];
        for (int letter = 0; letter < counts.length; letter++) {
            for (int i = 0; i < masks.length && i < counts[letter]; i++) masks[i] |= 1 << letter;
        }
        return masks;
    }

    private static final class Distance {
        final String typed;
        final int[][] replacementRows;
        final int[] inputLetters, inputExtra;
        final int[] targetLetters = new int[MAX_LENGTH + MAX_CHANGES];
        final int[] targetMissing = new int[targetLetters.length];
        final int[] a = new int[MAX_LENGTH + MAX_CHANGES + 1];
        final int[] b = new int[a.length];
        final int[] c = new int[a.length];

        Distance(String typed, int[][] costs) {
            this.typed = typed;
            inputLetters = letterCountsForDistance(typed);
            replacementRows = new int[typed.length()][];
            inputExtra = new int[typed.length()];
            for (int i = 0; i < typed.length(); i++) {
                replacementRows[i] = costs[inputLetters[i]];
                inputExtra[i] = removalCost(typed, i, EXTRA_LETTER);
            }
        }

        private static int[] letterCountsForDistance(String text) {
            int[] ids = new int[text.length()];
            for (int i = 0; i < ids.length; i++) ids[i] = letter(text.charAt(i));
            return ids;
        }

        int cost(String word, int changes, int ceiling) {
            int width = Math.min(changes, ceiling / REPEATED_LETTER);
            if (Math.abs(typed.length() - word.length()) > width) return UNREACHABLE;
            for (int j = 0; j < word.length(); j++) {
                targetLetters[j] = letter(word.charAt(j));
                targetMissing[j] = removalCost(word, j, MISSING_LETTER);
            }
            int[] previous = a, earlier = b, current = c;
            previous[0] = 0;
            int firstEnd = Math.min(word.length(), width);
            for (int j = 1; j <= firstEnd; j++) previous[j] = previous[j - 1] + targetMissing[j - 1];
            if (firstEnd < word.length()) previous[firstEnd + 1] = UNREACHABLE;
            int previousMin = 0;
            for (int i = 1; i <= typed.length(); i++) {
                int input = inputLetters[i - 1];
                int[] replacements = replacementRows[i - 1];
                int start = Math.max(1, i - width), end = Math.min(word.length(), i + width);
                int extra = inputExtra[i - 1];
                current[start - 1] = i <= width ? previous[0] + extra : UNREACHABLE;
                if (end < word.length()) current[end + 1] = UNREACHABLE;
                int minimum = current[start - 1];
                for (int j = start; j <= end; j++) {
                    int target = targetLetters[j - 1];
                    int replace = previous[j - 1] + (input == target ? 0 : replacements[target]);
                    int missing = current[j - 1] + targetMissing[j - 1];
                    int best = Math.min(replace, Math.min(missing, previous[j] + extra));
                    if (i > 1 && j > 1 && input != target && input == targetLetters[j - 2]
                            && target == inputLetters[i - 2]) best = Math.min(best, earlier[j - 2] + TRANSPOSE);
                    current[j] = best;
                    minimum = Math.min(minimum, best);
                }
                // A swap can bridge one row, so require two rows outside the budget.
                if (minimum > ceiling && previousMin > ceiling) return UNREACHABLE;
                int[] spare = earlier;
                earlier = previous;
                previous = current;
                current = spare;
                previousMin = minimum;
            }
            return previous[word.length()];
        }
    }

    private static int editCost(String typed, int i, String target, int j, int remaining, int[][] costs) {
        int typedLength = typed.length(), targetLength = target.length();
        while (i < typedLength && j < targetLength && typed.charAt(i) == target.charAt(j)) {
            i++;
            j++;
        }
        int lengthDifference = (typedLength - i) - (targetLength - j);
        if (Math.abs(lengthDifference) > remaining) return UNREACHABLE;
        if (i == typedLength) {
            int cost = 0;
            while (j < targetLength) cost += removalCost(target, j++, MISSING_LETTER);
            return cost;
        }
        if (j == targetLength) {
            int cost = 0;
            while (i < typedLength) cost += removalCost(typed, i++, EXTRA_LETTER);
            return cost;
        }
        if (remaining == 0) return UNREACHABLE;
        int next = remaining - 1;
        char typedChar = typed.charAt(i), targetChar = target.charAt(j);
        int best = costs[letter(typedChar)][letter(targetChar)] + editCost(typed, i + 1, target, j + 1, next, costs);
        if (i + 1 < typedLength && j + 1 < targetLength && typedChar == target.charAt(j + 1)
                && targetChar == typed.charAt(i + 1)) {
            best = Math.min(best, TRANSPOSE + editCost(typed, i + 2, target, j + 2, next, costs));
        }
        if (Math.abs(lengthDifference - 1) <= next) {
            best = Math.min(best, removalCost(typed, i, EXTRA_LETTER) + editCost(typed, i + 1, target, j, next, costs));
        }
        if (Math.abs(lengthDifference + 1) <= next) {
            best = Math.min(best, removalCost(target, j, MISSING_LETTER) + editCost(typed, i, target, j + 1, next, costs));
        }
        return Math.min(best, UNREACHABLE);
    }

    private static int removalCost(String word, int i, int cost) {
        char current = word.charAt(i);
        boolean repeated = (i > 0 && current == word.charAt(i - 1))
                || (i + 1 < word.length() && current == word.charAt(i + 1));
        return repeated ? REPEATED_LETTER : cost;
    }

    private static int[][] keyboardCosts(boolean german) {
        String[] rows = german ? new String[]{"qwertzuiop", "asdfghjkl", "yxcvbnm"}
                : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        int[][] costs = new int[ALPHABET.length()][ALPHABET.length()];
        for (int[] row : costs) Arrays.fill(row, 113);
        addLayoutCosts(costs, rows, new int[]{0, 50, 145});
        if (german) addLayoutCosts(costs, new String[]{"qwertzuiopü", "asdfghjklöä", "yxcvbnm"}, new int[]{0, 0, 145});
        String base = "aous", accents = "äöüß";
        for (int i = 0; i < accents.length(); i++) {
            int a = letter(base.charAt(i)), b = letter(accents.charAt(i));
            costs[a][b] = costs[b][a] = 51;
        }
        return costs;
    }

    private static void addLayoutCosts(int[][] costs, String[] rows, int[] offsets) {
        for (int row = 0; row < rows.length; row++) {
            for (int column = 0; column < rows[row].length(); column++) {
                int a = letter(rows[row].charAt(column));
                int x = column * 100 + offsets[row];
                for (int other = Math.max(0, row - 1); other <= Math.min(rows.length - 1, row + 1); other++) {
                    for (int key = 0; key < rows[other].length(); key++) {
                        int b = letter(rows[other].charAt(key));
                        int dx = Math.abs(x - (key * 100 + offsets[other]));
                        if (a == b) costs[a][b] = 0;
                        else if (row == other && dx == 100) costs[a][b] = Math.min(costs[a][b], 53);
                        else if (row != other && dx <= 100) costs[a][b] = Math.min(costs[a][b], dx <= 55 ? 63 : 75);
                    }
                }
            }
        }
    }
}
