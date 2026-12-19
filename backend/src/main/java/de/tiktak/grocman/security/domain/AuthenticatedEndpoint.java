package de.tiktak.grocman.security.domain;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The endpoint is open to every signed-in user, whatever the permissions (API-C-11). See {@link RequiresPermission}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("isAuthenticated() and ({allowPendingPasswordChange} or !hasAuthority('"
        + AuthenticatedUser.PASSWORD_CHANGE_PENDING + "'))")
public @interface AuthenticatedEndpoint {

    /**
     * Also callable while the user must change the password (W01.3). Only for {@code GET /me}, {@code PUT
     * /me/password}, {@code POST /auth/logout} and {@code DELETE /me/tokens/{id}} (the app's sign-out; allow-list in
     * ArchitectureTest).
     */
    boolean allowPendingPasswordChange() default false;

    /**
     * Only with a web session, never with a personal access token: 403 {@code SESSION_REQUIRED} (Q-SEC-3). For
     * {@code POST /me/tokens} and {@code POST /auth/pairing} (allow-list in ArchitectureTest), so that a leaked token
     * cannot mint credentials that outlive its own revocation; the OpenAPI
     * description then offers no bearer token for the operation. Checked once, in the filter chain
     * ({@code EndpointAccess}), not by method security. The session endpoints themselves (sign-in, sign-out) are
     * closed to tokens by the filter chain with the same answer and need no attribute.
     */
    boolean sessionOnly() default false;
}
