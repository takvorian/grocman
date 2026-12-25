package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.error.ProblemResponse;
import de.tiktak.grocman.masterdata.domain.ProductImportAction;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a CSV import did, or with {@code dryRun} would do (W06.5).
 *
 * @param dryRun {@code true}: nothing was saved
 * @param created number of rows with a new product; {@code changed} and {@code unchanged} likewise
 * @param refused number of rows with errors; as long as there is one, the file cannot be imported
 * @param rows every row of the file, in its order
 */
public record ProductImportResponse(Boolean dryRun, Integer created, Integer changed, Integer unchanged,
        Integer refused, List<ImportRowResponse> rows) {

    /**
     * One row of the file.
     *
     * @param row its number in a spreadsheet, the header being 1
     * @param action absent when the row names no product for certain; {@code errors} then says why
     * @param productId absent for a product that is not saved yet
     * @param name name of the product after the import; one too long to be a name is cut to 100 characters
     * @param changes the changed fields; for a new product every field that has a value
     * @param errors what is wrong; {@code field} is the name of the column
     * @param warnings implausible nutrition values of the product after the import (FM-NU-4), as in the response of a
     *     single product: they refuse nothing
     */
    public record ImportRowResponse(Integer row, @Nullable ProductImportAction action, @Nullable Long productId,
            String name, List<ImportChangeResponse> changes, List<ProblemResponse.FieldErrorResponse> errors,
            List<NutritionWarningResponse> warnings) {
    }

    /**
     * A changed field. The values are written as in an English file, whatever the language: decimals with a point,
     * records by name, enum values as in the API.
     *
     * @param column name of the column
     * @param oldValue absent: none
     * @param newValue absent: none
     */
    public record ImportChangeResponse(String column, @Nullable String oldValue, @Nullable String newValue) {
    }
}
