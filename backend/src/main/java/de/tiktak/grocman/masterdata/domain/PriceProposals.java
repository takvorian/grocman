package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proposes prices for amounts that are bought (FM-BK-7, FM-PR-5). The first of these that is known wins:
 *
 * <ol>
 *   <li>the last price of the barcode at the store: packages of another size have another price per unit,</li>
 *   <li>the last price of the product at the store,</li>
 *   <li>for whole packages of a barcode, the last price of that package,</li>
 *   <li>the last price of the product at any store.</li>
 * </ol>
 *
 * Every price is calculated from what a package cost, never from a rounded price per unit. The number of queries does
 * not depend on the number of amounts.
 */
@Service
public class PriceProposals {

    private final PriceHistoryService histories;
    private final PriceConversions conversions;
    private final BarcodePrices barcodePrices;

    PriceProposals(PriceHistoryService histories, PriceConversions conversions, BarcodePrices barcodePrices) {
        this.histories = histories;
        this.conversions = conversions;
        this.barcodePrices = barcodePrices;
    }

    /** @return one per amount, in their order; empty without a price, and always for a dish (FM-PR-8) */
    @Transactional(readOnly = true)
    public List<Optional<PriceProposal>> propose(List<BoughtAmount> amounts) {
        if (amounts.isEmpty()) {
            return List.of();
        }
        Set<Long> products = amounts.stream().map(bought -> bought.product().getId()).collect(Collectors.toSet());
        Set<Long> stores = amounts.stream().map(BoughtAmount::store).filter(Objects::nonNull).map(Store::getId)
                .collect(Collectors.toSet());
        Map<StoreBarcode, LastPrice> barcodesAtStores = histories.lastPricesOfBarcodes(amounts.stream()
                .map(BoughtAmount::barcode).filter(Objects::nonNull).map(ProductBarcode::getId)
                .collect(Collectors.toSet()), stores);
        Map<StoreProduct, LastPrice> atStores = histories.lastPricesAtStores(products, stores);
        Map<Long, LastPrice> anywhere = histories.lastPrices(products, null);
        List<Optional<BigDecimal>> ofBarcodes = barcodePrices.ofWholePackages(amounts);
        List<Optional<BigDecimal>> inStockUnit = conversions.inStockUnit(amounts);
        List<Optional<PriceProposal>> proposals = new ArrayList<>();
        for (int index = 0; index < amounts.size(); index++) {
            BoughtAmount bought = amounts.get(index);
            BigDecimal amount = inStockUnit.get(index).orElse(null);
            Optional<PriceProposal> ofBarcode = ofBarcodes.get(index)
                    .map(price -> new PriceProposal(price, null, null));
            proposals.add(bought.product().getKind() == ProductKind.DISH ? Optional.empty()
                    : proposal(ofBarcodeAtStore(bought, barcodesAtStores), amount)
                            .or(() -> proposal(atStore(bought, atStores), amount)).or(() -> ofBarcode)
                            .or(() -> proposal(anywhere.get(bought.product().getId()), amount))
                            .filter(proposal -> ProductPrice.isStorablePrice(proposal.price())));
        }
        return proposals;
    }

    private static @Nullable LastPrice ofBarcodeAtStore(BoughtAmount bought, Map<StoreBarcode, LastPrice> atStores) {
        return bought.store() == null || bought.barcode() == null ? null
                : atStores.get(new StoreBarcode(bought.store().getId(), bought.barcode().getId()));
    }

    private static @Nullable LastPrice atStore(BoughtAmount bought, Map<StoreProduct, LastPrice> atStores) {
        return bought.store() == null ? null
                : atStores.get(new StoreProduct(bought.store().getId(), bought.product().getId()));
    }

    private static Optional<PriceProposal> proposal(@Nullable LastPrice last, @Nullable BigDecimal amount) {
        return last == null || amount == null ? Optional.empty()
                : Optional.of(new PriceProposal(last.priceOf(amount), last.date(), last.store()));
    }
}
