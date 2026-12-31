package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A barcode as stored, in the form it is entered in.
 *
 * @param key {@link BarcodeCodes#key}: equal for barcodes that are the same
 */
public record StoredBarcode(long id, long version, long productId, String key, BarcodeDraft draft) {

    /** For the query that reads many of them. */
    public StoredBarcode(Long id, Long version, Long productId, String key, String barcode,
            @Nullable BigDecimal amount, @Nullable Long unitId, @Nullable Long storeId,
            @Nullable BigDecimal lastPrice, @Nullable String note) {
        this(id, version, productId, key, new BarcodeDraft(barcode, amount, unitId, storeId, lastPrice, note));
    }

    /** Whether saving {@code other} would change nothing; the last price does not count. */
    public boolean says(BarcodeDraft other) {
        return draft.barcode().equals(BarcodeCodes.stored(other.barcode()))
                && isSame(draft.amount(), other.amount())
                && Objects.equals(draft.unitId(), other.unitId())
                && Objects.equals(draft.storeId(), other.storeId())
                && Objects.equals(draft.note(), OrderedRecord.optionalText(other.note()));
    }

    private static boolean isSame(@Nullable BigDecimal one, @Nullable BigDecimal other) {
        return one == null || other == null ? one == other : one.compareTo(other) == 0;
    }
}
