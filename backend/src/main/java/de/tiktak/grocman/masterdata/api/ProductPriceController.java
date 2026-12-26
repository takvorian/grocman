package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.PriceHistoryQuery;
import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import de.tiktak.grocman.masterdata.domain.ProductPriceService;
import de.tiktak.grocman.masterdata.domain.ProductPriceView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The prices of a product (FM-PR, W04.9). Read with {@code MASTERDATA_READ}, changed and excluded with
 * {@code MASTERDATA_WRITE} (FM-PR-9). The version of the product does not change with its prices.
 */
@RestController
@RequestMapping(ProductPriceController.PATH)
@Tag(name = "prices")
public class ProductPriceController {

    static final String PATH = ProductController.PATH + "/{productId}/prices";
    private static final String RULES = "The price per stock unit is packPrice divided by packAmount converted into "
            + "the stock unit. 400 names every violated rule: DATE_IN_FUTURE on date, UNKNOWN_ID, UNIT_UNKNOWN, "
            + "REFERENCE_INACTIVE (an inactive record chosen anew), BARCODE_NOT_OF_PRODUCT on productBarcodeId; then "
            + "PRICE_OUT_OF_RANGE on packPrice (per stock unit too small or too large to be stored). 422 "
            + "CONVERSION_NOT_FOUND (packUnitId does not convert into the stock unit), DISH_HAS_NO_PRICES. 409 "
            + "CONCURRENT_MODIFICATION (also when the store or the unit was deleted meanwhile).";

    private final ProductPriceService prices;
    private final PriceHistoryService histories;
    private final ProductPriceMapper mapper;

    public ProductPriceController(ProductPriceService prices, PriceHistoryService histories,
            ProductPriceMapper mapper) {
        this.prices = prices;
        this.histories = histories;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getProductPriceHistory", summary = "The prices of a product with key figures",
            description = "Every entry of the period, not paged. Excluded entries are among them but do not count. "
                    + "Without from and to the setting shopping.priceHistoryPeriod counts back from today; with "
                    + "only one of them the other side is open (to = today: everything). A dish has no entries. 400 "
                    + "PERIOD_REVERSED on to, UNIT_UNKNOWN on unit; 422 CONVERSION_NOT_FOUND when the stock unit does "
                    + "not convert into unit.")
    public PriceHistoryResponse history(@PathVariable long productId,
            @Parameter(description = "First day, inclusive.")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate from,
            @Parameter(description = "Last day, inclusive.")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate to,
            @Parameter(description = "Only prices of this store.")
            @RequestParam(required = false) @Nullable Long storeId,
            @Parameter(description = "The unit the prices are shown for, e.g. the purchase unit: its id (digits only) "
                    + "or its abbreviation; absent: the stock unit. The stock unit has to convert into it with the "
                    + "conversions of the product or the global ones, or it is the package of a barcode whose content "
                    + "does: a purchase unit whose content is only known at a barcode is refused with 422 "
                    + "CONVERSION_NOT_FOUND, since packages of several sizes would be ambiguous. Per package means the "
                    + "package of the product, also for an entry with a barcode of another size; only where the "
                    + "product does not know its package, a price per package of a barcode stays as it is.")
            @RequestParam(required = false) @Nullable String unit) {
        return mapper.toResponse(histories.history(productId, new PriceHistoryQuery(from, to, storeId, unit)));
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getProductPrice", summary = "One price entry of a product",
            description = "422 DISH_HAS_NO_PRICES.")
    public ProductPriceResponse get(@PathVariable long productId, @PathVariable long id) {
        return mapper.toResponse(prices.get(productId, id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createProductPrice", summary = "Enter a price by hand (source MANUAL)",
            description = RULES)
    public ResponseEntity<ProductPriceResponse> create(@PathVariable long productId,
            @Valid @RequestBody ProductPriceCreateRequest request) {
        ProductPriceView created = prices.create(productId, mapper.toDraft(request));
        return ResponseEntity.created(URI.create(ProductController.PATH + "/" + productId + "/prices/"
                + created.id())).body(mapper.toResponse(created));
    }

    @PatchMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "patchProductPrice", summary = "Change a price entered by hand, or exclude any entry",
            description = "Absent = unchanged, null = cleared. excluded can be changed for every source; any other "
                    + "property only for MANUAL entries, otherwise 422 PRICE_NOT_MANUAL. Another packAmount, "
                    + "packUnitId or productBarcodeId converts the content of the package (stockAmount) anew, into the "
                    + "present stock unit; any other change, also of packPrice, keeps it and its unit. " + RULES)
    public ProductPriceResponse patch(@PathVariable long productId, @PathVariable long id,
            @Valid @RequestBody ProductPricePatchRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(prices.change(productId, id, version, mapper.toChanges(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteProductPrice", summary = "Delete a price entered by hand",
            description = "422 PRICE_NOT_MANUAL (exclude it instead), DISH_HAS_NO_PRICES; 409 "
                    + "CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long productId, @PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        prices.delete(productId, id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
