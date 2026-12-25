package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.common.api.Patch;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The settings of a service as an administrator enters them (FM-BC-6).
 *
 * @param contact {@code null}: the address of the project
 * @param address {@code null} for a shipped service
 * @param key absent: unchanged, {@code null}: none
 * @param headers the complete list
 * @param paths the complete list
 */
public record ProviderDraft(String name, boolean active, int timeoutSeconds, @Nullable String contact,
        @Nullable String address, Patch<String> key, List<Header> headers, List<Path> paths) {

    public ProviderDraft {
        headers = List.copyOf(headers);
        paths = List.copyOf(paths);
    }

    /** Without the key (Q-SEC-9). */
    @Override
    public String toString() {
        return "ProviderDraft[" + name + "]";
    }

    /** @param value absent: the stored value of the header of this name */
    public record Header(String name, Patch<String> value) {

        @Override
        public String toString() {
            return "Header[" + name + "]";
        }
    }

    public record Path(LookupField field, String path) {
    }
}
