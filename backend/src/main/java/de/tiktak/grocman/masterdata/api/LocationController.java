package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.LocationView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageImpl;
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
 * Storage locations (FM-L-1, W08.1–W08.3). Read with {@code MASTERDATA_READ}, changed with
 * {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(LocationController.PATH)
@Tag(name = "locations")
public class LocationController {

    static final String PATH = "/api/v1/locations";
    private static final String SORT_ORDER = "sortOrder";

    private final LocationService locations;
    private final LocationMapper mapper;

    public LocationController(LocationService locations, LocationMapper mapper) {
        this.locations = locations;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listLocations", summary = "Storage locations with their use counts",
            description = "Without sort parameter in their order "
                    + "(sortOrder).")
    @SortableFields({"name", "type", "sortOrder", "active", "id"})
    public PageResponse<LocationResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the name, ignoring case and accents, taken literally.")
            @RequestParam(required = false) @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @Parameter(description = "Only active (true) or only inactive (false) locations.")
            @RequestParam(required = false) @Nullable Boolean active,
            @Parameter(description = "Only locations of this type.")
            @RequestParam(required = false) @Nullable LocationType type) {
        return PageResponse.of(locations.list(q, active, type,
                Paging.toPageable(SortDefaults.orDefault(query, SORT_ORDER))),
                mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getLocation", summary = "One storage location")
    public LocationResponse get(@PathVariable long id) {
        return mapper.toResponse(locations.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createLocation", summary = "Add a storage location at the end of the order",
            description = "409 NAME_NOT_UNIQUE.")
    public ResponseEntity<LocationResponse> create(@Valid @RequestBody LocationCreateRequest request) {
        LocationView created = locations.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "reorderLocations", summary = "Set the order of all storage locations",
            description = MasterDataApi.ORDER_DESCRIPTION)
    public PageResponse<LocationResponse> reorder(@Valid @RequestBody LocationOrderRequest request) {
        return PageResponse.of(new PageImpl<>(locations.reorder(OrderEntries.toOrder(request.locations()))),
                mapper::toResponse);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateLocation", summary = "Replace name, description, type and active flag",
            description = "Deactivate a location in use instead of deleting it. Changing the type does not "
                    + "recalculate due dates of existing stock (W08.2). 409 NAME_NOT_UNIQUE, CONCURRENT_MODIFICATION.")
    public LocationResponse update(@PathVariable long id, @Valid @RequestBody LocationUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(locations.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteLocation", summary = "Delete a storage location that nothing uses",
            description = "409 LOCATION_IN_USE when stock or products use it (deactivate it instead), "
                    + "409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        locations.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
