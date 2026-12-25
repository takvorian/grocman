package de.tiktak.grocman.label.domain;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Wraps the text of a label to the lines of its format and cuts the rest with "…" (FM-QR-3). A line breaks at a space;
 * a word that is longer than a line is broken where the line ends. No line is ever wider than allowed: where not even
 * the next character fits, the text ends, with "…" if that fits. The check of a format ({@link LabelGeometry}) leaves
 * enough room for every single character.
 */
final class LabelText {

    private static final String ELLIPSIS = "…";
    private static final char SPACE = ' ';

    private LabelText() {
    }

    /**
     * @param text printable text with single spaces ({@link LabelFont#printable})
     * @param fits whether a text fits on one line
     */
    static List<String> wrap(String text, int maxLines, Predicate<String> fits) {
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (!rest.isEmpty()) {
            if (lines.size() == maxLines - 1) {
                return withEnd(lines, rest, fits);
            }
            String line = firstLine(rest, fits);
            if (line.isEmpty()) {
                return withEnd(lines, rest, fits);
            }
            lines.add(line.strip());
            rest = rest.substring(line.length()).strip();
        }
        return lines;
    }

    private static String firstLine(String text, Predicate<String> fits) {
        if (fits.test(text)) {
            return text;
        }
        String longest = longestStart(text, fits);
        if (longest.length() == text.length() || text.charAt(longest.length()) == SPACE) {
            return longest;
        }
        int space = longest.lastIndexOf(SPACE);
        return space > 0 ? longest.substring(0, space) : longest;
    }

    /** Adds the last line: the rest of the text, cut if need be. */
    private static List<String> withEnd(List<String> lines, String rest, Predicate<String> fits) {
        String end = fits.test(rest) ? rest
                : longestStart(rest, start -> fits.test(start.strip() + ELLIPSIS)).strip() + ELLIPSIS;
        if (fits.test(end)) {
            lines.add(end);
        }
        return lines;
    }

    /** The longest beginning of {@code text} that fits, maybe empty, never half of a combined character. */
    private static String longestStart(String text, Predicate<String> fits) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        int end = 0;
        for (int next = characters.next(); next != BreakIterator.DONE && fits.test(text.substring(0, next));
                next = characters.next()) {
            end = next;
        }
        return text.substring(0, end);
    }
}
