package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.validation.StorableTextValidator;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A price as observed (FM-PR-1): {@code packPrice} was paid or asked for {@code packAmount} of a unit. The price per
 * stock unit follows from it.
 *
 * <p>A draft that could not be stored is not built: no value is ever rounded or cut.
 *
 * @param date within the storable range ({@link TimePrecision})
 * @param storeId where, as far as known
 * @param packPrice in the currency of the installation, without deposit; a discount on the item is included; not
 *     negative, within {@code DECIMAL(12,4)}
 * @param packAmount greater than 0, within {@code DECIMAL(15,4)}
 * @param productBarcodeId the package, as far as known; its content counts for the conversion (FM-U-3)
 * @param discounted a special offer
 * @param note at most {@value ProductPrice#NOTE_MAX_LENGTH} characters, storable ({@link StorableTextValidator})
 */
public record PriceDraft(LocalDate date, @Nullable Long storeId, BigDecimal packPrice, BigDecimal packAmount,
        long packUnitId, @Nullable Long productBarcodeId, boolean discounted, @Nullable String note) {

    /** @throws IllegalArgumentException naming the component that breaks its rule */
    public PriceDraft {
        require(TimePrecision.isStorable(date), "date");
        require(packPrice.signum() >= 0 && ProductPrice.isStorablePrice(packPrice), "packPrice");
        require(packAmount.signum() > 0 && ProductPrice.isStorableAmount(packAmount), "packAmount");
        require(note == null || note.length() <= ProductPrice.NOTE_MAX_LENGTH
                && StorableTextValidator.isStorable(note), "note");
    }

    private static void require(boolean valid, String component) {
        if (!valid) {
            throw new IllegalArgumentException("A price cannot be stored with this " + component);
        }
    }
}
