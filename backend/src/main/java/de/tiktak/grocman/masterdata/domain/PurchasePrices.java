package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The prices of purchases in the price history (FM-PR-2) and as the last prices of their barcodes (FM-P-4), in the
 * transaction of the booking. The caller has locked the products; the number of queries does not depend on the number
 * of prices.
 */
@Service
public class PurchasePrices {

    private final ProductPriceRepository prices;
    private final PriceConversions conversions;
    private final BarcodePrices barcodePrices;

    PurchasePrices(ProductPriceRepository prices, PriceConversions conversions, BarcodePrices barcodePrices) {
        this.prices = prices;
        this.conversions = conversions;
        this.barcodePrices = barcodePrices;
    }

    /**
     * Adds the entries of a purchase and updates the last prices of their barcodes. A price whose value per stock unit
     * is too small or too large to be stored cannot stand in the history (FM-PR-1) and gets no entry: what was bought
     * is in stock all the same.
     *
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code CONVERSION_NOT_FOUND}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} when a store or unit
     *     was deleted meanwhile
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long stockTransactionId, List<ObservedPrice> observed) {
        ReadCommitted.require("Recording the prices of a purchase (FM-PR-2)");
        List<ProductPrice> entries = prepare(observed).stream()
                .map(price -> ProductPrice.ofPurchase(stockTransactionId, price)).toList();
        if (!entries.isEmpty()) {
            barcodePrices.added(ReferenceDeletions.translate(() -> prices.saveAllAndFlush(entries),
                    ProductPriceService.REFERENCE_FOREIGN_KEYS));
        }
    }

    private List<PreparedPrice> prepare(List<ObservedPrice> observed) {
        if (observed.isEmpty()) {
            return List.of();
        }
        List<Optional<StockUnitPrice>> perStockUnit = conversions.perStockUnit(observed);
        List<Optional<BigDecimal>> ofPackages = barcodePrices.ofOnePackage(observed);
        List<PreparedPrice> prepared = new ArrayList<>();
        for (int index = 0; index < observed.size(); index++) {
            ObservedPrice price = observed.get(index);
            BigDecimal ofPackage = ofPackages.get(index).orElse(null);
            perStockUnit.get(index).ifPresent(content -> prepared.add(new PreparedPrice(price, content, ofPackage)));
        }
        return prepared;
    }

    /**
     * Deletes the entries of a purchase that is reversed (FM-BK-3), excluded ones too, and takes the last prices of
     * their barcodes back.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void withdraw(long stockTransactionId) {
        ReadCommitted.require("Withdrawing the prices of a purchase (FM-BK-3)");
        List<ProductPrice> withdrawn = prices.findByStockTransactionId(stockTransactionId);
        if (!withdrawn.isEmpty()) {
            prices.deleteAll(withdrawn);
            prices.flush();
            barcodePrices.removed(withdrawn);
        }
    }
}
