package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.UnitFilter;
import de.tiktak.grocman.masterdata.domain.UnitKind;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitView;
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
 * Units of measurement (W07.1, W07.4, FM-U). Read with {@code MASTERDATA_READ}, changed with {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(UnitController.PATH)
@Tag(name = "units")
public class UnitController {

    static final String PATH = "/api/v1/units";

    private final UnitService units;
    private final UnitMapper mapper;

    public UnitController(UnitService units, UnitMapper mapper) {
        this.units = units;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listUnits", summary = "Units, active or not, with their use count",
            description = "Without sort parameter in creation order (the shipped ones first). Sorting by name, "
                    + "namePlural or abbreviation ignores case and accents.")
    @SortableFields({"name", "namePlural", "abbreviation", "kind", "decimals", "active", "id"})
    public PageResponse<UnitResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the name or the abbreviation, ignoring case and accents.")
            @RequestParam(required = false) @Nullable String q,
            @Parameter(description = "Only active or only inactive units.") @RequestParam(required = false)
            @Nullable Boolean active,
            @Parameter(description = "Only units of this kind.") @RequestParam(required = false)
            @Nullable UnitKind kind) {
        return PageResponse.of(units.list(new UnitFilter(q, active, kind), Paging.toPageable(query)),
                mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getUnit", summary = "One unit")
    public UnitResponse get(@PathVariable long id) {
        return mapper.toResponse(units.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createUnit", summary = "Create a unit",
            description = "409 NAME_NOT_UNIQUE, ABBREVIATION_NOT_UNIQUE (ignoring case and accents).")
    public ResponseEntity<UnitResponse> create(@Valid @RequestBody UnitCreateRequest request) {
        UnitView created = units.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateUnit", summary = "Replace every field of a unit",
            description = "Deactivate a unit that is in use instead of deleting it. 409 NAME_NOT_UNIQUE, "
                    + "ABBREVIATION_NOT_UNIQUE, CONCURRENT_MODIFICATION.")
    public UnitResponse update(@PathVariable long id, @Valid @RequestBody UnitUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(units.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteUnit", summary = "Delete a unit that is not in use",
            description = "409 UNIT_IN_USE when conversions, container types, products, stock or recipes use it "
                    + "(deactivate it instead), 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        units.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
