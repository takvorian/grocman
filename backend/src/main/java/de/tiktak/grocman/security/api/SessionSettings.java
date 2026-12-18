package de.tiktak.grocman.security.api;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Idle timeouts of web sessions (Q-SEC-2, D6), configured in one place: {@code grocman.security.session} in
 * {@code application.yaml}.
 *
 * @param idleTimeout without "stay signed in"; the cookie ends with the browser session
 * @param rememberMeIdleTimeout with "stay signed in"; the cookie is persistent
 */
@ConfigurationProperties("grocman.security.session")
public record SessionSettings(Duration idleTimeout, Duration rememberMeIdleTimeout) {
}
