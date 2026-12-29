package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The lock and the rules every change of a product goes through, but the uniqueness of its name: shared by
 * {@link ProductService} (one product) and {@link ProductBatch} (several at once, FM-P-7).
 */
@Component
class ProductRules {

    private final ProductRepository products;
    private final ProductReferenceFinder references;
    private final ProductHierarchy stored;
    private final StockUnitChanges stockUnits;
    private final PackageContents packages;

    ProductRules(ProductRepository products, ProductReferenceFinder references, StockUnitChanges stockUnits,
            PackageContents packages) {
        this.packages = packages;
        this.stockUnits = stockUnits;
        this.products = products;
        this.references = references;
        this.stored = new StoredHierarchy(products);
    }

    /**
     * Locks the products in the order of their ids. It must come before anything else is read about them.
     *
     * @return those that exist, by ascending id
     * @throws IllegalStateException in a transaction that does not show what others committed meanwhile
     */
    List<Product> lock(Collection<Long> ids) {
        ReadCommitted.require("Changing a product (FM-P-2, FM-P-4)");
        return ids.isEmpty() ? List.of() : products.findLockedByIdIn(ids);
    }

    /**
     * Checks everything but the name of one product; every violated rule is added to {@code violations}.
     *
     * @param current the product being changed, {@code null} for a new one
     * @return only usable when nothing was added
     */
    Checked check(ProductDraft draft, @Nullable Product current, List<FieldViolation> violations) {
        Shared shared = shared(List.of(new Subject(draft, current)));
        return new Checked(check(draft, current, stored, shared, violations), shared.stockOf(current));
    }

    /**
     * What saving a product needs.
     *
     * @param references the records the draft names
     * @param stock stores the stock in the new stock unit once the product is saved (FM-U-6)
     */
    record Checked(ProductReferences references, Runnable stock) {
    }

    /** The records the draft of a product names that is changed together with others. */
    ProductReferences check(ProductDraft draft, @Nullable Product current, ProductHierarchy hierarchy,
            Shared shared, List<FieldViolation> violations) {
        if (current != null && shared.stockUnits().containsKey(current.getId())) { // FM-U-6
            violations.addAll(shared.stockUnits().get(current.getId()).violations());
        }
        if (current != null && shared.lostContents().containsKey(current.getId())) { // FM-P-4
            violations.add(shared.lostContents().get(current.getId()));
        }
        SingleLineText.violation(ProductService.LABEL_TEXT_FIELD, draft.labelText(), Product.LABEL_TEXT_MAX_LENGTH)
                .ifPresent(violations::add);
        if (!draft.behaviour().stockTracked() && isPositive(draft)) { // FM-P-3
            violations.add(new FieldViolation(ProductService.MIN_STOCK_FIELD, ErrorCodes.FIELD_STOCK_NOT_TRACKED));
        }
        violations.addAll(draft.shelfLife().violations());
        ProductReferences found = references.find(draft, current, hierarchy,
                shared.references().nutritionUnits(), violations);
        references.checkKeys(draft.keyIds(), current, shared.references().tags(), violations);
        return found;
    }

    /** @param current the product being changed, {@code null} for a new one */
    record Subject(ProductDraft draft, @Nullable Product current) {

        boolean changesStockUnit() {
            return current != null && draft.links().stockUnitId() != null
                    && !draft.links().stockUnitId().equals(current.getStockUnit().getId());
        }

        /** Another purchase unit, or none any more, while the stock unit stays. */
        boolean changesPurchaseUnitOnly() {
            return current != null && !changesStockUnit() && !Objects.equals(draft.links().purchaseUnitId(),
                    current.getPurchaseUnit() == null ? null : current.getPurchaseUnit().getId());
        }
    }

    /**
     * What the rules of several products need, read once for all of them.
     *
     * @param stockUnits what becomes of the products that get another stock unit, by their ids
     * @param lostContents what refuses those that would lose the contents of their packages, likewise
     */
    record Shared(ProductReferenceFinder.Shared references, Map<Long, StockUnitChanges.Outcome> stockUnits,
            Map<Long, FieldViolation> lostContents) {

        /** Stores the stock of a product in its new unit; nothing for one that keeps its unit or has no stock. */
        Runnable stockOf(@Nullable Product product) {
            StockUnitChanges.Outcome outcome = product == null ? null : stockUnits.get(product.getId());
            return outcome == null ? () -> { } : outcome.store();
        }
    }

    /** Reads it; the products are locked, so no booking comes between this and the change. */
    Shared shared(List<Subject> subjects) {
        return new Shared(references.shared(subjects.stream().map(Subject::draft).toList()),
                stockUnits.outcomes(subjects), packages.losses(subjects));
    }

    /** The answer to products that are not saved: 422 when only changes of units are refused, else 400. */
    static RuntimeException refusal(List<FieldViolation> violations) {
        return StockUnitChanges.refusal(violations).orElseGet(() -> new ValidationException(violations));
    }

    private static boolean isPositive(ProductDraft draft) {
        return draft.amounts().minStockAmount() != null && draft.amounts().minStockAmount().signum() > 0;
    }

    /** The products as they are stored. */
    private record StoredHierarchy(ProductRepository products) implements ProductHierarchy {

        @Override
        public boolean isActive(Product product) {
            return product.isActive();
        }

        @Override
        public boolean isChild(Product product) {
            return product.getParentProduct() != null;
        }

        @Override
        public boolean hasChildren(Product product) {
            return products.existsByParentProductId(product.getId());
        }
    }
}
