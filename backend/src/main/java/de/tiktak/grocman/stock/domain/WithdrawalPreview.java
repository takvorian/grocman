package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A consumption or spoilage as it would be booked (FM-BK-8, FM-BK-9).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
public record WithdrawalPreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * A line and the entries it may take from.
     *
     * @param stockEntryId the entry the line names
     * @param state the state it takes from; {@code null}: fresh
     * @param requested in the stock unit; {@code null} as long as no amount is given
     * @param available what the line could take at most
     * @param availableAsEntered the same in {@code unit}, for display
     * @param missing {@code null}: the stock suffices
     * @param entries "use first" (FM-S-4), also those the line does not need
     */
    public record Line(RecordRef product, @Nullable Long stockEntryId, @Nullable StateView state,
            @Nullable BigDecimal amount, @Nullable UnitSummary unit, @Nullable StockAmount requested,
            StockAmount available, @Nullable BigDecimal availableAsEntered, @Nullable StockAmount missing,
            List<Take> entries) {
    }

    /**
     * What a line takes from an entry.
     *
     * @param entry as it is now
     * @param taken {@code null}: the line does not need it
     * @param value of {@code taken}
     * @param rest what stays in the entry after all lines
     */
    public record Take(StockEntryView entry, @Nullable StockAmount taken, @Nullable BigDecimal value,
            StockAmount rest) {
    }
}
