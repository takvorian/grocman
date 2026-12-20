package de.tiktak.grocman.delivery.api;

import java.math.BigInteger;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpRange;

/**
 * W01.1: what a {@code Range} request for the APK gets (RFC 9110, 14.2 and 13.1.5). The range is ignored, so the whole
 * file is sent, when {@code If-Range} does not match the current file, when the unit is not {@code bytes} or when the
 * header is not valid {@code bytes} syntax. A valid range that cannot be served (start at or beyond the end, more
 * ranges or more bytes than Spring serves) is unsatisfiable (416). Spring's own handling would answer the last two
 * cases with 416 and the whole file, and it does not know {@code If-Range}.
 */
final class RangeRequest {

    /** How the request is answered. */
    enum Answer {
        /** No range: the whole file. */
        WHOLE_FILE,
        /** A range that must be ignored: the whole file, which Spring must not cut. */
        IGNORED_RANGE,
        /** A range Spring serves (206). */
        PARTS,
        /** 416. */
        UNSATISFIABLE
    }

    /** The unit Spring understands, exactly as it expects it. */
    private static final String BYTES_UNIT = "bytes=";
    /** One range: first-last, first- or -suffix (RFC 9110, 14.1.2). */
    private static final Pattern RANGE_SPEC = Pattern.compile("\\s*(?:(\\d+)-(\\d*)|-(\\d+))\\s*");
    private static final String RANGE_SEPARATOR = ",";
    private static final String STRONG_TAG_START = "\"";
    private static final String WEAK_TAG_START = "W/";
    private static final long MILLIS_PER_SECOND = 1000;

    private RangeRequest() {
    }

    static Answer answer(@Nullable String range, @Nullable String ifRange, String entityTag, long lastModified,
            Resource file) {
        if (range == null) {
            return Answer.WHOLE_FILE;
        }
        if (ifRange != null && !ifRangeMatches(ifRange, entityTag, lastModified)) {
            return Answer.IGNORED_RANGE;
        }
        if (!range.startsWith(BYTES_UNIT) || !validBytesRanges(range.substring(BYTES_UNIT.length()))) {
            return Answer.IGNORED_RANGE;
        }
        try {
            HttpRange.toResourceRegions(HttpRange.parseRanges(range), file);
            return Answer.PARTS;
        } catch (IllegalArgumentException unsatisfiable) {
            return Answer.UNSATISFIABLE;
        }
    }

    /** Every range is first-last (first not after last), first- or -suffix. */
    private static boolean validBytesRanges(String ranges) {
        for (String spec : ranges.split(RANGE_SEPARATOR, -1)) {
            Matcher matcher = RANGE_SPEC.matcher(spec);
            if (!matcher.matches()) {
                return false;
            }
            String first = matcher.group(1);
            String last = matcher.group(2);
            if (first != null && !last.isEmpty() && new BigInteger(last).compareTo(new BigInteger(first)) < 0) {
                return false;
            }
        }
        return true;
    }

    /** A strong entity tag that equals the current one, or the exact date of the last modification. */
    private static boolean ifRangeMatches(String ifRange, String entityTag, long lastModified) {
        String value = ifRange.trim();
        if (value.startsWith(STRONG_TAG_START) || value.startsWith(WEAK_TAG_START)) {
            return value.equals(entityTag);
        }
        try {
            long seconds = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond();
            return seconds == lastModified / MILLIS_PER_SECOND;
        } catch (DateTimeParseException notADate) {
            return false;
        }
    }
}
