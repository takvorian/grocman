package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.LookupSourceService;
import de.tiktak.grocman.barcode.domain.LookupSourceView;
import de.tiktak.grocman.barcode.domain.LookupTakeoverService;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.ProductView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What a product has from a barcode service: its picture (FM-P-9) and the origin to be named (D34). */
@RestController
@RequestMapping("/api/v1/products/{id}")
@Tag(name = "barcode-lookup")
public class ProductLookupController {

    private final LookupTakeoverService takeovers;
    private final LookupSourceService sources;
    private final LookupMapper mapper;

    public ProductLookupController(LookupTakeoverService takeovers, LookupSourceService sources,
            LookupMapper mapper) {
        this.takeovers = takeovers;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PutMapping("/lookup-picture")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "takeLookupPicture", summary = "Copy the picture the barcode lookup found",
            description = "The server takes its address from its own lookup of the barcode, loads the picture and "
                    + "stores it like an uploaded one, with its origin. 400 BARCODE_NOT_OF_PRODUCT or "
                    + "BARCODE_NOT_SEARCHABLE on code; 409 CONCURRENT_MODIFICATION; 422 LOOKUP_NOT_FOUND, "
                    + "LOOKUP_WITHOUT_PICTURE, LOOKUP_PICTURE_NOT_LOADED, LOOKUP_PICTURE_UNUSABLE.")
    public LookupPictureResponse takePicture(@PathVariable long id, @Valid @RequestBody LookupPictureRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        ProductView product = takeovers.takePicture(id, version, request.code());
        return new LookupPictureResponse(product.version(), product.pictureFileId());
    }

    @PutMapping("/lookup-source")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "recordLookupSource", summary = "Record that the data of a product come from the lookup",
            description = "Call it after creating a product from a suggestion (code) or as a copy of another product "
                    + "(fromProductId): the licences of the services ask for their name. Exactly one of the two. "
                    + "Replaces an earlier record; with fromProductId nothing changes when that product has none. "
                    + "Returns the same as GET /lookup-sources. 400 REQUIRED on code without either, INVALID on "
                    + "fromProductId with both, BARCODE_NOT_OF_PRODUCT or BARCODE_NOT_SEARCHABLE on code, UNKNOWN_ID "
                    + "on fromProductId; 409 CONCURRENT_MODIFICATION; 422 LOOKUP_NOT_FOUND.")
    public PageResponse<LookupSourceResponse> recordSource(@PathVariable long id,
            @Valid @RequestBody LookupSourceRequest request) {
        request.requireOneOrigin();
        return page(request.fromProductId() == null ? takeovers.recordSource(id, request.code())
                : sources.copyData(id, request.fromProductId()));
    }

    @GetMapping("/lookup-sources")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "listLookupSources", summary = "Where data and picture of a product were taken from",
            description = "At most one entry for each part, always on one page; empty when nothing was taken over. "
                    + "Replacing or removing the picture removes its entry.")
    public PageResponse<LookupSourceResponse> sources(@PathVariable long id) {
        return page(sources.list(id));
    }

    private PageResponse<LookupSourceResponse> page(List<LookupSourceView> all) {
        return PageResponse.of(new PageImpl<>(all), mapper::toResponse);
    }
}
