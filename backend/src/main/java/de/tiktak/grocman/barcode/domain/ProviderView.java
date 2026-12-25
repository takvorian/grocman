package de.tiktak.grocman.barcode.domain;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A service with its settings, never with its secrets (Q-SEC-9).
 *
 * @param service identifier of the shipped service, {@code null} for a configured one
 * @param needsKey whether it answers only with a key
 * @param keyStored whether a key is stored and can still be decrypted
 * @param headers their values are never shown
 */
public record ProviderView(long id, long version, String name, @Nullable String service, boolean active,
        int sortOrder, int timeoutSeconds, @Nullable String contact, @Nullable String address, boolean needsKey,
        boolean keyStored, List<Header> headers, Map<LookupField, String> paths, @Nullable Licence dataLicence,
        @Nullable Licence pictureLicence) {

    /** @param valueStored {@code false}: the value can no longer be decrypted and must be entered again */
    public record Header(String name, boolean valueStored) {
    }
}
