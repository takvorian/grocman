package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One row of an imported CSV file (W06.5).
 *
 * @param number its row in a spreadsheet, the header being 1
 * @param action {@code null} when the row names no product for certain, see {@code violations}
 * @param id {@code null} for a product that is not saved yet
 * @param name after the import
 * @param violations on names of columns; empty unless the import only looked
 * @param warnings implausible nutrition values after the import (FM-NU-4), which refuse nothing
 */
public record ImportedProduct(int number, @Nullable ProductImportAction action, @Nullable Long id, String name,
        List<Change> changes, List<FieldViolation> violations, Set<NutritionWarning> warnings) {

    /** The same, once the product is saved. */
    ImportedProduct withId(long savedId) {
        return new ImportedProduct(number, action, savedId, name, changes, violations, warnings);
    }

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
