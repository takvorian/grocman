package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The last price of a product (FM-PR-5).
 *
 * @param priceId the entry it comes from
 * @param pricePerUnit per {@code unit}, the present stock unit of the product
 */
public record LastPrice(long priceId, LocalDate date, @Nullable RecordRef store, BigDecimal pricePerUnit,
        UnitSummary unit, boolean discounted) {
}
