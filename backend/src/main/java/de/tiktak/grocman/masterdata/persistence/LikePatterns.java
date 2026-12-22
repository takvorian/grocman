package de.tiktak.grocman.masterdata.persistence;

/**
 * {@code LIKE} patterns with the escape character {@value #ESCAPE}, which no database treats specially in a string
 * literal.
 */
final class LikePatterns {

    static final char ESCAPE = '!';
    private static final String WILDCARD = "%";
    private static final String SINGLE = "_";

    private LikePatterns() {
    }

    /** A pattern matching every text that contains {@code part} literally. */
    static String containing(String part) {
        String escaped = part.replace(String.valueOf(ESCAPE), ESCAPE + String.valueOf(ESCAPE))
                .replace(WILDCARD, ESCAPE + WILDCARD)
                .replace(SINGLE, ESCAPE + SINGLE);
        return WILDCARD + escaped + WILDCARD;
    }
}
