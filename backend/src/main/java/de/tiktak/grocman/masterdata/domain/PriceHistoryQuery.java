package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * What a price history shows (FM-PR-6).
 *
 * @param from first day; {@code null} together with {@code to}: the default period ({@link PriceSettings})
 * @param to last day; {@code null}: no end
 * @param storeId only prices of this store; {@code null}: all, also those without store
 * @param unit id or abbreviation of the unit the prices are shown for; {@code null}: the stock unit
 */
public record PriceHistoryQuery(@Nullable LocalDate from, @Nullable LocalDate to, @Nullable Long storeId,
        @Nullable String unit) {
}
