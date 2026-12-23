package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * A record that was found by the checks and deleted by someone else before the record referring to it was saved: only
 * the foreign key notices. The answer asks for a retry, whose checks then name the field.
 */
public final class ReferenceDeletions {

    private ReferenceDeletions() {
    }

    /**
     * Runs {@code write}, which must flush.
     *
     * @param foreignKeys names of the foreign keys to the records the write refers to
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when one of them rejects the write
     */
    public static <T> T translate(Supplier<T> write, List<String> foreignKeys) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException rejected) {
            if (foreignKeys.stream().anyMatch(name -> UniqueViolations.isViolated(rejected, name))) {
                throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
            }
            throw rejected;
        }
    }
}
