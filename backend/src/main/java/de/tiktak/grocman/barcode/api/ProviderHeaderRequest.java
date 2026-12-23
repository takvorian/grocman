package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.BarcodeProvider;
import de.tiktak.grocman.barcode.domain.StoredHeader;
import de.tiktak.grocman.common.api.Patch;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A request header of a configured service (FM-BC-6). Its value is a secret (Q-SEC-9). */
public record ProviderHeaderRequest(
        @NotNull @Size(max = StoredHeader.NAME_MAX_LENGTH) String name,
        @Schema(description = "Printable ASCII. Absent: the stored value of the header of this name stays.")
        Patch<@NotNull @Size(max = BarcodeProvider.SECRET_MAX_LENGTH) String> value) {

    /** Without the value (Q-SEC-9). */
    @Override
    public String toString() {
        return "ProviderHeaderRequest[" + name + "]";
    }
}
