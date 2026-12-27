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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
        ContainerType current = entry.getContent().containerType();
        ContainerType type = current;
        BigDecimal tareWeight = entry.getContent().tareWeight();
        if (changes.containerTypeId().isPresent()) {
            type = containerType(changes.containerTypeId().value(), current);
            tareWeight = type == null || type.equals(current) ? tareWeight : type.getTareWeight();
        }
        entry.changeDetails(changes.note().orElse(entry.getNote()), type, changes.tareWeight().orElse(tareWeight));
        ReferenceDeletions.translate(() -> entries.saveAndFlush(entry), REFERENCE_FOREIGN_KEYS);
        return views.entries(List.of(entry)).getFirst();
    }

    private ContainerType containerType(Long id, ContainerType current) {
        List<FieldViolation> violations = new ArrayList<>();
        ContainerType found = references.containerType(CONTAINER_TYPE_FIELD, id, current, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return found;
    }
}
