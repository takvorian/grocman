package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.ConvertedStock;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.StockUnitChange;
import de.tiktak.grocman.masterdata.domain.StockUnitFollower;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The open entries of a product in its new stock unit (FM-U-6). Every amount is converted exactly and rounded once,
 * with the package of the barcode the entry was bought with; its value stays, so the price per unit follows from it
 * ({@link EntryPrice#ofResult}). One entry that cannot be converted refuses the change: none is closed or guessed.
 * Used-up entries and all bookings stay as they are, in the unit of their time.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class StockUnitConversion implements StockUnitFollower {

    private final StockEntryRepository entries;
    private final StockLedger ledger;
    private final UnitConversionResolver resolver;

    StockUnitConversion(StockEntryRepository entries, StockLedger ledger, UnitConversionResolver resolver) {
        this.entries = entries;
        this.ledger = ledger;
        this.resolver = resolver;
    }

    /** @param entry {@code null}: nothing is in stock, and only the conversion must exist */
    private record Part(StockUnitChange change, @Nullable StockEntry entry) {

        private ConversionQuery query() {
            return new ConversionQuery(entry == null ? BigDecimal.ONE : entry.getContent().amount(),
                    change.product().getStockUnit().getId(), change.newUnit().getId());
        }
    }

    @Override
    public List<ConvertedStock> convert(List<StockUnitChange> changes) {
        Map<Long, List<StockEntry>> open = ledger.lock(entries.findOpenIds(changes.stream()
                        .map(change -> change.product().getId()).toList())).stream()
                .collect(Collectors.groupingBy(entry -> entry.getProduct().getId()));
        List<Part> parts = new ArrayList<>();
        for (StockUnitChange change : changes) {
            List<StockEntry> ofProduct = open.getOrDefault(change.product().getId(), List.of());
            ofProduct.forEach(entry -> parts.add(new Part(change, entry)));
            if (ofProduct.isEmpty()) {
                parts.add(new Part(change, null));
            }
        }
        List<Resolution> resolutions = resolver.tryResolveEach(parts.stream().map(Part::query).toList(),
                parts.stream().map(part -> ConversionContexts.withBarcode(part.change().product(),
                        part.entry() == null ? null : part.entry().getProductBarcodeId())).toList());
        Map<Long, Restated> restated = new HashMap<>();
        for (int index = 0; index < parts.size(); index++) {
            Part part = parts.get(index);
            restated.computeIfAbsent(part.change().product().getId(), _ -> new Restated())
                    .add(part.entry(), resolutions.get(index));
        }
        return changes.stream().map(change -> restated.get(change.product().getId()).toStock(ledger)).toList();
    }

    /** The entries of one product as they become. */
    private static final class Restated {

        private final List<StockLedger.Restatement> contents = new ArrayList<>();
        private boolean withoutPath;
        private boolean outOfRange;

        void add(@Nullable StockEntry entry, Resolution resolution) {
            switch (resolution) {
                case Resolution.NoPath _ -> withoutPath = true;
                case Resolution.OutOfRange _ -> outOfRange |= entry != null;
                case Resolution.Resolved resolved -> {
                    if (entry != null) {
                        add(entry, resolved.result().result());
                    }
                }
            }
        }

        private void add(StockEntry entry, BigDecimal amount) {
            EntryContent content = entry.getContent();
            BigDecimal price = EntryPrice.ofResult(content.pricePerUnit(), content.amount(), amount);
            if (EntryPrice.isStorable(price)) {
                contents.add(new StockLedger.Restatement(entry,
                        content.withAmount(amount).withPricePerUnit(price)));
            } else {
                outOfRange = true;
            }
        }

        ConvertedStock toStock(StockLedger ledger) {
            if (withoutPath) {
                return ConvertedStock.refused(ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE);
            }
            return outOfRange ? ConvertedStock.refused(ErrorCodes.STOCK_UNIT_OUT_OF_RANGE)
                    : new ConvertedStock(null, () -> ledger.restate(contents));
        }
    }
}
