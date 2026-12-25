package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.api.Patch;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.stream.Stream;

/** The changed properties of a price entry (FM-PR-3, FM-PR-4); what is absent stays. */
public record PriceChanges(Patch<LocalDate> date, Patch<Long> storeId, Patch<BigDecimal> packPrice,
        Patch<BigDecimal> packAmount, Patch<Long> packUnitId, Patch<Long> productBarcodeId, Patch<Boolean> discounted,
        Patch<String> note, Patch<Boolean> excluded) {

    /** Whether anything but the exclusion changes: only entries made by hand allow that. */
    boolean concernObservation() {
        return concernPrice() || Stream.of(date, storeId, discounted, note).anyMatch(Patch::isPresent);
    }

    /** Whether the price per stock unit has to be calculated anew. */
    boolean concernPrice() {
        return Stream.of(packPrice, packAmount, packUnitId, productBarcodeId).anyMatch(Patch::isPresent);
    }

    PriceDraft applyTo(PriceDraft draft) {
        return new PriceDraft(date.orElse(draft.date()), storeId.orElse(draft.storeId()),
                packPrice.orElse(draft.packPrice()), packAmount.orElse(draft.packAmount()),
                packUnitId.orElse(draft.packUnitId()), productBarcodeId.orElse(draft.productBarcodeId()),
                discounted.orElse(draft.discounted()), note.orElse(draft.note()));
    }
}
