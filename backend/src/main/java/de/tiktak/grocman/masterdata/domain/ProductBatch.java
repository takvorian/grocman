package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Several products changed or created together (FM-P-7, W06.4, W06.5): the rules of a single save
 * ({@link ProductRules}), judged by what all rows make of the products together. Two rows may therefore swap their
 * names, and a row may choose a parent that another row makes one. Runs in the transaction of the caller, which has
 * locked the products and the parents chosen ({@link ProductRules#lock}).
 */
@Component
class ProductBatch {

    private static final Set<String> CONFLICTS = Set.of(ErrorCodes.CONCURRENT_MODIFICATION,
            ErrorCodes.NAME_NOT_UNIQUE);

    private final ProductRepository products;
    private final ProductRules rules;
    private final ProductReferenceFinder references;
    private final ProductBarcodes barcodes;
    private final StockUnitChanges stockUnits;

    ProductBatch(ProductRepository products, ProductRules rules, ProductReferenceFinder references,
            ProductBarcodes barcodes, StockUnitChanges stockUnits) {
        this.products = products;
        this.rules = rules;
        this.references = references;
        this.barcodes = barcodes;
        this.stockUnits = stockUnits;
    }

    /**
     * One product of the batch.
     *
     * @param index position in the request, by which violations name the row
     * @param current the product being changed, {@code null} for a new one
     * @param newParent the index of the row that creates the parent; the draft then names none
     * @param named the amounts the request names for this product
     */
    record Row(int index, @Nullable Product current, ProductDraft draft, @Nullable Integer newParent,
            NamedAmounts named) {

        Row withDraft(ProductDraft newDraft) {
            return new Row(index, current, newDraft, newParent, named);
        }

        ProductRules.Subject subject() {
            return new ProductRules.Subject(draft, current);
        }

        private String nameKey() {
            return UniqueNames.comparisonKey(draft.name());
        }

        private boolean keepsName() {
            return current != null && current.getNormalizedName().equals(nameKey());
        }

        private boolean hasParent() {
            return newParent != null || draft.links().parentProductId() != null;
        }
    }

    /** A row whose rules were checked, with the records it names and what stores its stock (FM-U-6). */
    record Checked(Row row, ProductReferences references, Runnable stock) {
    }

    /** What is wrong with one field of one row. */
    record RowViolation(int row, FieldViolation violation) {

        /** @param rowsField the field of the request that holds the rows */
        FieldViolation in(String rowsField) {
            return new FieldViolation(rowsField + "[" + row + "]." + violation.field(), violation.code(),
                    violation.args());
        }
    }

    /**
     * Checks every row; the result can be saved only when nothing was added to {@code violations}. Its rows have the
     * amounts that follow another stock unit converted (FM-U-6).
     *
     * @param requested each product at most once
     */
    List<Checked> check(List<Row> requested, List<RowViolation> violations) {
        List<Row> rows = stockUnits.withConvertedAmounts(requested, violations);
        checkNames(rows, violations);
        ProductHierarchy hierarchy = new FinalHierarchy(rows);
        Map<Integer, Row> byIndex = rows.stream().collect(Collectors.toMap(Row::index, Function.identity()));
        List<ProductDraft> drafts = rows.stream().map(Row::draft).toList();
        references.preload(drafts);
        ProductRules.Shared shared = rules.shared(rows.stream().map(Row::subject).toList());
        List<Checked> checked = new ArrayList<>();
        for (Row row : rows) {
            List<FieldViolation> found = new ArrayList<>();
            checked.add(new Checked(row, rules.check(row.draft(), row.current(), hierarchy, shared, found),
                    shared.stockOf(row.current())));
            if (row.newParent() != null) {
                checkNewParent(row, byIndex.get(row.newParent()), hierarchy, found);
            }
            found.forEach(violation -> violations.add(new RowViolation(row.index(), violation)));
        }
        return checked;
    }

    /**
     * Saves the rows, their stock in a new stock unit (FM-U-6), and brings the conversions of the barcodes in line
     * (FM-P-4).
     *
     * @return the products in the order of the rows
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a name was taken or a record deleted since
     *     the check
     */
    List<Product> save(List<Checked> rows) {
        return ReferenceDeletions.translate(() -> UniqueViolations.translate(() -> store(rows),
                ProductService.NAME_CONSTRAINT, () -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION)),
                ProductService.REFERENCE_FOREIGN_KEYS);
    }

    /**
     * The answer to a batch that is not saved: 409 when nothing but conflicts was found (a version that is not the
     * current one, a name that is taken), else that of
     * {@link ProductRules#refusal}; every violation is named in all of them.
     */
    static RuntimeException refusal(List<FieldViolation> violations) {
        Set<String> codes = violations.stream().map(FieldViolation::code).collect(Collectors.toSet());
        if (!CONFLICTS.containsAll(codes)) {
            return ProductRules.refusal(violations);
        }
        return ConflictException.onFields(codes.contains(ErrorCodes.CONCURRENT_MODIFICATION)
                ? ErrorCodes.CONCURRENT_MODIFICATION : ErrorCodes.NAME_NOT_UNIQUE, violations);
    }

    /** Every name is valid and unique once all rows are saved. A row that keeps its name is not to blame. */
    private void checkNames(List<Row> rows, List<RowViolation> violations) {
        Map<String, List<Row>> byKey = new LinkedHashMap<>();
        for (Row row : rows) {
            List<FieldViolation> invalid = NamedRecords.nameViolations(row.draft().name());
            invalid.forEach(violation -> violations.add(new RowViolation(row.index(), violation)));
            if (invalid.isEmpty()) {
                byKey.computeIfAbsent(row.nameKey(), key -> new ArrayList<>()).add(row);
            }
        }
        Set<Long> own = ids(rows);
        Set<String> takenByOthers = byKey.isEmpty() ? Set.of() : products.findNameKeys(byKey.keySet()).stream()
                .filter(owner -> !own.contains(owner.id())).map(ProductNameKey::normalizedName)
                .collect(Collectors.toSet());
        byKey.forEach((key, sharing) -> {
            if (sharing.size() > 1 || takenByOthers.contains(key)) {
                sharing.stream().filter(row -> !row.keepsName()).forEach(row -> violations.add(new RowViolation(
                        row.index(), new FieldViolation(NamedRecords.NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE))));
            }
        });
    }

    /** FM-P-2 for a parent that the batch creates. */
    private static void checkNewParent(Row row, Row parent, ProductHierarchy hierarchy,
            List<FieldViolation> violations) {
        String code = null;
        if (parent == row) {
            code = ErrorCodes.FIELD_PARENT_IS_SELF;
        } else if (parent.hasParent()) {
            code = ErrorCodes.FIELD_PARENT_IS_CHILD;
        } else if (row.current() != null && hierarchy.hasChildren(row.current())) {
            code = ErrorCodes.FIELD_PRODUCT_HAS_CHILDREN;
        } else if (!parent.draft().active()) {
            code = ErrorCodes.FIELD_REFERENCE_INACTIVE;
        }
        if (code != null) {
            violations.add(new FieldViolation(ProductReferenceFinder.PARENT_FIELD, code));
        }
    }

    private List<Product> store(List<Checked> rows) {
        releaseNames(rows.stream().map(Checked::row).toList());
        Map<Integer, Product> saved = new HashMap<>();
        rows.stream().filter(row -> row.row().newParent() == null)
                .forEach(row -> saved.put(row.row().index(), store(row, row.references())));
        rows.stream().filter(row -> row.row().newParent() != null)
                .forEach(row -> saved.put(row.row().index(),
                        store(row, row.references().withParent(saved.get(row.row().newParent())))));
        products.flush();
        rows.forEach(row -> row.stock().run());
        List<Product> inOrder = rows.stream().map(row -> saved.get(row.row().index())).toList();
        barcodes.productsChanged(inOrder);
        return inOrder;
    }

    private Product store(Checked checked, ProductReferences found) {
        Row row = checked.row();
        if (row.current() == null) {
            return products.save(new Product(row.draft(), found));
        }
        row.current().change(row.draft(), found);
        return row.current();
    }

    /**
     * Lets go of every name that one row gives up and another one takes: the database checks the uniqueness with every
     * single statement. The version of such a product counts up twice.
     */
    private void releaseNames(List<Row> rows) {
        Set<String> claimed = rows.stream().filter(row -> !row.keepsName()).map(Row::nameKey)
                .collect(Collectors.toSet());
        List<Product> givingUp = rows.stream().filter(row -> row.current() != null && !row.keepsName())
                .map(Row::current).filter(product -> claimed.contains(product.getNormalizedName())).toList();
        if (!givingUp.isEmpty()) {
            givingUp.forEach(Product::releaseName);
            products.flush();
        }
    }

    private static Set<Long> ids(Collection<Row> rows) {
        return rows.stream().map(Row::current).filter(Objects::nonNull).map(Product::getId)
                .collect(Collectors.toSet());
    }

    /** The hierarchy once every row is saved (FM-P-2). */
    private final class FinalHierarchy implements ProductHierarchy {

        private final Map<Long, Row> changed = new HashMap<>();
        private final Set<Long> parents = new HashSet<>();

        FinalHierarchy(List<Row> rows) {
            for (Row row : rows) {
                if (row.current() != null) {
                    changed.put(row.current().getId(), row);
                }
                if (row.draft().links().parentProductId() != null) {
                    parents.add(row.draft().links().parentProductId());
                }
            }
            if (!changed.isEmpty()) {
                parents.addAll(products.findParentsOfOthers(Collections.unmodifiableSet(changed.keySet())));
            }
        }

        @Override
        public boolean isActive(Product product) {
            Row row = changed.get(product.getId());
            return row == null ? product.isActive() : row.draft().active();
        }

        @Override
        public boolean isChild(Product product) {
            Row row = changed.get(product.getId());
            return row == null ? product.getParentProduct() != null : row.hasParent();
        }

        @Override
        public boolean hasChildren(Product product) {
            return parents.contains(product.getId());
        }
    }
}
