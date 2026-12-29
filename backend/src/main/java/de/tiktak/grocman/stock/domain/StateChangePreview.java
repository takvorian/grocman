package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.TransitionDueMode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * State changes as they would be booked (FM-BK-15).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
public record StateChangePreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * What becomes of one entry.
     *
     * @param dueDays with {@code REPLACE} and {@code EARLIEST}
     * @param stateFrom {@code null}: fresh
     * @param taken how much of the entry changes its state
     * @param result what comes out, with its proposals
     * @param priceMissing the entry has no price, so neither the result nor the rest has one
     * @param rest what stays in the entry; {@code null}: it changes as a whole
     */
    public record Line(long stockEntryId, RecordRef product, RecordRef action, BigDecimal yieldFactor,
            TransitionDueMode dueMode, @Nullable Integer dueDays, @Nullable StateView stateFrom, StateView stateTo,
            StockAmount taken, boolean priceMissing, DivisionPreview.Part result,
            DivisionPreview.@Nullable Part rest) {
    }
}
