package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockTransaction;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/stock-transactions/{id}/reversal} (FM-BK-3).
 *
 * @param keyId the reason, a key of the key type of reversals (FM-BK-4)
 */
public record ReversalRequest(@Nullable Long keyId,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note) {
}
