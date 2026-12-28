package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes many products in one transaction, all or nothing (FM-P-7, W06.4), by the rules of a single save. The
 * products and the parents chosen are locked in the order of their ids, so that two bulk changes, or one and a single
 * save, run one after the other instead of into a deadlock.
 */
@Service
public class ProductBulkService {

    /** Most products of one request. */
    public static final int MAX_PRODUCTS = 500;
    /** Field of the request that holds the products. */
    public static final String PRODUCTS_FIELD = "products";
    static final String ID_FIELD = "id";
    static final String VERSION_FIELD = "version";

    private final ProductRules rules;
    private final ProductBatch batch;
    private final ProductViews views;

    ProductBulkService(ProductRules rules, ProductBatch batch, ProductViews views) {
        this.rules = rules;
        this.batch = batch;
        this.views = views;
    }

    /**
     * Changes the products.
     *
     * @return the products in the order of the changes, with their nutrition warnings (FM-NU-4)
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violation, on
     *     {@code products[i].<field>}: those of a single save, {@code UNKNOWN_ID} or {@code DUPLICATE} on {@code id},
     *     and the conflicts below
     * @throws de.tiktak.grocman.common.error.ConflictException 409 when there are only conflicts:
     *     {@code CONCURRENT_MODIFICATION} on {@code version}, {@code NAME_NOT_UNIQUE} on {@code name}; without fields
     *     when a record was deleted or a name taken since the check
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_UNIT_NOT_CONVERTIBLE},
     *     {@code STOCK_UNIT_OUT_OF_RANGE} or {@code PACKAGE_UNIT_REQUIRED} when only changes of stock units are refused
     *     (FM-U-6, {@link StockUnitChanges})
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ProductView> change(List<ProductChange> changes) {
        Map<Long, Product> locked = rules.lock(changes.stream()
                        .flatMap(change -> Stream.of(change.id(), change.newParentId())).filter(Objects::nonNull)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<ProductBatch.RowViolation> violations = new ArrayList<>();
        List<ProductBatch.Checked> checked = batch.check(rows(changes, locked, violations), violations);
        if (!violations.isEmpty()) {
            throw ProductBatch.refusal(violations.stream().map(violation -> violation.in(PRODUCTS_FIELD)).toList());
        }
        return views.viewsWithWarnings(batch.save(checked));
    }

    /** The rows that can be judged: every product found, once. A stale one is judged too, by its current state. */
    private static List<ProductBatch.Row> rows(List<ProductChange> changes, Map<Long, Product> locked,
            List<ProductBatch.RowViolation> violations) {
        List<ProductBatch.Row> rows = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int index = 0; index < changes.size(); index++) {
            ProductChange change = changes.get(index);
            Product product = locked.get(change.id());
            if (product == null) {
                violations.add(violation(index, ID_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
            } else if (!seen.add(change.id())) {
                violations.add(violation(index, ID_FIELD, ErrorCodes.FIELD_DUPLICATE));
            } else {
                if (product.getVersion() != change.version()) {
                    violations.add(violation(index, VERSION_FIELD, ErrorCodes.FIELD_CONCURRENT_MODIFICATION));
                }
                rows.add(new ProductBatch.Row(index, product, change.change().apply(product.toDraft()), null,
                        change.namedAmounts()));
            }
        }
        return rows;
    }

    private static ProductBatch.RowViolation violation(int index, String field, String code) {
        return new ProductBatch.RowViolation(index, new FieldViolation(field, code));
    }
}
