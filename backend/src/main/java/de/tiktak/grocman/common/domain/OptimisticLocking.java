package de.tiktak.grocman.common.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client-side optimistic locking (API-C-6, Q-NF-2): {@code PUT}/{@code PATCH}/{@code DELETE} must send the version
 * they read, either as body field {@code version} or as {@code If-Match} header.
 *
 * <p>Typical use in a domain service: {@code OptimisticLocking.verify(OptimisticLocking.requestedVersion(
 * request.version(), ifMatch), entity);} before changing the entity. A concurrent commit between check and flush is
 * still caught by JPA's {@code @Version} and also ends in 409.
 */
public final class OptimisticLocking {

    /** Field name reported in the validation error when no version was sent. */
    public static final String VERSION_FIELD = "version";

    /** A bare number or a strong entity tag ({@code "3"}); weak tags are not precise enough for a version. */
    private static final Pattern ENTITY_TAG = Pattern.compile("^(?:(\\d+)|\"(\\d+)\")$");

    private OptimisticLocking() {
    }

    /**
     * Returns the version the client sent, as body field {@code version} or as {@code If-Match} header ({@code 3} or
     * {@code "3"}).
     *
     * @throws ValidationException 400 {@code VALIDATION_FAILED} on field {@code version}: {@code REQUIRED} when neither
     *     is present; {@code INVALID} when the header is not a non-negative number fitting a {@code long} (weak tags and
     *     unbalanced quotes included) or when body and header name different versions
     */
    public static long requestedVersion(Long bodyVersion, String ifMatchHeader) {
        boolean hasHeader = ifMatchHeader != null && !ifMatchHeader.isBlank();
        if (!hasHeader) {
            if (bodyVersion == null) {
                throw invalidVersion(ErrorCodes.FIELD_REQUIRED);
            }
            return bodyVersion;
        }
        long headerVersion = parseIfMatch(ifMatchHeader.strip());
        if (bodyVersion != null && bodyVersion != headerVersion) {
            throw invalidVersion(ErrorCodes.FIELD_INVALID);
        }
        return headerVersion;
    }

    private static long parseIfMatch(String header) {
        Matcher matcher = ENTITY_TAG.matcher(header);
        if (!matcher.matches()) {
            throw invalidVersion(ErrorCodes.FIELD_INVALID);
        }
        String digits = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException tooLarge) {
            throw invalidVersion(ErrorCodes.FIELD_INVALID);
        }
    }

    /**
     * Compares the client's version with the entity's current version.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when they differ
     */
    public static void verify(long requestedVersion, BaseEntity entity) {
        if (entity.getVersion() == null || requestedVersion != entity.getVersion()) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    private static ValidationException invalidVersion(String fieldCode) {
        return new ValidationException(new FieldViolation(VERSION_FIELD, fieldCode));
    }
}
