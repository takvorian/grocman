package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.text.CsvFormat;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes products as CSV file (W06.5), which {@link ProductImportService} reads again. */
@Service
public class ProductExportService {

    private final ProductQuery query;
    private final ProductNamesReader names;

    ProductExportService(ProductQuery query, ProductNamesReader names) {
        this.query = query;
        this.names = names;
    }

    /**
     * The products of the filter, with every column.
     *
     * @throws BusinessRuleException 422 {@code EXPORT_TOO_LARGE} for more products than a file can have
     */
    @Transactional(readOnly = true)
    public byte[] export(ProductFilter filter, Sort sort, CsvFormat.Dialect dialect) {
        Page<Product> page = query.find(filter, PageRequest.of(0, ProductCsv.MAX_ROWS, sort));
        if (page.getTotalElements() > ProductCsv.MAX_ROWS) {
            throw new BusinessRuleException(ErrorCodes.EXPORT_TOO_LARGE, ProductCsv.MAX_ROWS);
        }
        ProductNames known = names.read();
        List<List<String>> lines = new ArrayList<>();
        lines.add(Arrays.stream(ProductColumn.values()).map(ProductColumn::header).toList());
        page.forEach(product -> lines.add(line(product, known, dialect)));
        return CsvFormat.write(dialect, lines);
    }

    private static List<String> line(Product product, ProductNames names, CsvFormat.Dialect dialect) {
        ProductValues values = new ProductValues(product.toDraft());
        values.set(ProductColumn.ID, product.getId());
        return Arrays.stream(ProductColumn.values())
                .map(column -> cell(names.text(column, values.get(column)), values.get(column), dialect)).toList();
    }

    /** Numbers are never neutralised: a spreadsheet shall read them as numbers. */
    private static String cell(@Nullable String text, @Nullable Object value, CsvFormat.Dialect dialect) {
        if (text == null) {
            return "";
        }
        return value instanceof BigDecimal ? text.replace('.', dialect.decimalMark()) : CsvFormat.neutralise(text);
    }
}
