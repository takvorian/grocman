package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import org.springframework.stereotype.Service;

/**
 * Asks one service, active or not, and shows the raw answer beside its mapping (FM-BC-6, W23.3). Neither reads nor
 * fills the cache, but counts for the limits of the service. Runs outside any transaction.
 */
@Service
public class ProviderTestService {

    private static final String BARCODE_FIELD = "barcode";

    private final ProviderRegistry registry;
    private final ProviderCalls calls;
    private final SuggestionService suggestions;

    ProviderTestService(ProviderRegistry registry, ProviderCalls calls, SuggestionService suggestions) {
        this.registry = registry;
        this.calls = calls;
        this.suggestions = suggestions;
    }

    /**
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the service does not exist
     * @throws ValidationException 400 on {@code barcode} when it is none that is looked up (FM-BC-4)
     */
    public ProviderTestView test(long id, String barcode) {
        ScannedCode code = ScannedCode.of(BARCODE_FIELD, barcode);
        if (!code.articleNumber()) {
            throw new ValidationException(new FieldViolation(BARCODE_FIELD, ErrorCodes.FIELD_BARCODE_NOT_SEARCHABLE));
        }
        ReadyProvider provider = registry.get(id);
        ProviderAnswer answer = calls.ask(provider, code.text());
        LookupAttempt attempt = LookupAttempt.of(provider.name(), answer.outcome(), false);
        return new ProviderTestView(attempt.result(), attempt.failure(), answer.raw(), answer.values(),
                answer.outcome() instanceof LookupOutcome.Found found
                        ? suggestions.suggestion(new Hit(provider, found.product())) : null);
    }
}
