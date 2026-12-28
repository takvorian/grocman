package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.StateService;
import de.tiktak.grocman.masterdata.domain.StateView;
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
 * States, freely maintainable (FM-ST-1, W09.1). Read with {@code MASTERDATA_READ}, changed with
 * {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(StateController.PATH)
@Tag(name = "states")
public class StateController {

    static final String PATH = "/api/v1/states";
    private static final String NAME = "name";

    private final StateService states;
    private final StateMapper mapper;

    public StateController(StateService states, StateMapper mapper) {
        this.states = states;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listStates", summary = "States of stock entries with their use counts",
            description = "Without sort parameter by name.")
    @SortableFields({"name", "active", "id"})
    public PageResponse<StateResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the name, ignoring case and accents, taken literally.")
            @RequestParam(required = false) @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @Parameter(description = "Only active (true) or only inactive (false) states.")
            @RequestParam(required = false) @Nullable Boolean active) {
        return PageResponse.of(states.list(q, active,
                Paging.toPageable(SortDefaults.orDefault(query, NAME))),
                mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getState", summary = "One state")
    public StateResponse get(@PathVariable long id) {
        return mapper.toResponse(states.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createState", summary = "Add a state", description = "409 NAME_NOT_UNIQUE.")
    public ResponseEntity<StateResponse> create(@Valid @RequestBody StateCreateRequest request) {
        StateView created = states.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateState", summary = "Replace name, colour and active flag",
            description = "Deactivate a state in use instead of deleting it. 409 NAME_NOT_UNIQUE, "
                    + "CONCURRENT_MODIFICATION.")
    public StateResponse update(@PathVariable long id, @Valid @RequestBody StateUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(states.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteState", summary = "Delete a state that nothing uses",
            description = "409 STATE_IN_USE when stock, actions or transitions use it (deactivate it instead), "
                    + "409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        states.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
