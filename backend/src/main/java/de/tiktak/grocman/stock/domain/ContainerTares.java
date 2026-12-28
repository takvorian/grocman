package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ContainerTareFollower;
import de.tiktak.grocman.masterdata.domain.ContainerTareUse;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A changed tare of a container type for the entries that have it (W08.4). Like every tare it changes without a
 * booking (FM-CT-2). An entry that is used up keeps the one it had.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class ContainerTares implements ContainerTareFollower {

    private final StockEntryRepository entries;
    private final StockLedger ledger;
    private final StockEntryDetails details;

    ContainerTares(StockEntryRepository entries, StockLedger ledger, StockEntryDetails details) {
        this.entries = entries;
        this.ledger = ledger;
        this.details = details;
    }

    @Override
    public ContainerTareUse count(long containerTypeId, BigDecimal tareWeight) {
        return entries.countTares(containerTypeId, tareWeight);
    }

    /** A booking that ended while this waited for its lock may have changed an entry, so each is judged again. */
    @Override
    public void follow(ContainerType type, BigDecimal newTareWeight) {
        List<StockEntry> locked = ledger.lock(entries.findOpenIdsWithTare(type.getId(), type.getTareWeight()));
        details.apply(locked.stream().filter(entry -> hasTareOf(type, entry)).map(entry ->
                new StockEntryDetails.Changed(entry, entry.getNote(), type, newTareWeight)).toList());
    }

    private static boolean hasTareOf(ContainerType type, StockEntry entry) {
        EntryContent content = entry.getContent();
        return !entry.isClosed() && type.equals(content.containerType()) && content.tareWeight() != null
                && content.tareWeight().compareTo(type.getTareWeight()) == 0;
    }
}
