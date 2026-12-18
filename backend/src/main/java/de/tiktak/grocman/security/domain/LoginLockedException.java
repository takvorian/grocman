package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import java.io.Serial;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** 429 {@code LOGIN_LOCKED} with {@code Retry-After} in seconds (Q-SEC-4). */
public class LoginLockedException extends GrocmanException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long retryAfterSeconds;

    /** @param remainingLock time until the lock ends; rounded up to whole seconds, at least one */
    public LoginLockedException(Duration remainingLock) {
        super(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.LOGIN_LOCKED);
        long seconds = remainingLock.toSeconds() + (remainingLock.toNanosPart() > 0 ? 1 : 0);
        this.retryAfterSeconds = Math.max(1, seconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    @Override
    public HttpHeaders getHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        return headers;
    }
}
