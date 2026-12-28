package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ContainerTareFollower;
import de.tiktak.grocman.masterdata.domain.ContainerTareUse;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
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
    private final RecordReferences references;

    ContainerTares(StockEntryRepository entries, StockLedger ledger, StockEntryDetails details,
            RecordReferences references) {
        this.entries = entries;
        this.ledger = ledger;
        this.details = details;
        this.references = references;
    }

    @Override
    public ContainerTareUse count(long containerTypeId, BigDecimal tareWeight) {
        return entries.countTares(containerTypeId, tareWeight);
    }

    /**
     * The entries are looked up once their products are locked: nobody reaches an entry without its product, so what is
     * found then is all there is of these products, whatever was booked while this waited.
     */
    @Override
    public void follow(ContainerType type, BigDecimal newTareWeight) {
        Set<Long> products = entries.findProductIdsWithTare(type.getId(), type.getTareWeight());
        references.lockProducts(products);
        List<StockEntry> following = ledger.lock(
                entries.findOpenIdsWithTare(type.getId(), type.getTareWeight(), products));
        details.apply(following.stream().map(entry ->
                new StockEntryDetails.Changed(entry, entry.getNote(), type, newTareWeight)).toList());
    }
}
