package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The answer to "what is this barcode, and which product shall it become?" (FM-P-5).
 *
 * @param code without white space, as it would be stored
 * @param product the existing product, with {@link LookupStatus#KNOWN} only
 * @param suggestion with {@link LookupStatus#FOUND} only
 * @param similarProducts existing products the barcode may belong to, the most similar first
 */
public record LookupView(String code, LookupStatus status, @Nullable RecordRef product,
        @Nullable ProductSuggestion suggestion, List<RecordRef> similarProducts, List<LookupAttempt> attempts) {

    public LookupView {
        similarProducts = List.copyOf(similarProducts);
        attempts = List.copyOf(attempts);
    }

    static LookupView without(String code, LookupStatus status, @Nullable RecordRef product,
            List<LookupAttempt> attempts) {
        return new LookupView(code, status, product, null, List.of(), attempts);
    }
}
