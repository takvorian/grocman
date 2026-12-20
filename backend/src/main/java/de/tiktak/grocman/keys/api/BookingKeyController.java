package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.keys.domain.BookingKeyService;
import de.tiktak.grocman.keys.domain.KeyView;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Set;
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
 * Keys of a key type (W22.2, W22.4, FM-K-1, FM-K-3). Read by every signed-in user (D3), changed with
 * {@code KEYS_WRITE}.
 */
@RestController
@RequestMapping(BookingKeyController.PATH)
@Tag(name = "keys")
public class BookingKeyController {

    static final String PATH = "/api/v1/key-types/{keyTypeId}/keys";
    private static final String SORT_ORDER = "sortOrder";
    private static final Set<String> SORTABLE = Set.of("id", "name", SORT_ORDER);

    private final BookingKeyService keys;
    private final KeyMapper mapper;

    public BookingKeyController(BookingKeyService keys, KeyMapper mapper) {
        this.keys = keys;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(operationId = "listKeys", summary = "Keys of a key type, active or not, with their use count",
            description = "Without sort parameter in their order (sortOrder).")
    public PageResponse<KeyResponse> list(@PathVariable long keyTypeId, @ParameterObject PageQuery query) {
        PageQuery ordered = query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(SORT_ORDER))
                : query;
        return PageResponse.of(keys.list(keyTypeId, Paging.toPageable(ordered, SORTABLE)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @AuthenticatedEndpoint
    @Operation(operationId = "getKey", summary = "One key")
    public KeyResponse get(@PathVariable long keyTypeId, @PathVariable long id) {
        return mapper.toResponse(keys.get(keyTypeId, id));
    }

    @PostMapping
    @RequiresPermission(Permission.KEYS_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createKey", summary = "Add a key at the end of the order",
            description = "A new default replaces the previous one. 409 NAME_NOT_UNIQUE within the key type; "
                    + "400 DEFAULT_KEY_INACTIVE.")
    public ResponseEntity<KeyResponse> create(@PathVariable long keyTypeId,
            @Valid @RequestBody KeyCreateRequest request) {
        KeyView created = keys.create(keyTypeId, mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH.replace("{keyTypeId}", Long.toString(keyTypeId)) + "/"
                + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.KEYS_WRITE)
    @Operation(operationId = "reorderKeys", summary = "Set the order of all keys of the key type",
            description = "400 DUPLICATE on keys when the list names a key twice, "
                    + "409 KEY_ORDER_MISMATCH when the list does not name exactly the current keys, "
                    + "409 CONCURRENT_MODIFICATION when a key was changed since it was read. Returns all keys in "
                    + "the new order.")
    public PageResponse<KeyResponse> reorder(@PathVariable long keyTypeId,
            @Valid @RequestBody KeyOrderRequest request) {
        List<KeyView> ordered = keys.reorder(keyTypeId, mapper.toOrder(request));
        return PageResponse.of(new PageImpl<>(ordered), mapper::toResponse);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.KEYS_WRITE)
    @Operation(operationId = "updateKey", summary = "Replace name, colour, default and active flag of a key",
            description = "Deactivate a key that is in use instead of deleting it. 409 NAME_NOT_UNIQUE, "
                    + "CONCURRENT_MODIFICATION; 400 DEFAULT_KEY_INACTIVE; 422 LAST_ACTIVE_KEY_OF_REQUIRED_TYPE when "
                    + "it deactivates the last active key of a required key type.")
    public KeyResponse update(@PathVariable long keyTypeId, @PathVariable long id,
            @Valid @RequestBody KeyUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(keys.update(keyTypeId, id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.KEYS_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteKey", summary = "Delete a key that is not in use",
            description = "409 KEY_IN_USE when bookings or products use it (deactivate it instead), "
                    + "409 CONCURRENT_MODIFICATION; 422 LAST_ACTIVE_KEY_OF_REQUIRED_TYPE for the last active key of a "
                    + "required key type.")
    public void delete(@PathVariable long keyTypeId, @PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        keys.delete(keyTypeId, id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
