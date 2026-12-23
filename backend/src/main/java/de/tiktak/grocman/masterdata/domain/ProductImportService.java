package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
 * <p>A row with an id changes that product, also its name; without one it changes the product with that name, or
 * creates one. A column the file does not have leaves its field as it is; a new product gets the default. An empty
 * cell clears the field; where a value is required a new product gets the default and an existing one is refused.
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

    ProductImportService(ProductRules rules, ProductBatch batch, ProductNamesReader names, ProductDefaults defaults,
            ProductFieldLimits limits) {
        this.rules = rules;
        this.batch = batch;
        this.names = names;
        this.defaults = defaults;
        this.limits = limits;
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
        ProductNames known = names.read();
        List<Entry> entries = entries(file, known);
        linkNewParents(entries);
        Map<Long, Product> locked = lock(entries);
        entries.forEach(entry -> prepare(entry, locked));
        List<ProductBatch.Checked> checked = check(entries);
        checked.forEach(row -> entries.get(row.row().index()).compare(row, known));
        if (dryRun) {
            return entries.stream().map(Entry::result).toList();
        }
        refuseViolations(entries);
        save(checked, entries);
        return entries.stream().map(Entry::result).toList();
    }

    /** One row of the file on its way through the import. */
    private static final class Entry {

        private final int index;
        private final ProductCsv.Row row;
        private final Map<ProductColumn, ProductCellReader.CellValue> cells = new HashMap<>();
        private final List<FieldViolation> violations = new ArrayList<>();
        private final List<ImportedProduct.Change> changes = new ArrayList<>();
        /** The product the row names; {@code null}: a new one. */
        private @Nullable Long id;
        private @Nullable Integer newParent;
        private ProductBatch.@Nullable Row batchRow;
        private @Nullable ProductImportAction action;

        Entry(int index, ProductCsv.Row row) {
            this.index = index;
            this.row = row;
        }

        /** The column that says which product the row is about. */
        private ProductColumn keyColumn() {
            return row.isEmpty(ProductColumn.ID) ? ProductColumn.NAME : ProductColumn.ID;
        }

        private void refuse(ProductColumn column, String code) {
            violations.add(new FieldViolation(column.field(), code));
        }

        private boolean isRefused(ProductColumn column) {
            return violations.stream().anyMatch(violation -> ProductColumn.ofField(violation.field()) == column);
        }

        private boolean isNew() {
            return id == null && !isRefused(ProductColumn.ID) && !isRefused(ProductColumn.NAME);
        }

        private String name() {
            return UniqueNames.displayName(row.cells().getOrDefault(ProductColumn.NAME, ""));
        }

        /** The other violation of a column that is wrong already would only be a consequence. */
        private void add(FieldViolation violation) {
            if (!isRefused(ProductColumn.ofField(violation.field()))) {
                violations.add(violation);
            }
        }

        /** What changes, by the text of the values, and with it what the import does. */
        private void compare(ProductBatch.Checked checked, ProductNames known) {
            Product current = checked.row().current();
            ProductValues before = current == null ? null : new ProductValues(current.toDraft());
            ProductValues after = effective(checked);
            for (ProductColumn column : ProductColumn.FIELDS) {
                String oldText = before == null ? null : known.text(column, before.get(column));
                String newText = column == ProductColumn.PARENT_PRODUCT && newParent != null
                        ? UniqueNames.displayName(row.cells().get(column)) : known.text(column, after.get(column));
                if (!Objects.equals(oldText, newText)) {
                    changes.add(new ImportedProduct.Change(column.header(), oldText, newText));
                }
            }
            if (current == null) {
                action = ProductImportAction.CREATED;
            } else {
                action = changes.isEmpty() ? ProductImportAction.UNCHANGED : ProductImportAction.CHANGED;
            }
        }

        /** The values as they will be stored: a nutrition table without reference gets the default one (FM-NU-2). */
        private static ProductValues effective(ProductBatch.Checked checked) {
            ProductValues values = new ProductValues(checked.row().draft());
            Unit refUnit = checked.references().nutritionRefUnit();
            if (checked.row().draft().nutrition() != null) {
                if (values.get(ProductColumn.NUTRITION_REF_AMOUNT) == null) {
                    values.set(ProductColumn.NUTRITION_REF_AMOUNT, ProductDefaults.NUTRITION_REF_AMOUNT);
                }
                values.set(ProductColumn.NUTRITION_REF_UNIT, refUnit == null ? null : refUnit.getId());
            }
            return values;
        }

        private ImportedProduct result() {
            String shown = batchRow == null ? name() : UniqueNames.displayName(batchRow.draft().name());
            return new ImportedProduct(row.number(), action, id, shown, List.copyOf(changes), violations.stream()
                    .map(violation -> new FieldViolation(ProductColumn.ofField(violation.field()).header(),
                            violation.code(), violation.args())).toList());
        }
    }

    /** Finds the product of every row and reads its cells. */
    private List<Entry> entries(ProductCsv file, ProductNames known) {
        ProductCellReader reader = new ProductCellReader(known, limits, file.dialect());
        NameDirectory products = known.of(ProductColumn.CellType.PRODUCT);
        Set<Long> seen = new HashSet<>();
        List<Entry> entries = new ArrayList<>();
        for (ProductCsv.Row row : file.rows()) {
            Entry entry = new Entry(entries.size(), row);
            entries.add(entry);
            identify(entry, reader, products);
            if (entry.id != null && !seen.add(entry.id)) {
                entry.refuse(entry.keyColumn(), ErrorCodes.FIELD_DUPLICATE);
                entry.id = null;
            }
            readCells(entry, reader);
        }
        return entries;
    }

    private static void identify(Entry entry, ProductCellReader reader, NameDirectory products) {
        if (!entry.row.isEmpty(ProductColumn.ID)) {
            reader.read(ProductColumn.ID, entry.row.cells().get(ProductColumn.ID), entry.violations)
                    .map(cell -> (Long) cell.value()).ifPresent(id -> {
                        if (products.contains(id)) {
                            entry.id = id;
                        } else {
                            entry.refuse(ProductColumn.ID, ErrorCodes.FIELD_UNKNOWN_ID);
                        }
                    });
        } else if (entry.row.isEmpty(ProductColumn.NAME)) {
            entry.refuse(ProductColumn.NAME, ErrorCodes.FIELD_REQUIRED);
        } else {
            entry.id = products.findByName(entry.name()).orElse(null);
        }
    }

    private static void readCells(Entry entry, ProductCellReader reader) {
        boolean isNew = entry.isNew();
        entry.row.cells().forEach((column, cell) -> {
            List<FieldViolation> found = new ArrayList<>();
            if (column != ProductColumn.ID) {
                reader.read(column, cell, found).ifPresent(value -> entry.cells.put(column, value));
            }
            boolean takesDefault = isNew && entry.row.isEmpty(column);
            if (!takesDefault) {
                found.forEach(entry::add);
            }
        });
    }

    /** A parent may be named as another row of the file will name it: a new product, or one that is renamed. */
    private static void linkNewParents(List<Entry> entries) {
        Map<String, Entry> byName = entries.stream()
                .filter(entry -> !entry.row.isEmpty(ProductColumn.NAME) && (entry.id != null || entry.isNew()))
                .collect(Collectors.toMap(entry -> UniqueNames.comparisonKey(entry.name()), Function.identity(),
                        (first, second) -> first));
        for (Entry entry : entries) {
            Entry parent = byName.get(UniqueNames.comparisonKey(
                    entry.row.cells().getOrDefault(ProductColumn.PARENT_PRODUCT, "")));
            boolean unknown = entry.violations.removeIf(violation -> parent != null
                    && violation.field().equals(ProductColumn.PARENT_PRODUCT.field())
                    && violation.code().equals(ErrorCodes.FIELD_NAME_UNKNOWN));
            if (unknown && parent.id == null) {
                entry.newParent = parent.index;
            }
            if (unknown) {
                entry.cells.put(ProductColumn.PARENT_PRODUCT, new ProductCellReader.CellValue(parent.id));
            }
        }
    }

    private Map<Long, Product> lock(List<Entry> entries) {
        Set<Long> ids = entries.stream().flatMap(entry -> Stream.of(entry.id, parentId(entry)))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return rules.lock(ids).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private static @Nullable Long parentId(Entry entry) {
        ProductCellReader.CellValue parent = entry.cells.get(ProductColumn.PARENT_PRODUCT);
        return parent == null ? null : (Long) parent.value();
    }

    /** Applies the cells to the product as it is now that it is locked, or to the defaults of a new one. */
    private void prepare(Entry entry, Map<Long, Product> locked) {
        Product current = entry.id == null ? null : locked.get(entry.id);
        if (entry.id != null && !isStillNamed(entry, current)) {
            entry.refuse(entry.keyColumn(), ErrorCodes.FIELD_CONCURRENT_MODIFICATION);
        }
        if (current == null && !entry.isNew()) {
            return;
        }
        ProductValues values = new ProductValues(current == null ? defaults.newProduct() : current.toDraft());
        entry.cells.forEach((column, cell) -> values.set(column, cell.value()));
        entry.batchRow = new ProductBatch.Row(entry.index, current, values.toDraft(), entry.newParent);
    }

    /** Whether the row still means the product it was matched with before the lock. */
    private static boolean isStillNamed(Entry entry, @Nullable Product current) {
        return current != null && (entry.keyColumn() == ProductColumn.ID
                || current.getNormalizedName().equals(UniqueNames.comparisonKey(entry.name())));
    }

    private List<ProductBatch.Checked> check(List<Entry> entries) {
        List<ProductBatch.RowViolation> found = new ArrayList<>();
        List<ProductBatch.Checked> checked = batch.check(entries.stream().map(entry -> entry.batchRow)
                .filter(Objects::nonNull).toList(), found);
        found.forEach(violation -> entries.get(violation.row()).add(violation.violation()));
        return checked;
    }

    private static void refuseViolations(List<Entry> entries) {
        List<FieldViolation> violations = entries.stream().flatMap(entry -> entry.result().violations().stream()
                .map(violation -> new ProductBatch.RowViolation(entry.index, violation).in(ROWS_FIELD))).toList();
        if (!violations.isEmpty()) {
            throw ProductBatch.refusal(violations);
        }
    }

    /** Saves what changes; the ids of new products go into the result. */
    private void save(List<ProductBatch.Checked> checked, List<Entry> entries) {
        List<ProductBatch.Checked> changed = checked.stream().filter(
                row -> entries.get(row.row().index()).action != ProductImportAction.UNCHANGED).toList();
        List<Product> saved = batch.save(changed);
        for (int index = 0; index < changed.size(); index++) {
            entries.get(changed.get(index).row().index()).id = saved.get(index).getId();
        }
    }
}
