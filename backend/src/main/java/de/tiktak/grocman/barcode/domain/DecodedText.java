package de.tiktak.grocman.barcode.domain;

import java.util.Arrays;
import java.util.List;

/**
 * A text of a service with its encodings undone once: percent-encoding, the escapes of JSON and the entities of HTML,
 * each with hexadecimal digits in either case. It still knows where each character stood, so that a secret can be found
 * and hidden in the text as it was sent (Q-SEC-9).
 *
 * <p>A plus sign may stand for a space, so the two count as the same character. Everything here takes time in
 * proportion to the length of the text: it comes from a third party.
 */
final class DecodedText {

    private static final int HEX = 16;
    private static final int PERCENT_DIGITS = 2;
    private static final int UNICODE_DIGITS = 4;
    /** Leading zeros included, more than any printable character needs. */
    private static final int MOST_ENTITY_DIGITS = 7;

    /** One character and the notation that stands for it. */
    private record Entity(String notation, char character) {
    }

    private static final List<Entity> ENTITIES = List.of(new Entity("&amp;", '&'), new Entity("&lt;", '<'),
            new Entity("&gt;", '>'), new Entity("&quot;", '"'), new Entity("&apos;", '\''));

    private final String text;
    private final char[] characters;
    /** Where in the text each character begins; one more for the end. */
    private final int[] starts;
    private int length;

    private DecodedText(String text) {
        this.text = text;
        this.characters = new char[text.length()];
        this.starts = new int[text.length() + 1];
    }

    /** The text with its encodings undone. */
    static DecodedText of(String text) {
        DecodedText decoded = new DecodedText(text);
        int position = 0;
        while (position < text.length()) {
            position = decoded.readAt(position);
        }
        decoded.starts[decoded.length] = position;
        return decoded;
    }

    /** The text as it is. */
    static DecodedText literal(String text) {
        DecodedText literal = new DecodedText(text);
        for (int position = 0; position < text.length(); position++) {
            literal.add(text.charAt(position), position, 1);
        }
        literal.starts[literal.length] = text.length();
        return literal;
    }

    private int add(char character, int position, int width) {
        characters[length] = character == '+' ? ' ' : character;
        starts[length] = position;
        length++;
        return position + width;
    }

    /** Reads the character at {@code position} and returns where the next one begins. */
    private int readAt(int position) {
        char first = text.charAt(position);
        return switch (first) {
            case '%' -> hexadecimal(position, position + 1, PERCENT_DIGITS);
            case '\\' -> escape(position);
            case '&' -> entity(position);
            default -> add(first, position, 1);
        };
    }

    /** A code of a fixed number of digits; without them the first character stands for itself. */
    private int hexadecimal(int position, int digitsAt, int digits) {
        int end = digitsAt + digits;
        int code = end <= text.length() ? number(digitsAt, end, HEX) : -1;
        return code < 0 ? add(text.charAt(position), position, 1) : add((char) code, position, end - position);
    }

    private int escape(int position) {
        char next = position + 1 < text.length() ? text.charAt(position + 1) : ' ';
        if (next == 'u') {
            return hexadecimal(position, position + 2, UNICODE_DIGITS);
        }
        boolean escaped = next == '"' || next == '\\' || next == '/';
        return escaped ? add(next, position, 2) : add('\\', position, 1);
    }

    private int entity(int position) {
        for (Entity entity : ENTITIES) {
            if (text.regionMatches(true, position, entity.notation(), 0, entity.notation().length())) {
                return add(entity.character(), position, entity.notation().length());
            }
        }
        if (!text.startsWith("&#", position)) {
            return add('&', position, 1);
        }
        boolean hexadecimal = text.regionMatches(true, position + 2, "x", 0, 1);
        int digitsAt = position + (hexadecimal ? 3 : 2);
        int end = digitsAt;
        while (end < text.length() && end - digitsAt <= MOST_ENTITY_DIGITS && text.charAt(end) != ';') {
            end++;
        }
        boolean complete = end > digitsAt && end < text.length() && text.charAt(end) == ';';
        int code = complete ? number(digitsAt, end, hexadecimal ? HEX : 10) : -1;
        return code < 0 || code > Character.MAX_VALUE ? add('&', position, 1)
                : add((char) code, position, end + 1 - position);
    }

    /** The number in these digits, -1 when one of them is none. */
    private int number(int from, int to, int radix) {
        int number = 0;
        for (int position = from; position < to; position++) {
            int digit = Character.digit(text.charAt(position), radix);
            if (digit < 0) {
                return -1;
            }
            number = number * radix + digit;
        }
        return number;
    }

    /**
     * Notes every place of the text at which the secret stands (Knuth, Morris and Pratt).
     *
     * @param ends per position of the text the end of the longest secret that begins there, 0 for none
     */
    void find(String secret, int[] ends) {
        char[] wanted = secret.replace('+', ' ').toCharArray();
        int[] restarts = restarts(wanted);
        int matched = 0;
        for (int index = 0; index < length; index++) {
            matched = continued(wanted, restarts, matched, characters[index]);
            if (matched == wanted.length) {
                int start = starts[index + 1 - matched];
                ends[start] = Math.max(ends[start], starts[index + 1]);
                matched = restarts[matched - 1];
            }
        }
    }

    /** For each beginning of the secret the length of the longest shorter beginning that it ends with. */
    private static int[] restarts(char[] wanted) {
        int[] restarts = new int[wanted.length];
        for (int index = 1; index < wanted.length; index++) {
            restarts[index] = continued(wanted, restarts, restarts[index - 1], wanted[index]);
        }
        return restarts;
    }

    private static int continued(char[] wanted, int[] restarts, int matched, char next) {
        int length = matched;
        while (length > 0 && wanted[length] != next) {
            length = restarts[length - 1];
        }
        return wanted[length] == next ? length + 1 : 0;
    }

    /** The text with every noted place replaced; places that overlap become one. */
    static String replace(String text, int[] ends, String replacement) {
        if (Arrays.stream(ends).allMatch(end -> end == 0)) {
            return text;
        }
        StringBuilder clean = new StringBuilder(text.length());
        int position = 0;
        while (position < text.length()) {
            if (ends[position] == 0) {
                clean.append(text.charAt(position));
                position++;
            } else {
                clean.append(replacement);
                position = endOfPlace(ends, position);
            }
        }
        return clean.toString();
    }

    private static int endOfPlace(int[] ends, int start) {
        int end = ends[start];
        for (int position = start; position < end; position++) {
            end = Math.max(end, ends[position]);
        }
        return end;
    }
}
