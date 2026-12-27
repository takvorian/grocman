package de.tiktak.grocman.stock.domain;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Every product and every entry in stock, as read together. */
final class HouseStock {

    private final List<StockedProduct> products;
    private final Map<Long, List<OpenEntry>> entries;
    private final Map<Long, List<StockedProduct>> children;

    HouseStock(List<StockedProduct> products, List<OpenEntry> entries) {
        this.products = products;
        this.entries = entries.stream().collect(Collectors.groupingBy(OpenEntry::productId));
        this.children = products.stream().filter(product -> product.parentProductId() != null)
                .collect(Collectors.groupingBy(StockedProduct::parentProductId));
    }

    List<StockedProduct> products() {
        return products;
    }

    List<OpenEntry> entriesOf(StockedProduct product) {
        return entries.getOrDefault(product.id(), List.of());
    }

    /** FM-P-2: one level. */
    List<StockedProduct> childrenOf(StockedProduct product) {
        return children.getOrDefault(product.id(), List.of());
    }

    /** Whether there is anything of the product or, as its stock counts for it (FM-P-2), of a child product. */
    boolean isInStock(StockedProduct product) {
        return entries.containsKey(product.id())
                || childrenOf(product).stream().anyMatch(child -> entries.containsKey(child.id()));
    }
}
