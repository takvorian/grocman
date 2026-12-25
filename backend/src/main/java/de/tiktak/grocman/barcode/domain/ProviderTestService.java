package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Asks one service, active or not, and shows the raw answer beside its mapping (FM-BC-6, W23.3). Neither reads nor
 * fills the cache, but counts for the limits of the service. The only place that shows texts which may repeat the
 * secrets of the request, so it hides them (Q-SEC-9). Runs outside any transaction.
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
        return new ProviderTestView(attempt.result(), attempt.failure(), raw(answer), values(answer),
                suggestion(provider, answer));
    }

    private static @Nullable RawAnswer raw(ProviderAnswer answer) {
        return answer.raw() == null ? null : answer.raw().shown(answer.withoutSecrets());
    }

    private static Map<LookupField, String> values(ProviderAnswer answer) {
        Map<LookupField, String> values = new HashMap<>(answer.values());
        values.replaceAll((field, text) -> answer.withoutSecrets().apply(text));
        return values;
    }

    private @Nullable ProductSuggestion suggestion(ReadyProvider provider, ProviderAnswer answer) {
        return answer.outcome() instanceof Found found
                ? suggestions.suggestion(new Hit(provider, found.product().withTexts(answer.withoutSecrets()))) : null;
    }
}
