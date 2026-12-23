package de.tiktak.grocman.barcode.domain;

/**
 * What a service literally sent.
 *
 * @param status HTTP status
 * @param body the text, cut off after {@value #MAX_LENGTH} characters
 */
public record RawAnswer(int status, String body, boolean truncated) {

    /** More than anybody reads, but room for a large product. */
    static final int MAX_LENGTH = 100_000;

    static RawAnswer of(int status, String body) {
        boolean truncated = body.length() > MAX_LENGTH;
        return new RawAnswer(status, truncated ? body.substring(0, MAX_LENGTH) : body, truncated);
    }
}
