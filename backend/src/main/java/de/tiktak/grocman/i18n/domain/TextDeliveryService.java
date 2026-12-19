package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.LanguageCode;
import org.springframework.stereotype.Service;

/**
 * Texts for the clients (Q-I18N-3, Q-SEC-1): served from the resolver snapshot, never from the database.
 */
@Service
public class TextDeliveryService {

    /** Name of the scope parameter, for field errors. */
    public static final String SCOPE_FIELD = "scope";

    private final DatabaseMessageResolver resolver;

    TextDeliveryService(DatabaseMessageResolver resolver) {
        this.resolver = resolver;
    }

    /**
     * The texts of {@code scope} plus {@code common.} in the language {@code code}, each missing text filled with the
     * English one. Anonymous callers get only {@code <scope>.login.*} and {@code common.app.*}. A regional code is
     * served by its base language when the region itself is not active ({@code de-AT} → {@code de}).
     *
     * @param scope {@code web} or {@code android}
     * @throws ValidationException 400 on field {@code scope} ({@code INVALID}) for any other scope, {@code server}
     *     included
     * @throws NotFoundException 404 {@code LANGUAGE_NOT_FOUND} when neither the code nor its base language is active
     */
    public TextDelivery deliver(String code, String scope, boolean signedIn) {
        KeyScope keyScope = KeyScope.fromParameter(scope).filter(KeyScope::isClientScope)
                .orElseThrow(() -> new ValidationException(new FieldViolation(SCOPE_FIELD, ErrorCodes.FIELD_INVALID)));
        TextSnapshot snapshot = resolver.snapshot();
        String language = LanguageCode.canonical(code).flatMap(snapshot::servingLanguage)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.LANGUAGE_NOT_FOUND));
        return snapshot.delivery(language, keyScope.deliveredPrefixes(signedIn));
    }
}
