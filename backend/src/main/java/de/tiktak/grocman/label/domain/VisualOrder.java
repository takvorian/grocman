package de.tiktak.grocman.label.domain;

import java.text.Bidi;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hebrew and Arabic are read from right to left, but a PDF draws characters from left to right: each printed line is
 * put into the order in which its characters stand on paper (Unicode bidirectional algorithm; FM-QR-3). A letter keeps
 * its combining marks, brackets in right-to-left parts are mirrored. Arabic letters are not joined: each is printed in
 * the isolated form of its character.
 */
final class VisualOrder {

    private static final String BRACKETS = "()[]{}<>«»‹›≤≥";
    private static final Map<String, String> MIRRORED = mirrored();

    private VisualOrder() {
    }

    private static Map<String, String> mirrored() {
        Map<String, String> pairs = new HashMap<>();
        for (int index = 0; index < BRACKETS.length(); index += 2) {
            String left = BRACKETS.substring(index, index + 1);
            String right = BRACKETS.substring(index + 1, index + 2);
            pairs.put(left, right);
            pairs.put(right, left);
        }
        return Map.copyOf(pairs);
    }

    /** Whether a text is read from right to left: decided by its first letter, for all its lines. */
    static boolean isRightToLeft(String text) {
        return !new Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight();
    }

    /** {@code line} from left to right as printed, as part of a text read in the given direction. */
    static String of(String line, boolean rightToLeft) {
        Bidi bidi = new Bidi(line, rightToLeft ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
        if (bidi.isLeftToRight()) {
            return line;
        }
        List<Integer> starts = characterStarts(line);
        String[] characters = new String[starts.size() - 1];
        byte[] levels = new byte[characters.length];
        for (int index = 0; index < characters.length; index++) {
            String character = line.substring(starts.get(index), starts.get(index + 1));
            levels[index] = (byte) bidi.getLevelAt(starts.get(index));
            characters[index] = isRightToLeft(levels[index]) ? MIRRORED.getOrDefault(character, character) : character;
        }
        Bidi.reorderVisually(levels, 0, characters, 0, characters.length);
        return String.join("", characters);
    }

    /** Odd levels of the bidirectional algorithm run from right to left. */
    private static boolean isRightToLeft(byte level) {
        return level % 2 != 0;
    }

    private static List<Integer> characterStarts(String line) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(line);
        List<Integer> starts = new ArrayList<>();
        for (int start = characters.first(); start != BreakIterator.DONE; start = characters.next()) {
            starts.add(start);
        }
        return starts;
    }
}
