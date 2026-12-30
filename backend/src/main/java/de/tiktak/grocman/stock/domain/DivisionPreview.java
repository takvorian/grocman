package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * An opening, a transfer or a split as it would be booked (FM-BK-10, FM-BK-11, FM-BK-13).
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
public record DivisionPreview(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired, List<Line> lines) {

    /**
     * What becomes of one entry.
     *
     * @param rest what stays in the entry; {@code null}: the only part is the whole entry
     */
    public record Line(long stockEntryId, RecordRef product, @Nullable StateView state, List<Part> parts,
            @Nullable Part rest) {
    }

    /**
     * A part with its proposals.
     *
     * @param newEntry it becomes an entry of its own; {@code false}: it is the entry itself
     * @param pricePerUnit of one stock unit, rounded for display; {@code null}: the entry has none
     * @param notFreezable the product is not meant for the freezer it gets into: the booking needs the confirmation
     */
    public record Part(boolean newEntry, StockAmount amount, @Nullable BigDecimal pricePerUnit,
            @Nullable BigDecimal value, RecordRef locationFrom, RecordRef location, @Nullable LocalDate dueDateOld,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFromOld, @Nullable LocalDate chillFrom,
            boolean opened, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Nullable RecordRef containerType, @Nullable BigDecimal tareWeight, boolean freezing, boolean thawing,
            boolean notFreezable) {
    }
}
