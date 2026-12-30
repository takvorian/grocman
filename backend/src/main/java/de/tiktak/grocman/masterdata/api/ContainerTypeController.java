package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.ContainerTypeFilter;
import de.tiktak.grocman.masterdata.domain.ContainerTypeService;
import de.tiktak.grocman.masterdata.domain.ContainerTypeView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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

/** Container types (W08.4, FM-CT-1). Read with {@code MASTERDATA_READ}, changed with {@code MASTERDATA_WRITE}. */
@RestController
@RequestMapping(ContainerTypeController.PATH)
@Tag(name = "container-types")
public class ContainerTypeController {

    static final String PATH = "/api/v1/container-types";
    private static final String SORT_ORDER = "sortOrder";

    private final ContainerTypeService containerTypes;
    private final ContainerTypeMapper mapper;

    public ContainerTypeController(ContainerTypeService containerTypes, ContainerTypeMapper mapper) {
        this.containerTypes = containerTypes;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listContainerTypes", summary = "Container types, active or not, with their use count",
            description = "Without sort parameter in their order (sortOrder); equal positions (two container types "
                    + "created at the same moment) by id, like every sort.")
    @SortableFields({"name", SORT_ORDER, "tareWeight", "active", "id"})
    public PageResponse<ContainerTypeResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Only active or only inactive container types.")
            @RequestParam(required = false) @Nullable Boolean active) {
        PageQuery ordered = query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(SORT_ORDER))
                : query;
        return PageResponse.of(containerTypes.list(new ContainerTypeFilter(active),
                Paging.toPageable(ordered)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getContainerType", summary = "One container type")
    public ContainerTypeResponse get(@PathVariable long id) {
        return mapper.toResponse(containerTypes.get(id));
    }

    @GetMapping("/{id}/tare-use")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getContainerTypeTareUse", summary = "How many stock entries follow a changed tare",
            description = "To be asked before updateContainerType is sent with stockEntriesFollow (W08.4).")
    public ContainerTareUseResponse tareUse(@PathVariable long id) {
        return mapper.toResponse(containerTypes.tareUse(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createContainerType", summary = "Add a container type at the end of the order",
            description = "400 CAPACITY_INCOMPLETE when only one of capacity amount and unit is given, UNIT_UNKNOWN; "
                    + "409 NAME_NOT_UNIQUE.")
    public ResponseEntity<ContainerTypeResponse> create(@Valid @RequestBody ContainerTypeCreateRequest request) {
        ContainerTypeView created = containerTypes.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "reorderContainerTypes", summary = "Set the order of all container types",
            description = "400 DUPLICATE on containerTypes when the list names one twice, "
                    + "409 ORDER_MISMATCH when the list does not name exactly the current container "
                    + "types, 409 CONCURRENT_MODIFICATION when one was changed since it was read. Returns all "
                    + "container types in the new order.")
    public PageResponse<ContainerTypeResponse> reorder(@Valid @RequestBody ContainerTypeOrderRequest request) {
        List<ContainerTypeView> ordered = containerTypes.reorder(mapper.toOrder(request));
        return PageResponse.of(new PageImpl<>(ordered), mapper::toResponse);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateContainerType", summary = "Replace every field of a container type but its "
            + "position", description = "Deactivate a container type that is in use instead of deleting it. "
                    + "400 CAPACITY_INCOMPLETE, UNIT_UNKNOWN; 409 NAME_NOT_UNIQUE, CONCURRENT_MODIFICATION. A "
                    + "changed tareWeight counts for new assignments, with stockEntriesFollow for stock entries, too; "
                    + "that is no booking. Everything changes together or nothing does.")
    public ContainerTypeResponse update(@PathVariable long id, @Valid @RequestBody ContainerTypeUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(containerTypes.update(id, version, mapper.toDraft(request),
                Boolean.TRUE.equals(request.stockEntriesFollow())));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteContainerType", summary = "Delete a container type that is not in use",
            description = "409 CONTAINER_TYPE_IN_USE when stock entries or products use it (deactivate it instead), "
                    + "409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        containerTypes.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
