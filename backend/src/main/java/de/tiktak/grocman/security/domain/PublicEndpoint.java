package de.tiktak.grocman.security.domain;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The endpoint needs no sign-in (Q-SEC-1): it is opened in the filter chain as well. Only for the methods on the
 * allow-list in ArchitectureTest (sign-in, texts of the sign-in page, APK download). State-changing public endpoints
 * still need the CSRF token. See {@link RequiresPermission}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("permitAll()")
public @interface PublicEndpoint {
}
