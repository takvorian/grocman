package de.tiktak.grocman.barcode.domain;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

/**
 * What a provider needs for a request besides the barcode: its settings, filled in by the administrator.
 *
 * @param userAgent names the application, its version and a contact (D34); send it with every request
 * @param timeout FM-BC-3
 * @param key the stored key in plain text, {@code null} when there is none
 */
public record ProviderAccess(String userAgent, Duration timeout, @Nullable String key) {

    /** Without the key (Q-SEC-9). */
    @Override
    public String toString() {
        return "ProviderAccess[" + userAgent + ", " + timeout + "]";
    }
}
