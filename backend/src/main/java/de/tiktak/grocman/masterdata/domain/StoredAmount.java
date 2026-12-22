package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/** Amounts with exactly the decimal places of the column, as the database returns them. */
final class StoredAmount {

    private StoredAmount() {
    }

    static @Nullable BigDecimal of(@Nullable BigDecimal amount) {
        return amount == null ? null : amount.setScale(UnitConverter.AMOUNT_SCALE, RoundingMode.UNNECESSARY);
    }
}
