package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.security.domain.ManagedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The user administration (API-AUTH {@code /users}, W24.1, W24.4). The web sessions of a user end when an
 * administrator sets or removes the password, deactivates or deletes the user; this happens after the change is
 * committed (Spring Session writes in transactions of its own).
 */
@RestController
@RequestMapping(UsersController.BASE_PATH)
@Tag(name = "users")
public class UsersController {

    static final String BASE_PATH = "/api/v1/users";
    /** Longest text filter of the list. */
    static final int TEXT_FILTER_MAX_LENGTH = 100;
    /** Most roles of the role filter: more than any household has. */
    static final int ROLE_FILTER_MAX_SIZE = 100;
    private static final String VERSION_DESCRIPTION = "Needs the version as field version or header If-Match; 409 "
            + "CONCURRENT_MODIFICATION when the user changed meanwhile.";
    private static final String LAST_ADMINISTRATOR_DESCRIPTION = " 422 LAST_ADMINISTRATOR when no active user with "
            + "a password and the Administrator role would be left (W24.4).";

    private final UserAdministrationService administration;
    private final WebSessions webSessions;
    private final UserMapper mapper;

    public UsersController(UserAdministrationService administration, WebSessions webSessions, UserMapper mapper) {
        this.administration = administration;
        this.webSessions = webSessions;
        this.mapper = mapper;
    }

    /** Where a user can be read; the {@code Location} of a created user. */
    static URI location(long userId) {
        return UriComponentsBuilder.fromPath(BASE_PATH).pathSegment(Long.toString(userId)).build().toUri();
    }

    @GetMapping
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "List users",
            description = "Sorting by lastLoginAt counts never signed in as the earliest sign-in.")
    @SortableFields({UserAdministrationService.SORT_USERNAME, "displayName", "active",
            UserAdministrationService.SORT_LAST_LOGIN_AT, "id"})
    public PageResponse<UserResponse> listUsers(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the user name, display name or e-mail address, taken literally "
                    + "(% and _ are no wildcards). Ignores case; the user name also ignores accents, whether accents "
                    + "are ignored on display name and e-mail depends on the database collation.")
            @RequestParam(required = false) @Size(max = TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @Parameter(description = "Only active (true) or only inactive (false) users.")
            @RequestParam(required = false) @Nullable Boolean active,
            @Parameter(description = "Only users holding at least one of these roles (W24.1); repeatable "
                    + "(roleId=2&roleId=5). An unknown id matches nobody.")
            @RequestParam(required = false) @Size(max = ROLE_FILTER_MAX_SIZE) @Nullable List<Long> roleId) {
        return PageResponse.of(administration.list(q, active, roleId == null ? List.of() : roleId,
                Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "Read a user")
    public UserResponse getUser(@PathVariable Long id) {
        return mapper.toResponse(administration.get(id));
    }

    @PostMapping
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user",
            description = "Active from the start. With a password, the user must change it at the first sign-in; "
                    + "without one, the user is a technical user who cannot sign in with a password and works only "
                    + "with access tokens an administrator creates (POST /users/{id}/tokens). 409 NAME_NOT_UNIQUE "
                    + "when the user name is taken, ignoring case and accents."
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserCreateRequest request) {
        ManagedUser user = administration.create(mapper.toNewUser(request));
        return ResponseEntity.created(location(user.id())).body(mapper.toResponse(user));
    }

    @PatchMapping("/{id}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @Operation(summary = "Change display name, e-mail address, language, roles or the active flag of a user",
            description = "Partial update: an absent property stays unchanged, null clears it. Deactivating ends the "
                    + "user's web sessions; the user's access tokens stop working until the user is active again. "
                    + VERSION_DESCRIPTION + LAST_ADMINISTRATOR_DESCRIPTION
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public UserResponse updateUser(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest httpRequest) {
        ManagedUser user = administration.update(id, OptimisticLocking.requestedVersion(request.version(), ifMatch),
                mapper.toChanges(request));
        if (!user.active()) {
            webSessions.endAllOf(httpRequest, id);
        }
        return mapper.toResponse(user);
    }

    @PutMapping("/{id}/password")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @Operation(summary = "Set the password of a user; the user must change it at the next sign-in",
            description = "The old password is not needed. Ends the user's web sessions; access tokens stay valid. "
                    + "The password rules apply (400). " + VERSION_DESCRIPTION
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public UserResponse setUserPassword(@PathVariable Long id, @Valid @RequestBody UserPasswordRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest httpRequest) {
        ManagedUser user = administration.setPassword(id,
                OptimisticLocking.requestedVersion(request.version(), ifMatch), request.password());
        webSessions.endAllOf(httpRequest, id);
        return mapper.toResponse(user);
    }

    @DeleteMapping("/{id}/password")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @Operation(summary = "Remove the password of a user: a technical user who works only with access tokens",
            description = "Ends the user's web sessions; access tokens stay valid. Needs the version as header "
                    + "If-Match; 409 CONCURRENT_MODIFICATION when the user changed meanwhile."
                    + LAST_ADMINISTRATOR_DESCRIPTION + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public UserResponse removeUserPassword(@PathVariable Long id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest httpRequest) {
        ManagedUser user = administration.removePassword(id, OptimisticLocking.requestedVersion(null, ifMatch));
        webSessions.endAllOf(httpRequest, id);
        return mapper.toResponse(user);
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a user with the user's access tokens and sign-in state",
            description = "Ends the user's web sessions. Records the user created or changed keep the user's id in "
                    + "their audit fields. Needs the version as header If-Match; 409 CONCURRENT_MODIFICATION when "
                    + "the user changed meanwhile." + LAST_ADMINISTRATOR_DESCRIPTION
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public void deleteUser(@PathVariable Long id,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            HttpServletRequest httpRequest) {
        administration.delete(id, OptimisticLocking.requestedVersion(null, ifMatch));
        webSessions.endAllOf(httpRequest, id);
    }
}
