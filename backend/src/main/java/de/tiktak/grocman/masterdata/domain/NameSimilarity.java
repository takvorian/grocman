package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * How similar two names are (FM-BC-2, FM-P-5), from 0 to 1, on their comparison keys: case and accents do not count.
 *
 * <p>Two words match when they share most of their pairs of neighbouring letters (Dice coefficient of at least
 * {@value #SAME_WORD}): "Schokoladen" matches "Schokolade", "Milchreis" does not match "Milch". Names match by the
 * share of the words of the shorter name found in the longer one, so "Milch" is found in "Haltbare Milch 1,5 %";
 * numbers and filling words are ignored. A name that writes the words of the other one together, in whatever order, has
 * all words in common with it ("Joghurt natur" and "Naturjoghurt"): every word must be there as it is, and at most
 * {@value #LINKING_LETTERS} letters may be left over ("Schokolade Pudding" and "Schokoladenpudding").
 */
final class NameSimilarity {

    private static final double SAME_WORD = 0.8;
    /** What the likeness of the whole names adds, to put the closer of two names first. */
    private static final double WEIGHT_OF_WHOLE = 0.1;
    private static final int SHORTEST_WORD = 3;
    private static final int LINKING_LETTERS = 2;
    private static final Pattern SEPARATOR = Pattern.compile("[^a-z{}0-9]+");
    private static final Pattern NUMBER = Pattern.compile("[0-9].*");
    private static final Set<String> FILLING_WORDS = Set.of("und", "mit", "ohne", "aus", "von", "der", "die", "das",
            "and", "with", "without", "from", "the", "sonstige", "sonstiges", "other");

    private NameSimilarity() {
    }

    /**
     * A name prepared for being compared with many others.
     *
     * @param words its words, the longest first
     * @param pairs the pairs of letters of each of its words
     * @param whole those of the words with a space between them
     */
    record Name(List<String> words, List<Set<String>> pairs, Set<String> whole) {
    }

    static Name prepare(String name) {
        List<String> words = words(name);
        return new Name(words.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList(),
                words.stream().map(NameSimilarity::pairs).toList(), pairs(String.join(" ", words)));
    }

    /** 1 for names with the same words, 0 for names without a common word. */
    static double of(String first, String second) {
        return of(prepare(first), prepare(second));
    }

    static double of(Name first, Name second) {
        boolean firstIsShorter = first.words().size() <= second.words().size();
        Name shorter = firstIsShorter ? first : second;
        Name longer = firstIsShorter ? second : first;
        if (shorter.words().isEmpty()) {
            return 0;
        }
        double words = writesTogether(shorter, longer) ? 1 : shareFound(shorter.pairs(), longer.pairs());
        return words * (1 - WEIGHT_OF_WHOLE) + dice(first.whole(), second.whole()) * WEIGHT_OF_WHOLE;
    }

    private static double shareFound(List<Set<String>> words, List<Set<String>> others) {
        long found = words.stream().filter(word -> others.stream().anyMatch(other -> dice(word, other) >= SAME_WORD))
                .count();
        return (double) found / words.size();
    }

    /** Only a name of fewer words can write those of the other one together. */
    private static boolean writesTogether(Name shorter, Name longer) {
        if (shorter.words().size() == longer.words().size()) {
            return false;
        }
        String rest = String.join(" ", shorter.words());
        for (String word : longer.words()) {
            int start = rest.indexOf(word);
            if (start < 0) {
                return false;
            }
            rest = rest.substring(0, start) + " " + rest.substring(start + word.length());
        }
        return rest.replace(" ", "").length() <= LINKING_LETTERS;
    }

    private static List<String> words(String name) {
        return Arrays.stream(SEPARATOR.split(UniqueNames.comparisonKey(name)))
                .filter(word -> word.length() >= SHORTEST_WORD && !NUMBER.matcher(word).matches()
                        && !FILLING_WORDS.contains(word))
                .distinct().toList();
    }

    private static double dice(Set<String> first, Set<String> second) {
        long common = first.stream().filter(second::contains).count();
        return 2.0 * common / (first.size() + second.size());
    }

    private static Set<String> pairs(String text) {
        Set<String> pairs = new HashSet<>();
        for (int index = 0; index + 1 < text.length(); index++) {
            pairs.add(text.substring(index, index + 2));
        }
        return pairs;
    }
}
