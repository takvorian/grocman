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

    private static final Pattern ENTITY_TAG = Pattern.compile("^(?:W/)?\"?(\\d+)\"?$");

    private OptimisticLocking() {
    }

    /**
     * Returns the version the client sent: the body field if present, otherwise the {@code If-Match} header
     * ({@code 3}, {@code "3"} or {@code W/"3"}).
     *
     * @throws ValidationException 400 {@code VALIDATION_FAILED} when neither is present or the header is not a version
     */
    public static long requestedVersion(Long bodyVersion, String ifMatchHeader) {
        if (bodyVersion != null) {
            return bodyVersion;
        }
        if (ifMatchHeader == null || ifMatchHeader.isBlank()) {
            throw invalidVersion(ErrorCodes.FIELD_REQUIRED);
        }
        Matcher matcher = ENTITY_TAG.matcher(ifMatchHeader.strip());
        if (!matcher.matches()) {
            throw invalidVersion(ErrorCodes.FIELD_INVALID);
        }
        return Long.parseLong(matcher.group(1));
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
