package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

/** Optimistic locking for rows of {@code setting} that may not exist yet (API-C-6, Q-NF-2). */
final class SettingRows {

    private SettingRows() {
    }

    /**
     * The client's version must match: {@code null} when it saw no row, else the row's version.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} otherwise
     */
    static void verifyVersion(@Nullable Setting row, @Nullable Long clientVersion) {
        if (!versionMatches(row, clientVersion)) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }

    /** Whether the client's version is the row's: {@code null} when it saw no row, else the row's version. */
    static boolean versionMatches(@Nullable Setting row, @Nullable Long clientVersion) {
        return row == null ? clientVersion == null : row.getVersion().equals(clientVersion);
    }

    /** {@link #flush(SettingRepository, List)} for a request about a single row: the 409 names no field. */
    static void flush(SettingRepository repository) {
        flush(repository, List.of());
    }

    /**
     * Writes the changes now. A unique-key violation means that another transaction created the same row
     * (key, owner) since this one looked: 409 {@code CONCURRENT_MODIFICATION} like any other concurrent change.
     *
     * @param firstWrites the fields of the rows this change creates, named in the 409; the database does not say
     *     which of them it was
     */
    static void flush(SettingRepository repository, List<FieldViolation> firstWrites) {
        try {
            repository.flush();
        } catch (DataIntegrityViolationException failure) {
            if (isUniqueViolation(failure)) {
                throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, firstWrites);
            }
            throw failure;
        }
    }

    private static boolean isUniqueViolation(DataIntegrityViolationException failure) {
        if (failure instanceof DuplicateKeyException) {
            return true;
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE;
            }
        }
        return false;
    }
}
