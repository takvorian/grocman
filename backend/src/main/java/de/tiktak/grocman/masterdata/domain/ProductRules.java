package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
    private final RecordUses uses;

    ProductRules(ProductRepository products, ProductReferenceFinder references, RecordUses uses) {
        this.uses = uses;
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
     * @return the records the draft names, only usable when nothing was added
     */
    ProductReferences check(ProductDraft draft, @Nullable Product current, List<FieldViolation> violations) {
        return check(draft, current, stored, shared(List.of(new Subject(draft, current))), violations);
    }

    /** Likewise, for a product changed together with others. */
    ProductReferences check(ProductDraft draft, @Nullable Product current, ProductHierarchy hierarchy,
            Shared shared, List<FieldViolation> violations) {
        if (current != null && shared.booked().contains(current.getId())) { // FM-U-6
            violations.add(new FieldViolation(ProductReferenceFinder.STOCK_UNIT_FIELD, ErrorCodes.STOCK_UNIT_IN_USE));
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

        private boolean changesStockUnit() {
            return current != null && draft.links().stockUnitId() != null
                    && !draft.links().stockUnitId().equals(current.getStockUnit().getId());
        }
    }

    /**
     * What the rules of several products need, read once for all of them.
     *
     * @param booked the ids of the products that get another stock unit although stock or bookings are counted in the
     *     present one
     */
    record Shared(ProductReferenceFinder.Shared references, Set<Long> booked) {
    }

    /** Reads it; the products are locked, so no booking comes between this and the change. */
    Shared shared(List<Subject> subjects) {
        List<Long> changed = subjects.stream().filter(Subject::changesStockUnit)
                .map(subject -> subject.current().getId()).toList();
        Set<Long> booked = uses.count(RecordKind.PRODUCT, changed).entrySet().stream()
                .filter(counted -> counted.getValue().of(RecordUse.PRODUCT_STOCK_ENTRIES)
                        + counted.getValue().of(RecordUse.PRODUCT_BOOKINGS) > 0)
                .map(Map.Entry::getKey).collect(Collectors.toSet());
        return new Shared(references.shared(subjects.stream().map(Subject::draft).toList()), booked);
    }

    /** The answer to products that are not saved: 422 when only the stock unit is refused (FM-U-6), else 400. */
    static RuntimeException refusal(List<FieldViolation> violations) {
        return violations.stream().allMatch(violation -> violation.code().equals(ErrorCodes.STOCK_UNIT_IN_USE))
                ? BusinessRuleException.onFields(ErrorCodes.STOCK_UNIT_IN_USE, violations)
                : new ValidationException(violations);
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
