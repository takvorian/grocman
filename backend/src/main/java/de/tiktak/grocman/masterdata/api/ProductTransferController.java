package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.CsvDownload;
import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.text.CsvFormat;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.domain.ProductExportService;
import de.tiktak.grocman.masterdata.domain.ProductImportService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Locale;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * CSV export and import of products (W06.5). Exported with {@code MASTERDATA_READ}, imported with
 * {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(ProductController.PATH)
@Tag(name = "products")
public class ProductTransferController {

    private static final String FILE_NAME = "products.csv";
    /** The format, in the contract: written here once, for both directions. */
    private static final String FORMAT = """
            CSV as spreadsheets read and write it: UTF-8 with byte-order mark, lines end with CRLF, cells with \
            separator, quote or line break are quoted and quotes doubled (RFC 4180). In languages with a decimal comma \
            (German) the separator is a semicolon, else (English) a comma with decimal point.

            The first line names the columns, the same in every language: id, name, description, kind, labelText, \
            active, productGroup, parentProduct, stockUnit, purchaseUnit, consumeUnit, defaultContainerType, \
            defaultLocation, consumeLocation, defaultStore, stockTracked, checkStockInRecipes, freezable, \
            openedCountsAsMissing, moveOnOpen, quickConsumeAmount, minStockAmount, tareWeight, dueType, neverExpires, \
            defaultDueDays, dueDaysAfterOpen, dueDaysAfterFreezing, dueDaysAfterThawing, chillMode, chillDays, keys, \
            nutritionRefAmount, nutritionRefUnit, energyKcal, fat, saturatedFat, carbohydrates, sugar, fibre, protein, \
            salt.

            Numbers have no digit groups. Truth values are true and false, enum values those of the API. Records are \
            named by their name, or as #<id> where the name is not unique. keys holds the tags separated by |, a | or \
            backslash within a name preceded by a backslash; a tag whose name occurs in several key types is written \
            <key type>: <tag>. A text that a spreadsheet would run as a formula (it starts with = + - @, tab or CR) is \
            preceded by an apostrophe.
            """;
    private static final String IMPORT_RULES = """
            The file has at most 2000 products (400 CSV_TOO_MANY_ROWS) and 10 MiB (413 PAYLOAD_TOO_LARGE). Separator \
            and decimal mark are recognised from the header line; the byte-order mark is optional; the order of the \
            columns and upper or lower case do not matter; an apostrophe before a formula is taken away; units may \
            also be named by their abbreviation, every record as #<id>; true and false also as 1 and 0, WAHR and \
            FALSCH.

            A row with id changes that product, also its name. A row without id changes the product with that name \
            (ignoring case and accents), or creates one. Leave out the column id for a file from another \
            installation. A column the file does not have leaves its field unchanged, a new product gets the default. \
            An empty cell clears the field; where a value is required, a new product gets the default and an existing \
            one is refused (NOT_NULL).

            Names count as they are after the import, with every row applied. parentProduct therefore names the \
            product that has this name after the import, be it that another row creates it or gives it the name; a \
            name that no product has then is refused (NAME_UNKNOWN), also the former name of a product that the file \
            renames. The answer shows the old parent by its name before the import and the new one by its name after \
            it: the same name twice is another product of that name. Rows with id are assigned first: when one of \
            them gives a product another name, a row without id that has the former name creates a new product.

            Longest texts, surrounding white space not counted: name 100 characters (NAME_TOO_LONG); description \
            2000, labelText 100, a name of a record 255, the cell keys 32767 (TEXT_TOO_LONG).

            All rows are one transaction with the rules of patchProducts. With dryRun=true nothing is saved and the \
            answer is always 200 for a readable file, with the changes, the errors and the nutrition warnings \
            (FM-NU-4) of every row; warnings refuse nothing. Otherwise a file with any error is refused: errors names \
            rows[i].<column>, i counting the products from 0, with the status 409 when there are only conflicts, 422 \
            when only changes of stock units are refused (PACKAGE_UNIT_REQUIRED, STOCK_UNIT_NOT_CONVERTIBLE, \
            STOCK_UNIT_OUT_OF_RANGE), else 400. A file that changes stockUnit converts the stock (updateProduct). \
            Without their columns minStockAmount and quickConsumeAmount are converted too, or refuse the row \
            (patchProducts); with them the values of the file count in the new unit as they are: an exported file in \
            which only stockUnit was changed from g to kg makes 1000 g into 1000 kg. Codes \
            besides those of patchProducts: CSV_NUMBER_FORMAT, VALUE_NOT_ALLOWED, INVALID, NAME_UNKNOWN, \
            NAME_AMBIGUOUS, TEXT_TOO_LONG; DUPLICATE on id or name for a product named twice. The import does not \
            notice that a product was changed since the file was exported: dryRun shows what would be overwritten.

            400 on file, also with dryRun: FILE_EMPTY, CSV_UNREADABLE (not UTF-8 or misplaced quotes), \
            CSV_COLUMN_UNKNOWN, CSV_COLUMN_TWICE, CSV_COLUMN_MISSING (neither id nor name), CSV_SURPLUS_CELL, \
            CSV_TOO_MANY_ROWS.
            """;

    private final ProductExportService exports;
    private final ProductImportService imports;
    private final ProductImportMapper mapper;

    public ProductTransferController(ProductExportService exports, ProductImportService imports,
            ProductImportMapper mapper) {
        this.exports = exports;
        this.imports = imports;
        this.mapper = mapper;
    }

    @GetMapping("/export")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "exportProducts", summary = "The filtered products as CSV file",
            description = "Filters and sort order are those of listProducts; page and size have no effect: all "
                    + "products found are exported, at most 2000 (422 EXPORT_TOO_LARGE). Accept-Language chooses the "
                    + "separator.\n\n" + FORMAT)
    @ApiResponse(responseCode = "200", content = @Content(
            mediaType = CsvDownload.MEDIA_TYPE, schema = @Schema(type = "string",
            description = "The file, see the description of the operation.")))
    @SortableFields({ProductController.NAME, "kind", "productGroup", "defaultLocation", "defaultStore",
        "stockTracked", "minStockAmount", "active", "id"})
    public ResponseEntity<byte[]> export(@ParameterObject PageQuery query,
            @ParameterObject @Valid ProductListFilter filter, @Parameter(hidden = true) Locale locale) {
        PageQuery sorted = SortDefaults.orDefault(new PageQuery(null, null, query.sort()), ProductController.NAME);
        byte[] file = exports.export(filter.toFilter(), Paging.toPageable(sorted).getSort(),
                CsvFormat.Dialect.of(locale));
        return CsvDownload.of(FILE_NAME, file);
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "importProducts", summary = "Import products from a CSV file (multipart part 'file'), all "
            + "or nothing, or preview what the import would do", description = FORMAT + "\n" + IMPORT_RULES)
    public ProductImportResponse importProducts(@RequestPart(FileService.FILE_FIELD) MultipartFile file,
            @Parameter(description = "true: save nothing and return the preview.")
            @RequestParam(defaultValue = "false") boolean dryRun) throws IOException {
        return mapper.toResponse(dryRun, imports.importFile(file.getBytes(), dryRun));
    }
}
