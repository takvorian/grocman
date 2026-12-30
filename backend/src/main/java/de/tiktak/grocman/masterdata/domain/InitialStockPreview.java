package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Initial stock as it would be booked, with its proposals (FM-P-6, FM-BK-7).
 *
 * @param key the key the booking would get: the one asked for, else the shipped "initial stock"; {@code null}: none
 * @param keyRequired the booking is refused without a key
 */
public record InitialStockPreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * A line; what is {@code null} has no proposal.
     *
     * @param stockAmount {@code null} without an amount
     * @param pricePerUnit of one stock unit, rounded for display
     * @param notFreezable it gets into a freezer although the product is not freezable
     */
    public record Line(@Nullable BigDecimal amount, @Nullable UnitSummary unit, @Nullable StockAmount stockAmount,
            @Nullable RecordRef location, @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom,
            @Nullable LocalDate purchasedOn, @Nullable BigDecimal price, @Nullable BigDecimal pricePerUnit,
            @Nullable RecordRef store, boolean opened, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight, @Nullable String note,
            boolean notFreezable) {
    }

    /**
     * An amount in the stock unit and, where it converts, in a second unit of the product (FM-U-8).
     *
     * @param secondAmount {@code null} exactly when {@code secondUnit} is
     */
    public record StockAmount(BigDecimal amount, UnitSummary unit, @Nullable BigDecimal secondAmount,
            @Nullable UnitSummary secondUnit) {
    }
}
