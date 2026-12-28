package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports products from a CSV file (W06.5) as one bulk change ({@link ProductBatch}), all or nothing, or only looks
 * what the import would do.
 *
 * <p>Which product a row is about: {@link ProductImportMatcher}. A parent is named as it is called after the import.
 * A column the file does not have leaves its field as it is; a new product gets the default. An empty cell clears the
 * field; where a value is required a new product gets the default and an existing one is refused.
 */
@Service
public class ProductImportService {

    /** Name of the rows in the violations of a refused import. */
    static final String ROWS_FIELD = "rows";

    private final ProductRules rules;
    private final ProductBatch batch;
    private final ProductNamesReader names;
    private final ProductDefaults defaults;
    private final ProductFieldLimits limits;
    private final NutritionCheck nutritionCheck;

    ProductImportService(ProductRules rules, ProductBatch batch, ProductNamesReader names, ProductDefaults defaults,
            ProductFieldLimits limits, NutritionCheck nutritionCheck) {
        this.rules = rules;
        this.batch = batch;
        this.names = names;
        this.defaults = defaults;
        this.limits = limits;
        this.nutritionCheck = nutritionCheck;
    }

    /**
     * Imports a file.
     *
     * @param dryRun {@code true}: saves nothing and reports the violations per row instead of refusing the file
     * @throws de.tiktak.grocman.common.error.ValidationException 400 on {@code file} for a file that cannot be read;
     *     unless {@code dryRun} also with every violation, on {@code rows[i].<column>}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 unless {@code dryRun}, when there are only
     *     conflicts, as for {@link ProductBulkService#change}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ImportedProduct> importFile(byte[] content, boolean dryRun) {
        ProductCsv file = ProductCsv.read(content);
        ProductNames before = names.read();
        NameDirectory stored = before.of(ProductColumn.CellType.PRODUCT);
        ProductImportMatcher matcher = new ProductImportMatcher(file,
                new ProductCellReader(before, limits, file.dialect()), stored);
        Map<Long, String> namesInFile = matcher.namesInFile();
        ProductNames after = before.withProducts(stored.with(namesInFile));
        List<ProductImportRow> rows = matcher.rows();
        ProductCellReader reader = new ProductCellReader(after, limits, file.dialect());
        rows.forEach(row -> row.readCells(reader));
        List<ProductBatch.Checked> checked = check(rows, batchRows(rows, namesInFile));
        Map<Integer, ImportedProduct> results = results(checked, rows, new ProductImportChanges(before, after));
        if (!dryRun) {
            refuseViolations(rows);
            save(checked, results);
        }
        return rows.stream().map(row -> results.getOrDefault(row.index(), unmatched(row))).toList();
    }

    /** Locks the products of the file and the parents it names, and applies the cells to them as they are now. */
    private List<ProductBatch.Row> batchRows(List<ProductImportRow> rows, Map<Long, String> namesInFile) {
        Set<Long> ids = rows.stream().flatMap(row -> Stream.of(row.productId().orElse(null), row.chosenParent()))
                .filter(Objects::nonNull).filter(id -> ProductImportRow.creatingRow(id).isEmpty())
                .collect(Collectors.toSet());
        Map<Long, Product> locked = rules.lock(ids).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, String> namesNow = namesNow(locked, namesInFile);
        rows.forEach(row -> row.requireParentStillMeant(namesNow));
        ProductDraft newProduct = defaults.newProduct();
        return rows.stream().flatMap(row -> batchRow(row, locked, newProduct).stream()).toList();
    }

    /** The names after the import as they follow from the locked products; one that was deleted meanwhile has none. */
    private static Map<Long, String> namesNow(Map<Long, Product> locked, Map<Long, String> namesInFile) {
        Map<Long, String> now = new HashMap<>(namesInFile);
        now.keySet().removeIf(id -> ProductImportRow.creatingRow(id).isEmpty() && !locked.containsKey(id));
        locked.forEach((id, product) -> now.putIfAbsent(id, product.getName()));
        return now;
    }

    /** Empty for a row that names no product for certain, or one that was deleted meanwhile. */
    private static Optional<ProductBatch.Row> batchRow(ProductImportRow row, Map<Long, Product> locked,
            ProductDraft newProduct) {
        if (row.createsProduct()) {
            return Optional.of(withCells(row, null, newProduct));
        }
        return row.productId().flatMap(id -> {
            Product current = locked.get(id);
            row.requireStillMeant(current);
            return Optional.ofNullable(current).map(product -> withCells(row, product, product.toDraft()));
        });
    }

    /** The draft with the values of the row in place of its own. */
    private static ProductBatch.Row withCells(ProductImportRow row, @Nullable Product current, ProductDraft draft) {
        ProductValues values = new ProductValues(draft);
        row.cells().forEach((column, cell) -> values.set(column, cell.value()));
        Integer newParent = Optional.ofNullable(row.chosenParent()).flatMap(ProductImportRow::creatingRow).orElse(null);
        if (newParent != null) {
            values.set(ProductColumn.PARENT_PRODUCT, null);
        }
        return new ProductBatch.Row(row.index(), current, values.toDraft(), newParent,
                new NamedAmounts(row.cells().containsKey(ProductColumn.QUICK_CONSUME_AMOUNT),
                        row.cells().containsKey(ProductColumn.MIN_STOCK_AMOUNT)));
    }

    private List<ProductBatch.Checked> check(List<ProductImportRow> rows, List<ProductBatch.Row> batchRows) {
        List<ProductBatch.RowViolation> found = new ArrayList<>();
        List<ProductBatch.Checked> checked = batch.check(batchRows, found);
        found.forEach(violation -> rows.get(violation.row()).add(violation.violation()));
        return checked;
    }

    /** What the import does with every product, by the index of its row. */
    private Map<Integer, ImportedProduct> results(List<ProductBatch.Checked> checked, List<ProductImportRow> rows,
            ProductImportChanges changes) {
        List<Set<NutritionWarning>> warnings = nutritionCheck.warnings(checked.stream()
                .map(NutritionCheck.Subject::of).toList());
        Map<Integer, ImportedProduct> results = new HashMap<>();
        for (int index = 0; index < checked.size(); index++) {
            ProductBatch.Row row = checked.get(index).row();
            List<ImportedProduct.Change> changed = changes.of(checked.get(index));
            ProductImportRow source = rows.get(row.index());
            results.put(row.index(), new ImportedProduct(source.csv().number(), action(row, changed),
                    source.productId().orElse(null), UniqueNames.displayName(row.draft().name()), changed,
                    source.violations(), warnings.get(index)));
        }
        return results;
    }

    private static ProductImportAction action(ProductBatch.Row row, List<ImportedProduct.Change> changes) {
        if (row.current() == null) {
            return ProductImportAction.CREATED;
        }
        return changes.isEmpty() ? ProductImportAction.UNCHANGED : ProductImportAction.CHANGED;
    }

    private static ImportedProduct unmatched(ProductImportRow row) {
        return new ImportedProduct(row.csv().number(), null, row.productId().orElse(null), row.nameAsWritten(),
                List.of(), row.violations(), Set.of());
    }

    private static void refuseViolations(List<ProductImportRow> rows) {
        List<FieldViolation> violations = rows.stream().flatMap(row -> row.violations().stream()
                .map(violation -> new ProductBatch.RowViolation(row.index(), violation).in(ROWS_FIELD))).toList();
        if (!violations.isEmpty()) {
            throw ProductBatch.refusal(violations);
        }
    }

    /** Saves what changes; the ids of new products go into the results. */
    private void save(List<ProductBatch.Checked> checked, Map<Integer, ImportedProduct> results) {
        List<ProductBatch.Checked> changed = checked.stream().filter(
                row -> results.get(row.row().index()).action() != ProductImportAction.UNCHANGED).toList();
        List<Product> saved = batch.save(changed);
        for (int index = 0; index < changed.size(); index++) {
            long id = saved.get(index).getId();
            results.computeIfPresent(changed.get(index).row().index(), (_, result) -> result.withId(id));
        }
    }
}
