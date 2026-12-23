package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One row of an imported CSV file (W06.5).
 *
 * @param number its row in a spreadsheet, the header being 1
 * @param action {@code null} when the row names no product for certain, see {@code violations}
 * @param id {@code null} for a product that is not saved yet
 * @param name after the import
 * @param violations on names of columns; empty unless the import only looked
 */
public record ImportedProduct(int number, @Nullable ProductImportAction action, @Nullable Long id, String name,
        List<Change> changes, List<FieldViolation> violations) {

    /**
     * A changed field, as canonical text (decimals with a point, records by name).
     *
     * @param column its name in the file
     * @param oldValue {@code null}: none
     * @param newValue {@code null}: none
     */
    public record Change(String column, @Nullable String oldValue, @Nullable String newValue) {
    }
}
