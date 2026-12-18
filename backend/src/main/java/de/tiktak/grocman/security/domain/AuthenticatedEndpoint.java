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
        + AuthenticatedUser.PASSWORD_CHANGE_PENDING + "')) and !({sessionOnly} and authentication instanceof T("
        + "de.tiktak.grocman.security.domain.AccessTokenAuthentication))")
public @interface AuthenticatedEndpoint {

    /**
     * Also callable while the user must change the password (W01.3). Only for {@code GET /me}, {@code PUT
     * /me/password}, {@code POST /auth/logout} and {@code DELETE /me/tokens/{id}} (the app's sign-out; allow-list in
     * ArchitectureTest).
     */
    boolean allowPendingPasswordChange() default false;

    /**
     * Only with a web session, never with a personal access token: 403 {@code SESSION_REQUIRED} (Q-SEC-3). For
     * {@code POST /me/tokens}, so that a leaked token cannot mint tokens that outlive its own revocation, and for the
     * sign-out of the web session; the OpenAPI description then offers no bearer token for the operation.
     */
    boolean sessionOnly() default false;
}
