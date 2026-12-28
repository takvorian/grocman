package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.domain.StoreLogoService;
import de.tiktak.grocman.masterdata.domain.StoreService;
import de.tiktak.grocman.masterdata.domain.StoreView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores with logo (FM-L-2, FM-L-4, W10.1). Read with {@code MASTERDATA_READ}, changed with {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(StoreController.PATH)
@Tag(name = "stores")
public class StoreController {

    static final String PATH = "/api/v1/stores";
    private static final String SORT_ORDER = "sortOrder";
    private static final String RECEIPT_TEXT_RULES = "The receipt text is one line of at most 100 characters, counted "
            + "as stored: trimmed, inner spaces collapsed (400 TEXT_NOT_SINGLE_LINE, TEXT_INVALID_CHARACTER, "
            + "TEXT_TOO_LONG).";
    private static final String LOGO_ERRORS = " 400 on field file: FILE_EMPTY, FILE_TYPE_NOT_ALLOWED (only PNG, JPEG, "
            + "GIF; never SVG), IMAGE_TOO_LARGE (pixels), IMAGE_TOO_COMPLEX (JPEG with several scans: "
            + "pixels), IMAGE_UNREADABLE; 413 PAYLOAD_TOO_LARGE beyond 10 MiB; 409 CONCURRENT_MODIFICATION, also when "
            + "other uploads keep the picture decoder busy for too long (try again).";

    private final StoreService stores;
    private final StoreLogoService logos;
    private final StoreMapper mapper;

    public StoreController(StoreService stores, StoreLogoService logos, StoreMapper mapper) {
        this.stores = stores;
        this.logos = logos;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listStores", summary = "Stores with their use counts",
            description = "Without sort parameter in their order "
                    + "(sortOrder).")
    @SortableFields({"name", "sortOrder", "active", "id"})
    public PageResponse<StoreResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the name, ignoring case and accents, taken literally.")
            @RequestParam(required = false) @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @Parameter(description = "Only active (true) or only inactive (false) stores.")
            @RequestParam(required = false) @Nullable Boolean active) {
        return PageResponse.of(stores.list(q, active,
                Paging.toPageable(SortDefaults.orDefault(query, SORT_ORDER))),
                mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getStore", summary = "One store")
    public StoreResponse get(@PathVariable long id) {
        return mapper.toResponse(stores.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createStore", summary = "Add a store without logo at the end of the order",
            description = RECEIPT_TEXT_RULES + " 409 NAME_NOT_UNIQUE.")
    public ResponseEntity<StoreResponse> create(@Valid @RequestBody StoreCreateRequest request) {
        StoreView created = stores.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "reorderStores", summary = "Set the order of all stores",
            description = MasterDataApi.ORDER_DESCRIPTION)
    public PageResponse<StoreResponse> reorder(@Valid @RequestBody StoreOrderRequest request) {
        return PageResponse.of(new PageImpl<>(stores.reorder(OrderEntries.toOrder(request.stores()))),
                mapper::toResponse);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateStore",
            summary = "Replace name, description, colour, receipt text and active flag; the logo stays",
            description = "Deactivate a store in use instead of deleting it. " + RECEIPT_TEXT_RULES
                    + " 409 NAME_NOT_UNIQUE, CONCURRENT_MODIFICATION.")
    public StoreResponse update(@PathVariable long id, @Valid @RequestBody StoreUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(stores.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteStore", summary = "Delete a store that nothing uses, with its logo and its own "
            + "product group order",
            description = "409 STORE_IN_USE (deactivate it instead), 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        stores.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }

    @PutMapping(path = "/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "replaceStoreLogo", summary = "Upload the logo (multipart part 'file'): PNG, JPEG or GIF, "
            + "scaled down to at most 256 px edge length and stored as PNG; the previous logo is deleted",
            description = "Returns the store with its new logoFileId." + LOGO_ERRORS)
    public StoreResponse replaceLogo(@PathVariable long id, @RequestPart(FileService.FILE_FIELD) MultipartFile file,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch)
            throws IOException {
        long requested = OptimisticLocking.requestedVersion(version, ifMatch);
        return mapper.toResponse(logos.replace(id, requested, file.getBytes()));
    }

    @DeleteMapping("/{id}/logo")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "removeStoreLogo", summary = "Remove the logo: the name is shown on the colour again",
            description = "Returns the store. 409 CONCURRENT_MODIFICATION.")
    public StoreResponse removeLogo(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        return mapper.toResponse(stores.removeLogo(id, OptimisticLocking.requestedVersion(version, ifMatch)));
    }
}
