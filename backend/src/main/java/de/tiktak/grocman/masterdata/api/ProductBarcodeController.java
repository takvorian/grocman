package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.BarcodeView;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The barcodes of a product (FM-P-4, W04.4, W05.3). Read with {@code MASTERDATA_READ}, changed with
 * {@code MASTERDATA_WRITE}. The version of the product does not change with its barcodes.
 */
@RestController
@RequestMapping(ProductBarcodeController.PATH)
@Tag(name = "barcodes")
public class ProductBarcodeController {

    static final String PATH = ProductController.PATH + "/{productId}/barcodes";
    private static final String CONVERSION = "With a content the conversion 1 purchase unit = content is kept with the "
            + "barcode (scope BARCODE in /unit-conversions), if the purchase unit is of kind COUNT or PACKAGE. "
            + "Without a purchase unit the stock unit takes its place, but only one of kind PACKAGE (a can, not a "
            + "piece). A content in that same unit has no conversion. ";
    private static final String RULES = "400 names every violated rule: REQUIRED, BARCODE_INVALID, BARCODE_IS_LABEL "
            + "on barcode, CONTENT_INCOMPLETE on amount or unitId (one without the other), UNIT_UNKNOWN, UNKNOWN_ID, "
            + "REFERENCE_INACTIVE (an inactive record chosen anew). 409 BARCODE_NOT_UNIQUE on barcode, "
            + "CONCURRENT_MODIFICATION (also when the unit or the store was deleted meanwhile).";

    private final ProductBarcodeService barcodes;
    private final BarcodeMapper mapper;

    public ProductBarcodeController(ProductBarcodeService barcodes, BarcodeMapper mapper) {
        this.barcodes = barcodes;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listProductBarcodes", summary = "The barcodes of a product",
            description = "Without sort parameter in creation order. Barcodes without a value of the sort property "
                    + "come last.")
    @SortableFields({"barcode", "amount", "store", "lastPrice", "id"})
    public PageResponse<BarcodeResponse> list(@PathVariable long productId, @ParameterObject PageQuery query) {
        return PageResponse.of(barcodes.list(productId, Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getProductBarcode", summary = "One barcode of a product")
    public BarcodeResponse get(@PathVariable long productId, @PathVariable long id) {
        return mapper.toResponse(barcodes.get(productId, id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createProductBarcode", summary = "Add a barcode to a product",
            description = CONVERSION + RULES)
    public ResponseEntity<BarcodeResponse> create(@PathVariable long productId,
            @Valid @RequestBody BarcodeCreateRequest request) {
        BarcodeView created = barcodes.create(productId, mapper.toDraft(request));
        return ResponseEntity.created(URI.create(ProductController.PATH + "/" + productId + "/barcodes/"
                + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateProductBarcode", summary = "Replace every field of a barcode",
            description = "The barcode stays with its product. " + CONVERSION + RULES)
    public BarcodeResponse update(@PathVariable long productId, @PathVariable long id,
            @Valid @RequestBody BarcodeUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(barcodes.update(productId, id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteProductBarcode", summary = "Delete a barcode with its conversion",
            description = "409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long productId, @PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        barcodes.delete(productId, id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
