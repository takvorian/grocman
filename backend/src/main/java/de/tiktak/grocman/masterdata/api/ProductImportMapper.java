package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.error.ProblemResponseFactory;
import de.tiktak.grocman.masterdata.domain.ImportedProduct;
import de.tiktak.grocman.masterdata.domain.ProductImportAction;
import java.util.List;
import org.springframework.stereotype.Component;

/** Maps the result of a CSV import (W06.5); the messages are in the language of the request. */
@Component
public class ProductImportMapper {

    private final ProblemResponseFactory problems;

    public ProductImportMapper(ProblemResponseFactory problems) {
        this.problems = problems;
    }

    public ProductImportResponse toResponse(boolean dryRun, List<ImportedProduct> rows) {
        return new ProductImportResponse(dryRun, count(rows, ProductImportAction.CREATED),
                count(rows, ProductImportAction.CHANGED), count(rows, ProductImportAction.UNCHANGED),
                (int) rows.stream().filter(row -> !row.violations().isEmpty()).count(),
                rows.stream().map(this::toResponse).toList());
    }

    private static int count(List<ImportedProduct> rows, ProductImportAction action) {
        return (int) rows.stream().filter(row -> row.violations().isEmpty() && row.action() == action).count();
    }

    private ProductImportResponse.ImportRowResponse toResponse(ImportedProduct row) {
        return new ProductImportResponse.ImportRowResponse(row.number(), row.action(), row.id(), row.name(),
                row.changes().stream().map(change -> new ProductImportResponse.ImportChangeResponse(change.column(),
                        change.oldValue(), change.newValue())).toList(),
                problems.fieldErrors(row.violations()), ProductMapper.warnings(row.warnings()));
    }
}
