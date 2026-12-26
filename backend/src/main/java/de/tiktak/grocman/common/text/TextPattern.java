package de.tiktak.grocman.common.text;

import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Placeholders of texts (Q-I18N-5): {@code {0}}, {@code {1}} … are replaced literally by arguments, on the server and
 * in the clients alike. There are no {@code MessageFormat} quoting rules: a single quote is an ordinary character.
 *
 * <p>A text is a valid pattern when every curly brace belongs to a placeholder {@code {n}} with a decimal index
 * without leading zeros. The server would print a stray brace literally, but the web client compiles its texts with
 * vue-i18n, which fails on an unbalanced or non-numeric brace, so such texts are rejected when they are saved.
 */
public final class TextPattern {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(0|[1-9]\\d{0,8})}");
    private static final Pattern BRACE = Pattern.compile("[{}]");
    /**
     * Letters, marks and symbols that render as nothing although Unicode counts them neither as space nor as format
     * character: combining grapheme joiner (U+034F), Hangul fillers (U+115F, U+1160, U+3164, U+FFA0), Khmer inherent
     * vowels (U+17B4, U+17B5) and the empty Braille pattern (U+2800).
     */
    static final Set<Integer> INVISIBLE_FILLERS = Set.of(0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x2800, 0x3164,
            0xFFA0);
    private static final int VARIATION_SELECTORS_START = 0xFE00;
    private static final int VARIATION_SELECTORS_END = 0xFE0F;
    private static final int VARIATION_SELECTORS_SUPPLEMENT_START = 0xE0100;
    private static final int VARIATION_SELECTORS_SUPPLEMENT_END = 0xE01EF;
    private static final int MONGOLIAN_SELECTORS_START = 0x180B;
    private static final int MONGOLIAN_SELECTORS_END = 0x180F;

    private TextPattern() {
    }

    /**
     * Whether {@code text} shows nothing: it is empty or consists only of white space (also non-breaking and other
     * space separators), control and format characters (zero-width space U+200B, joiners, bidirectional marks, the
     * byte order mark, tag characters …), the invisible fillers (Hangul fillers, the empty Braille pattern …) and the
     * variation selectors. Texts are never blank (Q-I18N), so such a text is refused like an
     * empty one.
     */
    public static boolean isBlank(String text) {
        return text.codePoints().allMatch(TextPattern::isInvisible);
    }

    private static boolean isInvisible(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                || switch (Character.getType(codePoint)) {
                    case Character.CONTROL, Character.FORMAT -> true;
                    default -> INVISIBLE_FILLERS.contains(codePoint) || isVariationSelector(codePoint);
                };
    }

    private static boolean isVariationSelector(int codePoint) {
        return codePoint >= VARIATION_SELECTORS_START && codePoint <= VARIATION_SELECTORS_END
                || codePoint >= VARIATION_SELECTORS_SUPPLEMENT_START && codePoint <= VARIATION_SELECTORS_SUPPLEMENT_END
                || codePoint >= MONGOLIAN_SELECTORS_START && codePoint <= MONGOLIAN_SELECTORS_END;
    }

    /** Whether every brace of {@code text} is part of a placeholder. */
    public static boolean isValid(String text) {
        return !BRACE.matcher(PLACEHOLDER.matcher(text).replaceAll("")).find();
    }

    /** The placeholder indexes used in {@code text}, ascending. */
    public static Set<Integer> placeholders(String text) {
        Set<Integer> indexes = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            indexes.add(Integer.parseInt(matcher.group(1)));
        }
        return indexes;
    }

    /** The placeholders as they are written, in ascending order, e.g. {@code {0}, {1}}; for messages. */
    public static String describe(Set<Integer> placeholders) {
        return String.join(", ", placeholders.stream().sorted().map(index -> "{" + index + "}").toList());
    }

    /** Replaces {@code {n}} by {@code args[n]}; placeholders without argument stay as they are. */
    public static String fill(String text, Object... args) {
        if (args.length == 0) {
            return text;
        }
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(1));
            String replacement = index < args.length ? String.valueOf(args[index]) : matcher.group();
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        return matcher.appendTail(result).toString();
    }
}
