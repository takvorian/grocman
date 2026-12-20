package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.keys.domain.KeyTypeService;
import de.tiktak.grocman.keys.domain.KeyTypeView;
import de.tiktak.grocman.keys.domain.KeyUsage;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Set;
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

/** Key types (W22.1, W22.3, FM-K-1, FM-K-4). Read by every signed-in user (D3), changed with {@code KEYS_WRITE}. */
@RestController
@RequestMapping(KeyTypeController.PATH)
@Tag(name = "keys")
public class KeyTypeController {

    static final String PATH = "/api/v1/key-types";
    private static final Set<String> SORTABLE = Set.of("id", "name");

    private final KeyTypeService keyTypes;
    private final KeyTypeMapper mapper;

    public KeyTypeController(KeyTypeService keyTypes, KeyTypeMapper mapper) {
        this.keyTypes = keyTypes;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(operationId = "listKeyTypes", summary = "Key types, optionally of one usage",
            description = "Without sort parameter in creation order (the shipped ones first).")
    public PageResponse<KeyTypeResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Only key types of this usage (FM-K-4).") @RequestParam(required = false)
            @Nullable KeyUsage usage) {
        return PageResponse.of(keyTypes.list(usage, Paging.toPageable(query, SORTABLE)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @AuthenticatedEndpoint
    @Operation(operationId = "getKeyType", summary = "One key type")
    public KeyTypeResponse get(@PathVariable long id) {
        return mapper.toResponse(keyTypes.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.KEYS_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createKeyType", summary = "Create a key type",
            description = "409 BOOKING_TYPE_ALREADY_ASSIGNED when a booking type belongs to another key type, "
                    + "409 NAME_NOT_UNIQUE; 400 NOT_FOR_PRODUCT_KEYS for booking types or 'required' on a product "
                    + "key type, 400 DUPLICATE for a booking type named twice; 422 "
                    + "REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY for 'required' (a new key type has no keys yet).")
    public ResponseEntity<KeyTypeResponse> create(@Valid @RequestBody KeyTypeCreateRequest request) {
        KeyTypeView created = keyTypes.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.KEYS_WRITE)
    @Operation(operationId = "updateKeyType", summary = "Replace name, 'required' and booking types of a key type",
            description = "The usage cannot be changed. 409 BOOKING_TYPE_ALREADY_ASSIGNED, NAME_NOT_UNIQUE, "
                    + "CONCURRENT_MODIFICATION (also when the key type stays locked by another change); 400 DUPLICATE; "
                    + "422 REQUIRED_KEY_TYPE_WITHOUT_ACTIVE_KEY for 'required' while the key type has no active key.")
    public KeyTypeResponse update(@PathVariable long id, @Valid @RequestBody KeyTypeUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(keyTypes.update(id, version, mapper.toChange(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.KEYS_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteKeyType", summary = "Delete a key type with its keys",
            description = "422 SYSTEM_KEY_TYPE_NOT_DELETABLE for shipped system key types, 409 KEY_TYPE_IN_USE "
                    + "when one of its keys is used, 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        keyTypes.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
