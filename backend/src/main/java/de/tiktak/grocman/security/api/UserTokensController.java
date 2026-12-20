package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.security.domain.AccessTokenService;
import de.tiktak.grocman.security.domain.IssuedAccessToken;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** The access tokens of a user in the user administration (API-AUTH {@code /users/{id}/tokens}, W24.2, Q-SEC-3). */
@RestController
@RequestMapping(UserTokensController.BASE_PATH)
@Tag(name = "users")
public class UserTokensController {

    static final String BASE_PATH = UsersController.BASE_PATH + "/{userId}/tokens";

    private final UserAdministrationService administration;
    private final AccessTokenMapper mapper;

    public UserTokensController(UserAdministrationService administration, AccessTokenMapper mapper) {
        this.administration = administration;
        this.mapper = mapper;
    }

    static URI location(long userId, long tokenId) {
        return UriComponentsBuilder.fromPath(BASE_PATH).pathSegment(Long.toString(tokenId)).buildAndExpand(userId)
                .toUri();
    }

    @GetMapping
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "The access tokens of a user: name, created, last used, expiry; never the token itself",
            description = "Sortable by name, createdAt, lastUsedAt, expiresAt, id. Expired tokens are listed until "
                    + "revoked; current is always false. 404 for an unknown user.")
    public PageResponse<AccessTokenResponse> listUserTokens(@PathVariable Long userId,
            @ParameterObject PageQuery query) {
        return PageResponse.of(administration.listTokens(userId,
                Paging.toPageable(query, AccessTokenService.SORTABLE_FIELDS)), mapper::toResponse);
    }

    @PostMapping
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an access token for a user (script, technical user); shown only in this answer",
            description = "Also for inactive users and users without password; the token works only while the "
                    + "user is active. expiresAt must lie in the future (400 NOT_IN_FUTURE); without it the token "
                    + "does not expire."
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public ResponseEntity<IssuedTokenResponse> createUserToken(@PathVariable Long userId,
            @Valid @RequestBody AccessTokenRequest request) {
        IssuedAccessToken issued = administration.createToken(userId, request.name(), request.expiresAt());
        return ResponseEntity.created(location(userId, issued.info().id()))
                .body(new IssuedTokenResponse(issued.token(), mapper.toResponse(issued.info())));
    }

    @DeleteMapping("/{tokenId}")
    @RequiresPermission(value = Permission.USER_ADMIN, sessionOnly = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke an access token of a user",
            description = "404 for an unknown token or a token of another user. Needs no version (D14)."
                    + SecurityOpenApiCustomizer.SESSION_ONLY_DESCRIPTION)
    public void revokeUserToken(@PathVariable Long userId, @PathVariable Long tokenId) {
        administration.revokeToken(userId, tokenId);
    }
}
