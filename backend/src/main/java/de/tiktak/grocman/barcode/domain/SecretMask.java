package de.tiktak.grocman.barcode.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Hides the key and the header values of a configured service in what people get to see (Q-SEC-9): some services repeat
 * them in their answer. Never apply it to an answer that is still to be read: a header value may be an ordinary word of
 * it, such as {@code de} or {@code product}.
 *
 * <p>A value shorter than {@value #SHORTEST} characters is not hidden. It protects nothing, anybody could try all of
 * them, and hiding every {@code 1} would leave no readable answer.
 */
final class SecretMask {

    static final String HIDDEN = "***";
    static final int SHORTEST = 4;
    /** A header value of this length is a credential, not a language or a format, wherever it turns up. */
    private static final int UNMISTAKABLE = 16;

    private final List<String> secrets;
    private final List<String> credentials;

    SecretMask(@Nullable String key, Collection<String> headerValues) {
        List<String> all = new ArrayList<>();
        List<String> unmistakable = new ArrayList<>();
        for (String value : headerValues) {
            List<String> forms = List.of(value, withoutScheme(value));
            all.addAll(forms);
            if (value.length() >= UNMISTAKABLE) {
                unmistakable.addAll(forms);
            }
        }
        if (key != null) {
            all.add(key);
            unmistakable.add(key);
        }
        secrets = longestFirst(all);
        credentials = longestFirst(unmistakable);
    }

    /** {@code Bearer abc}: a service that complains about a token names only {@code abc}. */
    private static String withoutScheme(String headerValue) {
        return headerValue.substring(headerValue.indexOf(' ') + 1);
    }

    /** A secret that contains another one is hidden as a whole. */
    private static List<String> longestFirst(Collection<String> values) {
        return values.stream().filter(value -> value.length() >= SHORTEST).distinct()
                .sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    /** The text with every secret replaced, however it is encoded. */
    String hide(String text) {
        return hide(text, secrets);
    }

    /** Whether the text holds the key or a header value that cannot be there by chance. */
    boolean holdsCredential(String text) {
        return !hide(text, credentials).equals(text);
    }

    private static String hide(String text, List<String> hidden) {
        String clean = text;
        for (String secret : hidden) {
            clean = hideEncoded(clean, secret).replace(secret, HIDDEN);
        }
        return clean;
    }

    private static String hideEncoded(String text, String secret) {
        StringBuilder clean = new StringBuilder(text.length());
        int position = 0;
        while (position < text.length()) {
            int end = endOfSecret(text, position, secret);
            if (end < 0) {
                clean.append(text.charAt(position));
                position++;
            } else {
                clean.append(HIDDEN);
                position = end;
            }
        }
        return clean.toString();
    }

    /** Where the secret that begins at {@code start} ends; -1 when none begins there. */
    private static int endOfSecret(String text, int start, String secret) {
        int position = start;
        for (int index = 0; index < secret.length(); index++) {
            int length = lengthOf(secret.charAt(index), text, position);
            if (length == 0) {
                return -1;
            }
            position += length;
        }
        return position;
    }

    /**
     * How many characters stand for {@code character} at {@code position}: itself, percent-encoded or escaped in JSON,
     * with hexadecimal digits in either case; 0 when it is not there.
     */
    private static int lengthOf(char character, String text, int position) {
        if (position >= text.length()) {
            return 0;
        }
        char first = text.charAt(position);
        if (first == '%' || first == '\\') {
            String code = first == '%' ? String.format("%%%02x", (int) character)
                    : String.format("\\u%04x", (int) character);
            if (text.regionMatches(true, position, code, 0, code.length())) {
                return code.length();
            }
        }
        if (first == '\\' && "\"\\/".indexOf(character) >= 0 && text.startsWith(String.valueOf(character),
                position + 1)) {
            return 2;
        }
        return first == character ? 1 : 0;
    }
}
