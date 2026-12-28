package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitReference;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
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
 * Unit conversions and their resolution (FM-U-1 to FM-U-4, W04.3, W07.2 to W07.4). Read with {@code MASTERDATA_READ},
 * changed with {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(UnitConversionController.PATH)
@Tag(name = "unit-conversions")
public class UnitConversionController {

    static final String PATH = "/api/v1/unit-conversions";

    private final UnitConversionService conversions;
    private final UnitConversionResolver resolver;
    private final ConversionContexts contexts;
    private final UnitService units;
    private final UnitConversionMapper mapper;

    public UnitConversionController(UnitConversionService conversions, UnitConversionResolver resolver,
            ConversionContexts contexts, UnitService units, UnitConversionMapper mapper) {
        this.conversions = conversions;
        this.resolver = resolver;
        this.contexts = contexts;
        this.units = units;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listUnitConversions", summary = "Unit conversions of every scope",
            description = "Without sort parameter in creation order; fromUnit and toUnit sort by the unit's name "
                    + "ignoring case and accents (W07.3).")
    @SortableFields({UnitConversionService.FROM_UNIT_SORT, UnitConversionService.TO_UNIT_SORT, "factor", "id"})
    public PageResponse<ConversionResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Only conversions with this unit on either side (W07.2).")
            @RequestParam(required = false) @Nullable Long unitId,
            @Parameter(description = "Only conversions of this scope (W07.3: GLOBAL).") @RequestParam(required = false)
            @Nullable ConversionScope scope,
            @Parameter(description = "Only conversions of this product and of its barcodes, not those it inherits "
                    + "(W04.3); empty for an unknown product.") @RequestParam(required = false)
            @Nullable Long productId,
            @Parameter(description = "Only the conversion of the barcode with this id.")
            @RequestParam(required = false) @Nullable Long barcodeId) {
        return PageResponse.of(conversions.list(new ConversionFilter(unitId, scope, productId, barcodeId),
                Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/resolve")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "resolveUnitConversion", summary = "Convert an amount with its calculation path",
            description = "FM-U-3: per pair of units the most specific conversion counts (barcode, product, "
                    + "parent product, global), then the shortest chain is used. A more specific conversion also "
                    + "replaces a less specific one that explains the same unit in another unit, when global "
                    + "conversions between measures (weight, volume, kitchen) convert the two; global conversions "
                    + "between measures are never replaced this way, one with a count or package unit is as soon as "
                    + "more specific ones connect its units (D32). The result is rounded once, half up, to four "
                    + "decimal places. A unit is named by its id or its abbreviation (API-C-9; that is why "
                    + "abbreviations are unique ignoring case and accents, and never digits only). 400 UNIT_UNKNOWN "
                    + "on from or to, UNKNOWN_ID on productId, BARCODE_UNKNOWN or BARCODE_NOT_OF_PRODUCT on barcode; "
                    + "422 CONVERSION_NOT_FOUND when no chain connects the units (never estimated, never 1:1), 422 "
                    + "CONVERSION_OUT_OF_RANGE when the result cannot be stored as an amount.")
    public ConversionResolutionResponse resolve(
            @Parameter(description = "The amount in the unit from; at most 11 digits before and 4 after the decimal "
                    + "point.") @RequestParam @Amount BigDecimal amount,
            @Parameter(description = "The unit of the amount: its id (digits only) or its abbreviation.")
            @RequestParam String from,
            @Parameter(description = "The unit to convert to: its id (digits only) or its abbreviation.")
            @RequestParam String to,
            @Parameter(description = "The product the amount is of; absent: only global conversions count.")
            @RequestParam(required = false) @Nullable Long productId,
            @Parameter(description = "The code of the package the amount is of; alone it implies its product.")
            @RequestParam(required = false) @Nullable String barcode) {
        List<UnitSummary> named = units.requireReferenced(List.of(
                new UnitReference(UnitConversionResolver.FROM_FIELD, from),
                new UnitReference(UnitConversionResolver.TO_FIELD, to)));
        return mapper.toResponse(resolver.resolve(amount, named.get(0).id(), named.get(1).id(),
                contexts.find(productId, barcode)));
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getUnitConversion", summary = "One unit conversion")
    public ConversionResponse get(@PathVariable long id) {
        return mapper.toResponse(conversions.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createUnitConversion", summary = "Create a unit conversion, global or of a product",
            description = "With productId for that product (and its children, FM-U-3), without for all. The conversion "
                    + "of a barcode follows from its content, see /products/{productId}/barcodes. 400 UNIT_UNKNOWN, "
                    + "SAME_UNIT, UNKNOWN_ID on productId; 409 CONVERSION_EXISTS when there is one between the two "
                    + "units in the same scope, in either direction (FM-U-1), 409 CONCURRENT_MODIFICATION when a unit "
                    + "was deleted meanwhile.")
    public ResponseEntity<ConversionResponse> create(@Valid @RequestBody ConversionCreateRequest request) {
        ConversionView created = request.productId() == null ? conversions.createGlobal(mapper.toDraft(request))
                : conversions.createForProduct(request.productId(), mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateUnitConversion", summary = "Replace units, factor and note of a conversion",
            description = "The scope stays. 400 UNIT_UNKNOWN, SAME_UNIT; 409 CONVERSION_EXISTS, "
                    + "CONCURRENT_MODIFICATION; 422 BARCODE_CONVERSION_READ_ONLY.")
    public ConversionResponse update(@PathVariable long id, @Valid @RequestBody ConversionUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(conversions.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteUnitConversion", summary = "Delete a unit conversion",
            description = "Amounts stored earlier are not affected. 409 CONCURRENT_MODIFICATION; 422 "
                    + "BARCODE_CONVERSION_READ_ONLY.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        conversions.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
