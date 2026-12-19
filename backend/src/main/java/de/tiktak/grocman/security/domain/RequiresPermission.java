package de.tiktak.grocman.security.domain;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The endpoint requires this permission (Q-SEC-5, API-C-11); otherwise 403 {@code FORBIDDEN} (or
 * {@code PASSWORD_CHANGE_REQUIRED}). Every request-mapping method carries exactly one of {@code @RequiresPermission},
 * {@link AuthenticatedEndpoint}, {@link PublicEndpoint} (ArchitectureTest).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('{value}')")
public @interface RequiresPermission {

    Permission value();

    /**
     * Only with a web session, never with a personal access token: 403 {@code SESSION_REQUIRED} (Q-SEC-3), exactly as
     * {@link AuthenticatedEndpoint#sessionOnly()}. For endpoints that mint credentials ({@code POST /users/{id}/tokens}).
     */
    boolean sessionOnly() default false;
}
