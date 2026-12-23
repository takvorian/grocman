package de.tiktak.grocman.barcode.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A service of the barcode lookup and its settings, without its secrets (Q-SEC-9). */
public record BarcodeProviderResponse(Long id, Long version, String name,
        @Schema(description = "Identifier of a shipped service, absent for a configured one. A shipped service cannot "
                + "be deleted; only active, timeoutSeconds, contact and, if needsKey, key can change.")
        @Nullable String service,
        Boolean active, Integer sortOrder, Integer timeoutSeconds,
        @Schema(description = "The entered contact, absent for that of the project.")
        @Nullable String contact,
        @Schema(description = "What the service really gets as contact.") String contactUsed,
        @Nullable String address,
        @Schema(description = "Whether the service answers only with a key.") Boolean needsKey,
        Boolean keyStored,
        @Schema(description = "Names of the stored headers; their values are never returned.")
        List<String> headerNames,
        List<ProviderPathResponse> paths, @Nullable LicenceResponse dataLicence,
        @Nullable LicenceResponse pictureLicence) {
}
