package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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

    ProductRules(ProductRepository products, ProductReferenceFinder references) {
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
        return check(draft, current, stored, references.tags(draft.keyIds()), violations);
    }

    /** Likewise, for a product changed together with others. */
    ProductReferences check(ProductDraft draft, @Nullable Product current, ProductHierarchy hierarchy,
            Map<Long, KeyTag> tags, List<FieldViolation> violations) {
        SingleLineText.violation(ProductService.LABEL_TEXT_FIELD, draft.labelText(), Product.LABEL_TEXT_MAX_LENGTH)
                .ifPresent(violations::add);
        if (!draft.behaviour().stockTracked() && isPositive(draft)) { // FM-P-3
            violations.add(new FieldViolation(ProductService.MIN_STOCK_FIELD, ErrorCodes.FIELD_STOCK_NOT_TRACKED));
        }
        violations.addAll(draft.shelfLife().violations());
        ProductReferences found = references.find(draft, current, hierarchy, violations);
        references.checkKeys(draft.keyIds(), current, tags, violations);
        return found;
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
