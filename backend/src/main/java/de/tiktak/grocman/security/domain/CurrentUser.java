package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.CurrentUserProvider;
import java.util.Optional;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * The user of the current request. Replaces the default {@link CurrentUserProvider} of {@code common}, so the audit
 * columns name the real user (Q-SEC-10); outside a request (start-up, jobs) there is none ({@code null} = system).
 */
@Component
public class CurrentUser implements CurrentUserProvider {

    /** The signed-in user, if any. */
    public Optional<AuthenticatedUser> get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user
                ? Optional.of(user)
                : Optional.empty();
    }

    /**
     * The signed-in user; for endpoints that require one.
     *
     * @throws AuthenticationCredentialsNotFoundException (401) when nobody is signed in
     */
    public AuthenticatedUser require() {
        return get().orElseThrow(() -> new AuthenticationCredentialsNotFoundException("No user is signed in"));
    }

    /** The access token the current request was authenticated with; empty for a web session or no sign-in. */
    public Optional<Long> accessTokenId() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof AccessTokenAuthentication token
                ? Optional.of(token.getTokenId())
                : Optional.empty();
    }

    @Override
    public Optional<Long> currentUserId() {
        return get().map(AuthenticatedUser::id);
    }
}
