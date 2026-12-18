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
     * /me/password} and {@code POST /auth/logout} (allow-list in ArchitectureTest).
     */
    boolean allowPendingPasswordChange() default false;
}
