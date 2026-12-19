package de.tiktak.grocman.security.domain;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The endpoint requires one of these permissions (Q-SEC-5, API-C-11); otherwise 403 {@code FORBIDDEN} (or
 * {@code PASSWORD_CHANGE_REQUIRED}). Usually one: {@code @RequiresPermission(Permission.STOCK_READ)}; several mean
 * "any of": {@code @RequiresPermission({Permission.RECIPE_WRITE, Permission.MASTERDATA_WRITE})}. At least one,
 * no duplicates (ArchitectureTest). Every request-mapping method carries exactly one of {@code @RequiresPermission},
 * {@link AuthenticatedEndpoint}, {@link PublicEndpoint} (ArchitectureTest).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
// The template turns the array into "A,B"; split(',') makes it the varargs of hasAnyAuthority again.
@PreAuthorize("hasAnyAuthority('{value}'.split(','))")
public @interface RequiresPermission {

    /** Any one of them is enough. */
    Permission[] value();

    /**
     * Only with a web session, never with a personal access token: 403 {@code SESSION_REQUIRED} (Q-SEC-3), exactly as
     * {@link AuthenticatedEndpoint#sessionOnly()}. For the writes of the user administration (D15).
     */
    boolean sessionOnly() default false;
}
