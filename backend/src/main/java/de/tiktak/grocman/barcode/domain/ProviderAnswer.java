package de.tiktak.grocman.barcode.domain;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The outcome of a request and, for "test with barcode" (W23.3), what the service literally sent and what was read from
 * it.
 *
 * @param raw {@code null} when there was no answer
 * @param values the texts found per field, also when they do not make a product
 */
public record ProviderAnswer(LookupOutcome outcome, @Nullable RawAnswer raw, Map<LookupField, String> values) {

    public ProviderAnswer {
        values = Map.copyOf(values);
    }

    /** The answer of a built-in service: its values are those of the product. */
    static ProviderAnswer of(LookupOutcome outcome, @Nullable RawAnswer raw) {
        return new ProviderAnswer(outcome, raw,
                outcome instanceof LookupOutcome.Found found ? found.product().values() : Map.of());
    }

    static ProviderAnswer failed(LookupFailure reason) {
        return of(new LookupOutcome.Failed(reason), null);
    }
}
