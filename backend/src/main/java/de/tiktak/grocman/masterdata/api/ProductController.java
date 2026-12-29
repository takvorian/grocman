package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.ClientHeader;
import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.domain.CreatedProduct;
import de.tiktak.grocman.masterdata.domain.ProductBulkService;
import de.tiktak.grocman.masterdata.domain.ProductPictureService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Products (FM-P, W03 to W06). Read with {@code MASTERDATA_READ} (as FM-PR-9 says), changed with
 * {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(ProductController.PATH)
@Tag(name = "products")
public class ProductController {

    static final String PATH = "/api/v1/products";
    static final String NAME = "name";
    /** FM-U-6. */
    private static final String STOCK_UNIT_RULE = "Another stockUnitId for a product with stock or bookings converts "
            + "its open stock entries in the same transaction, each with the package of its barcode: amounts are "
            + "rounded once to 4 places, and an entry keeps its value (shown with 4 places it can differ by one in the "
            + "last place). Used-up entries and bookings keep their unit, and a booking from before cannot be reversed "
            + "(REVERSAL_UNIT_CHANGED) unless the unit is changed back without a rounding. 422 "
            + "STOCK_UNIT_NOT_CONVERTIBLE on stockUnitId: there is no conversion from the present unit for an open "
            + "entry; without open entries, one way is enough for the used-up ones and the bookings: a conversion of "
            + "the product or that of the barcode of one used-up entry. Create a conversion of the product or, where "
            + "each barcode stands for one present stock unit, save that as the purchase unit first. 422 "
            + "STOCK_UNIT_OUT_OF_RANGE: an amount or price could not be stored in the new unit. "
            + "422 PACKAGE_UNIT_REQUIRED on purchaseUnitId, with or without stock: the barcodes would lose their "
            + "conversion '1 package = content'. The unit of the packages has to stay as the purchase unit; without "
            + "a purchase unit that is the present stock unit, so send it as purchaseUnitId. To replace the unit of "
            + "the packages, change the purchase unit first, then the stock unit. "
            + "422 PACKAGE_CONTENT_IN_USE on purchaseUnitId, while the stock unit stays: stock entries, bookings or "
            + "prices of a barcode are recorded in the unit of the packages, and with another purchase unit nothing "
            + "would say any more how much such a package holds. Keep the unit, or first give the product a "
            + "conversion of its own that says the same as its barcodes. (400 instead of 422 when "
            + "other rules are violated as well.) ";
    private static final String RULES = "400 names every violated rule: NOT_NULL on stockUnitId (none given and no "
            + "default), UNIT_UNKNOWN, UNKNOWN_ID, REFERENCE_INACTIVE (an inactive record chosen anew), "
            + "PARENT_IS_SELF, PARENT_IS_CHILD, PRODUCT_HAS_CHILDREN (one level of parents only), DUPLICATE on keyIds, "
            + "KEY_NOT_FOR_PRODUCTS, STOCK_NOT_TRACKED (minimum stock without tracked stock), NOT_NULL on chillDays, "
            + "NOT_NULL on nutrition.refUnitId (none given and the default unit is missing or inactive), NEVER_EXPIRES "
            + "on defaultDueDays, dueDaysAfterOpen, dueDaysAfterFreezing, dueDaysAfterThawing and on chillMode "
            + "DAYS_BEFORE_DUE (neverExpires: such a product has no due date). "
            + "Implausible nutrition values are saved and reported in nutrition.warnings of the answer. "
            + STOCK_UNIT_RULE
            + "409 NAME_NOT_UNIQUE, CONCURRENT_MODIFICATION (also when a record the product refers to was deleted "
            + "meanwhile)";
    /** FM-P-6. */
    private static final String INITIAL_STOCK_RULE = "initialStock is booked in the same transaction as one booking "
            + "(INVENTORY or PURCHASE), planned like the lines of bookPurchase. It needs the permission STOCK_BOOK "
            + "besides MASTERDATA_WRITE: 403 FORBIDDEN without it, and nothing is created. Errors as for bookPurchase "
            + "on initialStock[i].… and on initialStockBooking.keyId and .occurredAt; on initialStock itself "
            + "PRODUCT_NOT_STOCK_TRACKED or REFERENCE_INACTIVE when the new product takes no stock; "
            + "BARCODE_NOT_LISTED on initialStock[i].barcode for a code that is not among barcodes; NOT_APPLICABLE on "
            + "initialStockBooking without initialStock. They are "
            + "reported together with those of the product, except REQUIRED on unit and location, NOT_FREEZABLE and "
            + "the conversion codes: these follow once nothing else is wrong. There is no Idempotency-Key: "
            + "as long as a product has that name, a request sent again is 409 NAME_NOT_UNIQUE and books nothing; once "
            + "the product is renamed or deleted, it creates another one with stock of its own.";
    private static final String PICTURE_ERRORS = " 400 on field file: FILE_EMPTY, FILE_TYPE_NOT_ALLOWED (only PNG, "
            + "JPEG, GIF; never SVG), IMAGE_TOO_LARGE (pixels), IMAGE_TOO_COMPLEX (JPEG with several scans: pixels), "
            + "IMAGE_UNREADABLE; 413 PAYLOAD_TOO_LARGE beyond 10 MiB; 409 CONCURRENT_MODIFICATION, also when other "
            + "uploads keep the picture decoder busy for too long (try again).";

    private final ProductService products;
    private final ProductPictureService pictures;
    private final ProductBulkService bulk;
    private final ProductMapper mapper;
    private final ProductPatchMapper patchMapper;
    private final BarcodeMapper barcodeMapper;
    private final ProductPreviewMapper previewMapper;

    public ProductController(ProductService products, ProductPictureService pictures, ProductBulkService bulk,
            ProductMapper mapper, ProductPatchMapper patchMapper, BarcodeMapper barcodeMapper,
            ProductPreviewMapper previewMapper) {
        this.products = products;
        this.pictures = pictures;
        this.bulk = bulk;
        this.mapper = mapper;
        this.patchMapper = patchMapper;
        this.barcodeMapper = barcodeMapper;
        this.previewMapper = previewMapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listProducts", summary = "Products, active or not, with their use counts",
            description = "Without sort parameter by name. Selection lists ask for active=true. Products without a "
                    + "value of the sort property come last. nutrition.warnings is absent in lists.")
    @SortableFields({NAME, "kind", "productGroup", "defaultLocation", "defaultStore", "stockTracked",
        "minStockAmount", "active", "createdAt", "id"})
    public PageResponse<ProductResponse> list(@ParameterObject PageQuery query,
            @ParameterObject @Valid ProductListFilter filter) {
        return PageResponse.of(products.list(filter.toFilter(),
                Paging.toPageable(SortDefaults.orDefault(query, NAME))), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getProduct", summary = "One product, active or not, with its nutrition warnings")
    public ProductResponse get(@PathVariable long id) {
        return mapper.toResponse(products.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createProduct", summary = "Create a product without picture, optionally with "
            + "barcodes and "
            + "initial stock",
            description = RULES + ". The barcodes are created in the same transaction, with the errors of "
                    + "createProductBarcode on barcodes[i].… and DUPLICATE for a code named twice. "
                    + INITIAL_STOCK_RULE + " The answer names the booking in initialStockBooking.")
    public ResponseEntity<ProductResponse> create(@Validated(Creation.class) @RequestBody ProductCreateRequest request,
            @Parameter(description = "For the booking of initialStock. " + ClientHeader.DESCRIPTION)
            @RequestHeader(name = ClientHeader.NAME, required = false) @Nullable String client) {
        CreatedProduct created = products.create(mapper.toDraft(request), barcodeMapper.toDrafts(request.barcodes()),
                mapper.toInitialStock(request, client),
                !Boolean.FALSE.equals(request.useDefaults()));
        return ResponseEntity.created(URI.create(PATH + "/" + created.product().id()))
                .body(mapper.toResponse(created));
    }

    @PostMapping("/preview")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "previewProduct", summary = "What createProduct would create now, without creating it",
            description = "For the page that creates a product with initial stock: the proposals of each line and the "
                    + "units an amount can be entered in, by the units, barcodes and conversions the request would "
                    + "create. Nothing is saved and nothing is booked. The body and the permissions are those of "
                    + "createProduct, and so are the errors: it needs a complete request with a free name, so there "
                    + "are no units before a name is there (400 REQUIRED on name; 409 NAME_NOT_UNIQUE for a taken "
                    + "one). Exceptions: a line without amount, unit or location is shown without it, a missing key "
                    + "is keyRequired without key (the default key is never proposed, because the creation does not "
                    + "take it), and a missing confirmNotFreezable is notFreezable. A line without a unit whose "
                    + "purchase unit does not convert is shown in the stock unit but refused by the creation with "
                    + "CONVERSION_NOT_FOUND on unit: send the unit the preview has shown. Previews can run side by "
                    + "side, also while the product is being created: they never make a creation fail. An accepted "
                    + "preview reserves nothing: the creation can still be refused for what others changed "
                    + "meanwhile.")
    public ProductPreviewResponse preview(@Valid @RequestBody ProductCreateRequest request) {
        return previewMapper.toResponse(products.preview(mapper.toDraft(request),
                barcodeMapper.toDrafts(request.barcodes()), mapper.toInitialStock(request, null),
                !Boolean.FALSE.equals(request.useDefaults())));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateProduct", summary = "Replace every field of a product; picture and barcodes stay",
            description = "The conversions of the barcodes follow the purchase unit, without one a stock unit of "
                    + "kind PACKAGE (FM-P-4). minStockAmount and quickConsumeAmount are taken as they "
                    + "are sent and count in the stock unit of the request: whoever changes the unit sends them "
                    + "converted, for the unchanged number 1000 means 1000 kg instead of 1000 g. "
                    + "Deactivate a product in use instead of deleting it. " + RULES + ".")
    public ProductResponse update(@PathVariable long id, @Valid @RequestBody ProductUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(products.update(id, version, mapper.toDraft(request)));
    }

    @PatchMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "patchProducts", summary = "Change several products together, all or nothing",
            description = "1 to 500 products, each once, with id, version and the changed fields: absent = unchanged, "
                    + "null = cleared; nutrition likewise value by value. The rules of updateProduct apply to what all "
                    + "changes make of the products together: two products can swap their names (their versions then "
                    + "count up by 2). The request is checked in stages, and a stage begins only when "
                    + "the one before found nothing, so that correcting its errors can bring up others. 1: the JSON "
                    + "types; only the first wrong value is named (INVALID). 2: every value by itself (required, "
                    + "digits, range, length of description); all violations are named. 3: ids, versions, names, "
                    + "label texts, references and the rules between fields, for all products; all violations are "
                    + "named. Errors are on products[i].<field>. Stage 3 has UNKNOWN_ID or DUPLICATE on "
                    + "id, CONCURRENT_MODIFICATION on version (changed since it was read), NAME_NOT_UNIQUE on name "
                    + "(also for two products of the request), and the other codes of updateProduct. The status is 409 "
                    + "when there are only conflicts (code CONCURRENT_MODIFICATION if a version is among them, else "
                    + "NAME_NOT_UNIQUE), 422 when only changes of units are refused (PACKAGE_UNIT_REQUIRED, "
                    + "PACKAGE_CONTENT_IN_USE, STOCK_UNIT_NOT_CONVERTIBLE, STOCK_UNIT_OUT_OF_RANGE), otherwise "
                    + "400. When the stock unit of a "
                    + "product changes, with or without stock, a "
                    + "minStockAmount or quickConsumeAmount that is absent is converted with it by the conversions of "
                    + "the product, not of its barcodes. On such an amount CONVERSION_NOT_FOUND (in a 422 "
                    + "STOCK_UNIT_NOT_CONVERTIBLE) or STOCK_UNIT_OUT_OF_RANGE refuses the change: send it in the new "
                    + "unit, or null. One that is sent counts in the new unit as it is. 409 "
                    + "CONCURRENT_MODIFICATION without errors: a record was "
                    + "deleted or a name taken in the same moment, try again. The answer has the nutrition warnings of "
                    + "every product (FM-NU-4).")
    public ProductsResponse patch(@Valid @RequestBody ProductsPatchRequest request) {
        return new ProductsResponse(bulk.change(patchMapper.toChanges(request)).stream().map(mapper::toResponse)
                .toList());
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteProduct", summary = "Delete a product that nothing uses, with its picture, "
            + "barcodes, conversions, state transitions and prices",
            description = "409 PRODUCT_IN_USE when it has children, stock, bookings, recipes or shopping items "
                    + "(deactivate it instead), 409 CONCURRENT_MODIFICATION. Its state transitions "
                    + "(product-transitions) and prices do not keep it: they are deleted with it.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        products.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }

    @PutMapping(path = "/{id}/picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "replaceProductPicture", summary = "Upload the picture (multipart part 'file'): PNG, JPEG "
            + "or GIF, scaled down to at most 1024 px edge length and stored as JPEG, or as PNG when it has "
            + "transparency; the previous picture is deleted",
            description = "Returns the product with its new pictureFileId." + PICTURE_ERRORS)
    public ProductResponse replacePicture(@PathVariable long id,
            @RequestPart(FileService.FILE_FIELD) MultipartFile file,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch)
            throws IOException {
        long requested = OptimisticLocking.requestedVersion(version, ifMatch);
        return mapper.toResponse(pictures.replace(id, requested, file.getBytes()));
    }

    @DeleteMapping("/{id}/picture")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "removeProductPicture", summary = "Remove the picture",
            description = "Returns the product. 409 CONCURRENT_MODIFICATION.")
    public ProductResponse removePicture(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        return mapper.toResponse(products.removePicture(id, OptimisticLocking.requestedVersion(version, ifMatch)));
    }
}
