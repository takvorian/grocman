package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.BarcodeProvider;
import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.api.Patch;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A new freely configured barcode service (FM-BC-6). */
public record BarcodeProviderCreateRequest(
        @Schema(description = "Name shown to the users. " + NameLength.RULE)
        @NotNull @Size(max = BarcodeProvider.NAME_MAX_LENGTH) String name,
        @NotNull Boolean active,
        @Schema(description = "Time limit for an answer, in seconds.")
        @NotNull @Min(BarcodeProvider.MIN_TIMEOUT_SECONDS) @Max(BarcodeProvider.MAX_TIMEOUT_SECONDS)
        Integer timeoutSeconds,
        @Schema(description = "Contact sent to the service in the User-Agent, printable ASCII; without it the address "
                + "of the GrocMan project.")
        @Size(max = BarcodeProvider.CONTACT_MAX_LENGTH) @Nullable String contact,
        @Schema(description = "http or https address with {barcode} and, if the service wants its key in the "
                + "address, {key}, both after the host.", example = "https://api.example.org/products/{barcode}")
        @Size(max = BarcodeProvider.ADDRESS_MAX_LENGTH) @Nullable String address,
        @Schema(description = "The key for {key}, printable ASCII; stored encrypted and never returned.")
        Patch<@Size(max = BarcodeProvider.SECRET_MAX_LENGTH) String> key,
        @Schema(description = "The complete list of headers.")
        @Size(max = BarcodeProvider.MOST_HEADERS) @Nullable List<@NotNull @Valid ProviderHeaderRequest> headers,
        @Schema(description = "The complete list of paths, NAME among them.")
        @Size(max = BarcodeProvider.MOST_PATHS) @Nullable List<@NotNull @Valid ProviderPathRequest> paths) {

    /** Without the key (Q-SEC-9). */
    @Override
    public String toString() {
        return "BarcodeProviderCreateRequest[" + name + "]";
    }
}
