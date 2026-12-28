package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * What an amount probably costs (FM-PR-5).
 *
 * @param date the day of the price it is calculated from; {@code null}: the last price of the barcode
 * @param store the store of that price, as far as known
 */
public record PriceProposal(BigDecimal price, @Nullable LocalDate date, @Nullable RecordRef store) {
}
