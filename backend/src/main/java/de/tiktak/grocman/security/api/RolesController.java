package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.security.domain.RoleDetails;
import de.tiktak.grocman.security.domain.RoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** Roles (API-AUTH {@code /roles}, W24.3, Q-SEC-5, Q-SEC-6). */
@RestController
@RequestMapping(RolesController.BASE_PATH)
@Tag(name = "users")
public class RolesController {

    static final String BASE_PATH = "/api/v1/roles";
    private static final String TAKES_EFFECT = " Changed permissions take effect with the next request of every user "
            + "holding the role, with a web session and with an access token.";

    private final RoleService roles;
    private final RoleMapper mapper;

    public RolesController(RoleService roles, RoleMapper mapper) {
        this.roles = roles;
        this.mapper = mapper;
    }

    static URI location(long roleId) {
        return UriComponentsBuilder.fromPath(BASE_PATH).pathSegment(Long.toString(roleId)).build().toUri();
    }

    @GetMapping
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "List roles with their permissions and number of users")
    @SortableFields({"name", "id"})
    public PageResponse<RoleResponse> listRoles(@ParameterObject PageQuery query) {
        return PageResponse.of(roles.list(Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "Read a role")
    public RoleResponse getRole(@PathVariable Long id) {
        return mapper.toResponse(roles.get(id));
    }

    @PostMapping
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a role",
            description = "409 NAME_NOT_UNIQUE when another role has the same name, ignoring case and accents."
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public ResponseEntity<RoleResponse> createRole(@Valid @RequestBody RoleRequest request) {
        long id = roles.createRole(request.name(), mapper.toPermissions(request.permissions()));
        return ResponseEntity.created(location(id)).body(mapper.toResponse(roles.get(id)));
    }

    @PatchMapping("/{id}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @Operation(summary = "Rename a role or replace its permissions",
            description = "The administrator role cannot be changed (422 ROLE_NOT_EDITABLE); the other shipped roles "
                    + "can. 409 NAME_NOT_UNIQUE as for a new role. Needs the version as field version or header "
                    + "If-Match; 409 CONCURRENT_MODIFICATION when the role changed meanwhile." + TAKES_EFFECT
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public RoleResponse updateRole(@PathVariable Long id, @Valid @RequestBody RoleUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        RoleDetails role = roles.update(id, OptimisticLocking.requestedVersion(request.version(), ifMatch),
                mapper.toChanges(request));
        return mapper.toResponse(role);
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a role",
            description = "Shipped roles cannot be deleted (422 ROLE_NOT_DELETABLE); a role still held by users "
                    + "neither (409 ROLE_IN_USE). Needs the version as header If-Match; 409 CONCURRENT_MODIFICATION "
                    + "when the role changed meanwhile." + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public void deleteRole(@PathVariable Long id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        roles.delete(id, OptimisticLocking.requestedVersion(null, ifMatch));
    }
}
