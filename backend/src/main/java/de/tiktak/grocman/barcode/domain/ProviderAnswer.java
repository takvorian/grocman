package de.tiktak.grocman.barcode.domain;

import java.util.Map;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * The outcome of a request and, for "test with barcode" (W23.3), what the service literally sent and what was read from
 * it.
 *
 * @param outcome holds no credentials
 * @param raw {@code null} when there was no answer; it may repeat the secrets of the request
 * @param values the texts found per field, also when they do not make a product; they may repeat the secrets too
 * @param withoutSecrets hides the secrets of the request in a text; only {@link ProviderTestService} shows such texts
 */
public record ProviderAnswer(LookupOutcome outcome, @Nullable RawAnswer raw, Map<LookupField, String> values,
        UnaryOperator<String> withoutSecrets) {

    public ProviderAnswer {
        values = Map.copyOf(values);
    }

    /** The answer of a built-in service without credentials: its values are those of the product. */
    static ProviderAnswer of(LookupOutcome outcome, @Nullable RawAnswer raw) {
        return new ProviderAnswer(outcome, raw,
                outcome instanceof LookupOutcome.Found found ? found.product().values() : Map.of(),
                UnaryOperator.identity());
    }

    static ProviderAnswer failed(LookupFailure reason) {
        return of(new LookupOutcome.Failed(reason), null);
    }

    /** Without the texts that may hold secrets (Q-SEC-9). */
    @Override
    public String toString() {
        return "ProviderAnswer[outcome=" + outcome + "]";
    }
}
