package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A correction as it would be booked (FM-BK-16).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
public record CorrectionPreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * One entry.
     *
     * @param stockEntryId {@code null}: a found entry
     * @param before {@code null}: a found entry
     * @param difference signed, in {@code unit}; {@code null} as long as a found entry has no amount
     * @param unit the stock unit
     * @param enteredDifference the difference in the unit the amount was entered in; {@code null} without an amount, or
     *     when the difference cannot be written in that unit
     * @param enteredUnit the unit of the amount entered; for a found entry without amount the one given or proposed
     * @param value what the difference is worth, signed like it; {@code null} without a price
     * @param notFreezable stock that was found is in a freezer the product is not meant for: the booking needs the
     *     confirmation (FM-BK-12)
     */
    public record Line(@Nullable Long stockEntryId, RecordRef product, @Nullable Content before, Content after,
            @Nullable BigDecimal difference, UnitSummary unit, @Nullable BigDecimal enteredDifference,
            @Nullable UnitSummary enteredUnit, @Nullable BigDecimal value, boolean notFreezable,
            List<CorrectionWarning> warnings) {
    }

    /**
     * The entry at one moment.
     *
     * @param amount {@code null} as long as a found entry has none
     * @param statuses for the present day ({@link StatusRules}); none once nothing is left
     * @param location {@code null}: none given for a found entry and none to propose, the booking needs one
     */
    public record Content(@Nullable StockAmount amount, @Nullable StateView state, @Nullable RecordRef location,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
            @Nullable BigDecimal pricePerUnit, @Nullable BigDecimal value, boolean opened,
            @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn, @Nullable RecordRef containerType,
            @Nullable BigDecimal tareWeight, List<StockStatus> statuses) {
    }
}
