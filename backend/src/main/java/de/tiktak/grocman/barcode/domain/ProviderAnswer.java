package de.tiktak.grocman.barcode.domain;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The outcome of a request and, for "test with barcode" (W23.3), what the service literally sent and what was read from
 * it.
 *
 * @param raw {@code null} when there was no answer
 * @param values the texts found per field, also when they do not make a product; without the secrets of the request
 * @param shown the product found, without the secrets of the request; {@code null} when there is none
 */
public record ProviderAnswer(LookupOutcome outcome, @Nullable RawAnswer raw, Map<LookupField, String> values,
        @Nullable ServiceProduct shown) {

    public ProviderAnswer {
        values = Map.copyOf(values);
    }

    /** The answer of a built-in service: its values are those of the product. */
    static ProviderAnswer of(LookupOutcome outcome, @Nullable RawAnswer raw) {
        return outcome instanceof LookupOutcome.Found found
                ? new ProviderAnswer(outcome, raw, found.product().values(), found.product())
                : new ProviderAnswer(outcome, raw, Map.of(), null);
    }

    static ProviderAnswer failed(LookupFailure reason) {
        return of(new LookupOutcome.Failed(reason), null);
    }
}
