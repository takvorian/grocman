package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.PriceProposal;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A purchase as it would be booked (FM-BK-7).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
public record PurchasePreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * A line with its proposals.
     *
     * @param stockAmount in the stock unit; {@code null} as long as no amount is given
     * @param location {@code null}: none given and none to propose, the booking needs one
     * @param notFreezable the product is not meant for the freezer it goes into: the booking needs the confirmation
     * @param priceProposal for a line without a price (FM-PR-5); a booking does not take it by itself
     * @param proposedPricePerUnit what the proposal comes to for one stock unit, rounded for display
     */
    public record Line(RecordRef product, @Nullable Long productBarcodeId, @Nullable BigDecimal amount,
            @Nullable UnitSummary unit, @Nullable StockAmount stockAmount, @Nullable RecordRef location,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
            @Nullable BigDecimal price, @Nullable BigDecimal pricePerUnit, @Nullable RecordRef store, boolean opened,
            @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight, @Nullable String note,
            @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn, boolean notFreezable,
            @Nullable PriceProposal priceProposal, @Nullable BigDecimal proposedPricePerUnit) {
    }
}
