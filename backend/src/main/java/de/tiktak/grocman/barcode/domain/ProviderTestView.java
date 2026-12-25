package de.tiktak.grocman.barcode.domain;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The result of "test with barcode" (W23.3): what the service sent beside what GrocMan reads from it.
 *
 * @param raw {@code null} when there was no answer; without the secrets of the request
 * @param values the text found per field
 * @param suggestion what the wizard would get, only when found
 */
public record ProviderTestView(AttemptResult result, @Nullable LookupFailure failure, @Nullable RawAnswer raw,
        Map<LookupField, String> values, @Nullable ProductSuggestion suggestion) {

    public ProviderTestView {
        values = Map.copyOf(values);
    }
}
