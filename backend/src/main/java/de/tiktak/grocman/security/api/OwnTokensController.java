package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.security.domain.AccessTokenService;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.IssuedAccessToken;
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

/** The signed-in user's own personal access tokens (API-AUTH {@code /me/tokens}, Q-SEC-3, W23.5). */
@RestController
@RequestMapping(OwnTokensController.BASE_PATH)
@Tag(name = "auth")
public class OwnTokensController {

    static final String BASE_PATH = "/api/v1/me/tokens";

    private final CurrentUser currentUser;
    private final AccessTokenService accessTokens;
    private final AccessTokenMapper mapper;

    public OwnTokensController(CurrentUser currentUser, AccessTokenService accessTokens, AccessTokenMapper mapper) {
        this.currentUser = currentUser;
        this.accessTokens = accessTokens;
        this.mapper = mapper;
    }

    /** Where a token can be revoked; the {@code Location} of a created token. */
    static URI location(long tokenId) {
        return UriComponentsBuilder.fromPath(BASE_PATH).pathSegment(Long.toString(tokenId)).build().toUri();
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(summary = "The own access tokens: name, created, last used, expiry; never the token itself",
            description = "current marks the token of this request. Expired tokens are listed until revoked.")
    @SortableFields({"name", "createdAt", "lastUsedAt", "expiresAt", "id"})
    public PageResponse<AccessTokenResponse> listOwnTokens(@ParameterObject PageQuery query) {
        AuthenticatedUser user = currentUser.require();
        return PageResponse.of(accessTokens.listOwn(user.id(), currentUser.accessTokenId().orElse(null),
                Paging.toPageable(query)), mapper::toResponse);
    }

    @PostMapping
    @AuthenticatedEndpoint(sessionOnly = true)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an access token for a script; the token is shown only in this answer",
            description = "Only with a web session: with an access token 403 SESSION_REQUIRED, so that a leaked token "
                    + "cannot create tokens that outlive its own revocation. expiresAt must lie in the future "
                    + "(400 NOT_IN_FUTURE); without it the token does not expire.")
    public ResponseEntity<IssuedTokenResponse> createOwnToken(@Valid @RequestBody AccessTokenRequest request) {
        IssuedAccessToken issued = accessTokens.createOwn(currentUser.require().id(), request.name(),
                request.expiresAt());
        return ResponseEntity.created(location(issued.info().id()))
                .body(new IssuedTokenResponse(issued.token(), mapper.toResponse(issued.info())));
    }

    @DeleteMapping("/{id}")
    @AuthenticatedEndpoint(allowPendingPasswordChange = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke an own access token, also the one of this request (the app's sign-out)",
            description = "With a web session or an access token, also before a forced password change. 404 for an "
                    + "unknown token or a token of another user. Needs no version: the version of a token changes "
                    + "whenever its use is recorded.")
    public void revokeOwnToken(@PathVariable Long id) {
        accessTokens.revokeOwn(currentUser.require().id(), id);
    }
}
