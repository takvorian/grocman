package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.Arrays;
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
 * numbers and filling words are ignored. Names whose words run together, in whatever order, have all words in common
 * ("Joghurt natur" and "Naturjoghurt").
 */
final class NameSimilarity {

    private static final double SAME_WORD = 0.8;
    /** What the likeness of the whole names adds, to put the closer of two names first. */
    private static final double WEIGHT_OF_WHOLE = 0.1;
    private static final int SHORTEST_WORD = 3;
    private static final Pattern SEPARATOR = Pattern.compile("[^a-z{}0-9]+");
    private static final Pattern NUMBER = Pattern.compile("[0-9].*");
    private static final Set<String> FILLING_WORDS = Set.of("und", "mit", "ohne", "aus", "von", "der", "die", "das",
            "and", "with", "without", "from", "the", "sonstige", "sonstiges", "other");

    private NameSimilarity() {
    }

    /**
     * A name prepared for being compared with many others.
     *
     * @param words the pairs of letters of each of its words
     * @param whole those of the words with a space between them
     * @param joined those of the words without one
     */
    record Name(List<Set<String>> words, Set<String> whole, Set<String> joined) {
    }

    static Name prepare(String name) {
        List<String> words = words(name);
        return new Name(words.stream().map(NameSimilarity::pairs).toList(), pairs(String.join(" ", words)),
                pairs(String.join("", words)));
    }

    /** 1 for names with the same words, 0 for names without a common word. */
    static double of(String first, String second) {
        return of(prepare(first), prepare(second));
    }

    static double of(Name first, Name second) {
        boolean firstIsShorter = first.words().size() <= second.words().size();
        List<Set<String>> shorter = firstIsShorter ? first.words() : second.words();
        List<Set<String>> longer = firstIsShorter ? second.words() : first.words();
        if (shorter.isEmpty()) {
            return 0;
        }
        long found = dice(first.joined(), second.joined()) >= SAME_WORD ? shorter.size()
                : shorter.stream().filter(word -> longer.stream().anyMatch(other -> dice(word, other) >= SAME_WORD))
                        .count();
        double words = (double) found / shorter.size();
        return words * (1 - WEIGHT_OF_WHOLE) + dice(first.whole(), second.whole()) * WEIGHT_OF_WHOLE;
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
