package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the product every row of a CSV file is about (W06.5), and the names all products have after the import.
 *
 * <p>The rows with an id come first. A row without one means the product that has its name, unless a row with an id
 * gives that product another name: the name is free then, and the row creates a product.
 */
final class ProductImportMatcher {

    private final ProductCellReader reader;
    private final NameDirectory stored;
    private final List<ProductImportRow> rows = new ArrayList<>();
    private final Map<Long, ProductImportRow> byProduct = new HashMap<>();

    /** @param stored the names of the products before the import */
    ProductImportMatcher(ProductCsv file, ProductCellReader reader, NameDirectory stored) {
        this.reader = reader;
        this.stored = stored;
        file.rows().forEach(row -> rows.add(new ProductImportRow(rows.size(), row)));
        rows.forEach(row -> row.readName(reader));
        rows.stream().filter(row -> row.keyColumn() == ProductColumn.ID).forEach(this::matchById);
        rows.stream().filter(row -> row.keyColumn() == ProductColumn.NAME).forEach(this::matchByName);
    }

    /** In the order of the file. */
    List<ProductImportRow> rows() {
        return rows;
    }

    /**
     * The products by the names they have once every row is applied; a new one has the id
     * {@link ProductImportRow#provisionalId}.
     */
    NameDirectory namesAfterImport() {
        Map<Long, String> changed = new HashMap<>();
        rows.forEach(row -> row.referenceId().ifPresent(id ->
                row.newName().ifPresent(name -> changed.put(id, name))));
        return stored.with(changed);
    }

    private void matchById(ProductImportRow row) {
        List<FieldViolation> invalid = new ArrayList<>();
        Optional<Long> id = reader.read(ProductColumn.ID, row.csv().cells().get(ProductColumn.ID), invalid)
                .map(cell -> (Long) cell.value());
        invalid.forEach(row::add);
        id.ifPresent(found -> {
            if (stored.contains(found)) {
                claim(row, found);
            } else {
                row.refuse(ProductColumn.ID, ErrorCodes.FIELD_UNKNOWN_ID);
            }
        });
    }

    private void matchByName(ProductImportRow row) {
        if (row.csv().isEmpty(ProductColumn.NAME)) {
            row.refuse(ProductColumn.NAME, ErrorCodes.FIELD_REQUIRED);
        }
        row.newName().ifPresent(name -> stored.findByName(name).filter(id -> !isRenamed(id))
                .ifPresentOrElse(id -> claim(row, id), row::creates));
    }

    /** Whether a row with an id gives the product another name; upper and lower case or accents make none. */
    private boolean isRenamed(long id) {
        return Optional.ofNullable(byProduct.get(id)).filter(row -> row.keyColumn() == ProductColumn.ID)
                .flatMap(ProductImportRow::newName).filter(name -> !stored.findByName(name).equals(Optional.of(id)))
                .isPresent();
    }

    /** A product can be in the file once. */
    private void claim(ProductImportRow row, long id) {
        if (byProduct.putIfAbsent(id, row) == null) {
            row.changes(id);
        } else {
            row.refuse(row.keyColumn(), ErrorCodes.FIELD_DUPLICATE);
        }
    }
}
