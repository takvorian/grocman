package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Optional texts of one line: receipt texts of stores (FM-L-4), label texts of products (FM-QR-3). */
final class SingleLineText {

    /** Tab, line feed, vertical tab, form feed, carriage return, line and paragraph separator. */
    private static final Pattern LINE_BREAK = Pattern.compile("[\\t\\n\\x{0B}\\f\\r\\x{2028}\\x{2029}]");
    /** Runs of spaces (every Unicode space separator). */
    private static final Pattern SPACES = Pattern.compile("\\p{Zs}+");

    private SingleLineText() {
    }

    /** The text as stored: trimmed, inner spaces collapsed to one, blank as none. */
    static @Nullable String stored(@Nullable String text) {
        String trimmed = OrderedRecord.optionalText(text);
        return trimmed == null ? null : SPACES.matcher(trimmed).replaceAll(" ");
    }

    /**
     * What is wrong with {@code text}: a line break or tab ({@code TEXT_NOT_SINGLE_LINE}), a character names refuse
     * ({@code TEXT_INVALID_CHARACTER}), or more than {@code maxLength} characters, counted as stored
     * ({@code TEXT_TOO_LONG}).
     */
    static Optional<FieldViolation> violation(String field, @Nullable String text, int maxLength) {
        String stored = stored(text);
        if (stored == null) {
            return Optional.empty();
        }
        if (LINE_BREAK.matcher(stored).find()) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_NOT_SINGLE_LINE));
        }
        if (!UniqueNames.hasOnlyAllowedCharacters(stored)) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_INVALID_CHARACTER));
        }
        return stored.length() > maxLength
                ? Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_TOO_LONG, maxLength)) : Optional.empty();
    }
}
