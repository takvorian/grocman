package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.BookingType;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A consumption or spoilage as requested (FM-BK-8, FM-BK-9).
 *
 * @param type {@link BookingType#CONSUME} or {@link BookingType#SPOIL}
 * @param referenceType what it belongs to, together with {@code referenceId}
 */
public record WithdrawalDraft(BookingType type, BookingHead head, @Nullable BookingReferenceType referenceType,
        @Nullable Long referenceId, List<Line> lines) {

    /**
     * An amount to take, either from the entry named or from the stock of a product.
     *
     * @param stateId only with a product: the state to take from; {@code null}: fresh stock (FM-ST-6)
     * @param productBarcodeId only with a product: the package that counts for the conversion; an entry has its own
     * @param unit id or abbreviation (API-C-9); without amount and unit the whole entry
     */
    public record Line(@Nullable Long stockEntryId, @Nullable Long productId, @Nullable Long stateId,
            @Nullable Long productBarcodeId, @Nullable BigDecimal amount, @Nullable String unit) {

        /** The whole of an entry. */
        boolean isWhole() {
            return stockEntryId != null && amount == null;
        }
    }
}
