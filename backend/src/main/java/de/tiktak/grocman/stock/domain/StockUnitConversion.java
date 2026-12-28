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
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The open entries of a product in its new stock unit (FM-U-6). Every amount is converted exactly and rounded once,
 * with the package of the barcode the entry was bought with; its value stays, so the price per unit follows from it
 * ({@link EntryPrice#ofResult}). One entry that cannot be converted refuses the change: none is closed or guessed.
 * Used-up entries and all bookings stay as they are, in the unit of their time, but the way into the new unit must
 * exist for them all the same, judged like that of the open ones.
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

    /**
     * What must convert.
     *
     * @param entry {@code null}: used up, only the conversion must exist
     */
    private record Part(StockUnitChange change, @Nullable Long barcodeId, @Nullable StockEntry entry) {

        private ConversionQuery query() {
            return new ConversionQuery(entry == null ? BigDecimal.ONE : entry.getContent().amount(),
                    change.product().getStockUnit().getId(), change.newUnit().getId());
        }
    }

    @Override
    public List<ConvertedStock> convert(List<StockUnitChange> changes) {
        Map<Long, StockUnitChange> byProduct = changes.stream()
                .collect(Collectors.toMap(change -> change.product().getId(), Function.identity()));
        List<Part> parts = new ArrayList<>();
        ledger.lock(entries.findOpenIds(byProduct.keySet())).forEach(entry -> parts.add(new Part(
                byProduct.get(entry.getProduct().getId()), entry.getProductBarcodeId(), entry)));
        entries.findClosedPackages(byProduct.keySet()).forEach(closed -> parts.add(new Part(
                byProduct.get(closed.productId()), closed.barcodeId(), null)));
        List<Resolution> resolutions = resolver.tryResolveEach(parts.stream().map(Part::query).toList(),
                parts.stream().map(part -> ConversionContexts.withBarcode(part.change().product(),
                        part.barcodeId())).toList());
        Map<Long, Restated> restated = byProduct.keySet().stream()
                .collect(Collectors.toMap(Function.identity(), _ -> new Restated()));
        for (int index = 0; index < parts.size(); index++) {
            Part part = parts.get(index);
            restated.get(part.change().product().getId()).add(part.entry(), resolutions.get(index));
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
