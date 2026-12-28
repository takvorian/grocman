package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price as observed (FM-PR-1) with the records it names, which have been checked: {@code price} for {@code amount} of
 * {@code unit}. What the components may hold is described at {@link PriceDraft}.
 *
 * @param product no dish (FM-PR-8)
 * @param barcode a barcode of {@code product}: its package counts for the conversion (FM-U-3)
 */
public record ObservedPrice(Product product, LocalDate date, @Nullable Store store, BigDecimal price,
        BigDecimal amount, Unit unit, @Nullable ProductBarcode barcode) {

    static ObservedPrice of(Product product, PriceDraft draft, PriceReferences references) {
        return new ObservedPrice(product, draft.date(), references.store(), draft.packPrice(), draft.packAmount(),
                references.packUnit(), references.barcode());
    }

    PriceDraft toDraft() {
        return new PriceDraft(date, store == null ? null : store.getId(), price, amount, unit.getId(),
                barcode == null ? null : barcode.getId(), false, null);
    }

    PriceReferences references() {
        return new PriceReferences(store, unit, barcode);
    }
}
