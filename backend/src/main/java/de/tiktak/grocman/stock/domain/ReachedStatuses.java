package de.tiktak.grocman.stock.domain;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The status of stock (FM-S-3) at one moment, only by number.
 *
 * @param productIds the products that were judged: what is not {@code reached} for one of them is not so
 */
public record ReachedStatuses(Set<Long> productIds, List<Reached> reached) {

    /** @param stockEntryId {@code null}: a status of the product ({@link StockStatus#isOfProduct}) */
    public record Reached(StockStatus status, long productId, @Nullable Long stockEntryId) {
    }

    static ReachedStatuses of(List<AssessedProduct> products) {
        return new ReachedStatuses(products.stream().map(product -> product.product().id())
                .collect(Collectors.toUnmodifiableSet()),
                products.stream().flatMap(product -> Stream.concat(ofProduct(product), ofEntries(product))).toList());
    }

    private static Stream<Reached> ofProduct(AssessedProduct product) {
        return product.statuses().stream().map(status -> new Reached(status, product.product().id(), null));
    }

    private static Stream<Reached> ofEntries(AssessedProduct product) {
        return product.entries().stream().flatMap(entry -> entry.statuses().stream()
                .map(status -> new Reached(status, product.product().id(), entry.entry().id())));
    }
}
