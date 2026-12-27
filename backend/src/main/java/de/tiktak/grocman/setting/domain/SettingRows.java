package de.tiktak.grocman.setting.domain;

import de.tiktak.grocman.common.error.ConcurrencyFailures;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataAccessException;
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
     * Writes the changes now. Whatever a concurrent change makes of them is the same 409
     * {@code CONCURRENT_MODIFICATION}: a unique-key violation (another transaction created the same row since this one
     * looked), an optimistic lock failure (it changed the row), a deadlock or a lock timeout. The transaction is lost
     * then, so the exception must leave it.
     *
     * @param written the fields of the entries this change writes, all named in the 409: the database does not say
     *     which of them it was
     */
    static void flush(SettingRepository repository, List<FieldViolation> written) {
        write(repository, () -> { }, written);
    }

    /** {@link #flush(SettingRepository, List)} after {@code last}, a write that may meet a concurrent change too. */
    static void write(SettingRepository repository, Runnable last, List<FieldViolation> written) {
        try {
            last.run();
            repository.flush();
        } catch (DataAccessException failure) {
            if (isUniqueViolation(failure) || ConcurrencyFailures.classify(failure).isPresent()) {
                throw ConflictException.concurrentWrite(written, failure);
            }
            throw failure;
        }
    }

    private static boolean isUniqueViolation(DataAccessException failure) {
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
