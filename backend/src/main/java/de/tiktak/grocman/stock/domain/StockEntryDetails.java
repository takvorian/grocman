package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferenceDeletions;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Note, container type and tare: the only properties of a stock entry that change without a booking (FM-S-2). */
@Service
public class StockEntryDetails {

    private static final String CONTAINER_TYPE_FIELD = "containerTypeId";
    private static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_stock_entry_container_type");

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final RecordReferences references;
    private final StockViews views;

    StockEntryDetails(StockLedger ledger, StockEntryRepository entries, RecordReferences references,
            StockViews views) {
        this.ledger = ledger;
        this.entries = entries;
        this.references = references;
        this.views = views;
    }

    /**
     * @throws NotFoundException 404 when there is no such entry
     * @throws ValidationException 400 {@code UNKNOWN_ID}, {@code REFERENCE_INACTIVE} on {@code containerTypeId}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, also when a
     *     booking changed the entry meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockEntryView change(long id, long version, StockEntryChanges changes) {
        // Locked like a booking: an update writes the barcode of the entry, too, which may be deleted at this moment.
        StockEntry entry = ledger.lock(List.of(id)).stream().findFirst()
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        OptimisticLocking.verify(version, entry);
        List<FieldViolation> violations = new ArrayList<>();
        Changed changed = plan("", entry, changes, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        apply(List.of(changed));
        return views.entries(List.of(entry)).getFirst();
    }

    /** What an entry has once {@link #apply} has been called. */
    record Changed(StockEntry entry, @Nullable String note, @Nullable ContainerType containerType,
            @Nullable BigDecimal tareWeight) {
    }

    /**
     * Works out the changes of an entry and changes nothing.
     *
     * @param path what stands before the names of its fields, e.g. {@code entries[2].}
     * @param violations {@code UNKNOWN_ID}, {@code REFERENCE_INACTIVE} on {@code containerTypeId} are added
     */
    Changed plan(String path, StockEntry entry, StockEntryChanges changes, List<FieldViolation> violations) {
        ContainerType current = entry.getContent().containerType();
        ContainerType type = current;
        BigDecimal tareWeight = entry.getContent().tareWeight();
        if (changes.containerTypeId().isPresent()) {
            type = references.containerType(path + CONTAINER_TYPE_FIELD, changes.containerTypeId().value(), current,
                    violations);
            tareWeight = type == null || type.equals(current) ? tareWeight : type.getTareWeight();
        }
        return new Changed(entry, changes.note().orElse(entry.getNote()), type,
                changes.tareWeight().orElse(tareWeight));
    }

    /** Makes and flushes the changes of entries locked with {@link StockLedger#lock}. */
    @Transactional(propagation = Propagation.MANDATORY)
    void apply(List<Changed> changes) {
        changes.forEach(change -> change.entry().changeDetails(change.note(), change.containerType(),
                change.tareWeight()));
        ReferenceDeletions.translate(() -> entries.saveAllAndFlush(changes.stream().map(Changed::entry).toList()),
                REFERENCE_FOREIGN_KEYS);
    }
}
