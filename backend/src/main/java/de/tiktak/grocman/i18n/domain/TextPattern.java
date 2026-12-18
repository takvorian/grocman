package de.tiktak.grocman.i18n.domain;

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

    private TextPattern() {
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
