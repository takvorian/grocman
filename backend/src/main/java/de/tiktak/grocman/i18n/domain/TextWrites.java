package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Writing entered texts (W25.1 save, W25.4 import). The checks before have ruled out every value the database could
 * reject, so a violated constraint means another user created the same missing text (unique key and language) or
 * deleted its language in the meantime: a concurrent modification, not a constraint violation.
 */
final class TextWrites {

    private TextWrites() {
    }

    /**
     * Saves and flushes {@code changed}.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a constraint is violated
     */
    static List<UiText> saveAllAndFlush(UiTextRepository texts, List<UiText> changed) {
        try {
            return texts.saveAllAndFlush(changed);
        } catch (DataIntegrityViolationException concurrentCreation) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
    }
}
