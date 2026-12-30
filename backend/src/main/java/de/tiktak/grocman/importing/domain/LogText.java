package de.tiktak.grocman.importing.domain;

import java.util.PrimitiveIterator;

/** Makes texts of another system storable: no database refuses them, and none is longer than its column. */
final class LogText {

    /** Longest name and argument of a message. */
    static final int MAX_LENGTH = 250;
    private static final String ELLIPSIS = "…";
    private static final int REPLACEMENT = 0xFFFD;

    private LogText() {
    }

    /** For messages: control characters and unpaired surrogates replaced, the rest cut with an ellipsis. */
    static String shortened(String text) {
        StringBuilder safe = new StringBuilder();
        text.codePoints().limit(MAX_LENGTH + 1L)
                .map(point -> isStorable(point) && !Character.isISOControl(point) ? point : REPLACEMENT)
                .forEach(safe::appendCodePoint);
        return safe.length() <= MAX_LENGTH ? safe.toString()
                : cut(safe.toString(), MAX_LENGTH - ELLIPSIS.length()) + ELLIPSIS;
    }

    /** The first characters, at most {@code maxLength} UTF-16 units, never half a surrogate pair. */
    static String cut(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(maxLength - 1)) ? maxLength - 1 : maxLength;
        return text.substring(0, end);
    }

    /** The text without the characters no database stores: NUL and unpaired surrogates. */
    static String storable(String text) {
        StringBuilder kept = new StringBuilder(text.length());
        for (PrimitiveIterator.OfInt points = text.codePoints().iterator(); points.hasNext();) {
            int point = points.nextInt();
            if (isStorable(point)) {
                kept.appendCodePoint(point);
            }
        }
        return kept.toString();
    }

    private static boolean isStorable(int point) {
        return point != 0 && !(point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE);
    }
}
