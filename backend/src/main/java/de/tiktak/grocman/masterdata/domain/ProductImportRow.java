package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * One row of a CSV file on its way through the import (W06.5): the product it is about
 * ({@link ProductImportMatcher}), its values, and what is wrong with it.
 */
final class ProductImportRow {

    private final int index;
    private final ProductCsv.Row csv;
    private final Map<ProductColumn, ProductCellReader.CellValue> cells = new EnumMap<>(ProductColumn.class);
    private final List<FieldViolation> violations = new ArrayList<>();
    private @Nullable String newName;
    private @Nullable Long productId;
    private boolean createsProduct;

    /** @param index position in the file, the first product being 0 */
    ProductImportRow(int index, ProductCsv.Row csv) {
        this.index = index;
        this.csv = csv;
    }

    int index() {
        return index;
    }

    ProductCsv.Row csv() {
        return csv;
    }

    /** The product the row changes; empty for a new one, or when the row names none for certain. */
    Optional<Long> productId() {
        return Optional.ofNullable(productId);
    }

    boolean createsProduct() {
        return createsProduct;
    }

    /**
     * The id by which other rows of the file refer to the product: its own, or for a new one a negative one; empty
     * when the row names no product for certain.
     */
    Optional<Long> referenceId() {
        return createsProduct ? Optional.of(provisionalId(index)) : productId();
    }

    /** Stands for the product that the row {@code index} creates. */
    static long provisionalId(int index) {
        return -1L - index;
    }

    /** The row that creates the product with this {@link #provisionalId}; empty for the id of a stored product. */
    static Optional<Integer> creatingRow(long referenceId) {
        return referenceId < 0 ? Optional.of(Math.toIntExact(-1L - referenceId)) : Optional.empty();
    }

    /** The name in the file, trimmed; empty when there is none, or an overlong one. */
    Optional<String> newName() {
        return Optional.ofNullable(newName);
    }

    void changes(long id) {
        productId = id;
    }

    void creates() {
        createsProduct = true;
    }

    /** Reads the name, which decides which product the row is about before the other cells can be read. */
    void readName(ProductCellReader reader) {
        if (!csv.isEmpty(ProductColumn.NAME)) {
            newName = reader.read(ProductColumn.NAME, csv.cells().get(ProductColumn.NAME), violations)
                    .map(cell -> (String) cell.value()).orElse(null);
        }
    }

    /** Reads every other cell. An empty one that a new product must have is no error: it takes the default. */
    void readCells(ProductCellReader reader) {
        csv.cells().forEach((column, cell) -> {
            List<FieldViolation> found = new ArrayList<>();
            if (column != ProductColumn.ID) {
                reader.read(column, cell, found).ifPresent(value -> cells.put(column, value));
            }
            boolean takesDefault = createsProduct && csv.isEmpty(column);
            if (!takesDefault) {
                found.forEach(this::add);
            }
        });
    }

    Map<ProductColumn, ProductCellReader.CellValue> cells() {
        return cells;
    }

    /** {@link #referenceId} of the parent the row chooses; {@code null} when it chooses none. */
    @Nullable Long chosenParent() {
        ProductCellReader.CellValue parent = cells.get(ProductColumn.PARENT_PRODUCT);
        return parent == null ? null : (Long) parent.value();
    }

    /** The column that says which product the row is about. */
    ProductColumn keyColumn() {
        return csv.isEmpty(ProductColumn.ID) ? ProductColumn.NAME : ProductColumn.ID;
    }

    void refuse(ProductColumn column, String code) {
        violations.add(new FieldViolation(column.field(), code));
    }

    /** Adds a violation, unless the column is wrong already: the other one would only be a consequence. */
    void add(FieldViolation violation) {
        ProductColumn column = ProductColumn.ofField(violation.field());
        if (violations.stream().noneMatch(known -> ProductColumn.ofField(known.field()) == column)) {
            violations.add(violation);
        }
    }

    /** What is wrong, on the names of the columns. */
    List<FieldViolation> violations() {
        return violations.stream().map(violation -> new FieldViolation(
                ProductColumn.ofField(violation.field()).header(), violation.code(), violation.args())).toList();
    }

    /**
     * Checks that the row still means the product it was matched with before the lock.
     *
     * @param current the product as it is now, {@code null} when it was deleted
     */
    void requireStillMeant(@Nullable Product current) {
        boolean meant = current != null && (keyColumn() == ProductColumn.ID || newName().map(UniqueNames::comparisonKey)
                .filter(current.getNormalizedName()::equals).isPresent());
        if (!meant) {
            refuse(keyColumn(), ErrorCodes.FIELD_CONCURRENT_MODIFICATION);
        }
    }

    /**
     * Checks that the row still means the parent it was read with before the lock.
     *
     * @param names the names after the import as they follow from the locked products, by {@link #referenceId}; a
     *     parent that was deleted has none
     */
    void requireParentStillMeant(Map<Long, String> names) {
        Long parent = chosenParent();
        if (parent == null) {
            return;
        }
        String name = names.get(parent);
        boolean meant = name != null && new NameDirectory(List.of(new NameDirectory.Entry(parent, name)))
                .find(csv.cells().get(ProductColumn.PARENT_PRODUCT)).contains(parent);
        if (!meant) {
            refuse(ProductColumn.PARENT_PRODUCT, ErrorCodes.FIELD_CONCURRENT_MODIFICATION);
        }
    }

    /** The name in the file, for a row that names no product: an overlong one is cut. */
    String nameAsWritten() {
        return UniqueNames.displayName(csv.cells().getOrDefault(ProductColumn.NAME, "")).codePoints()
                .limit(NamedRecord.NAME_MAX_LENGTH)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }
}
