package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.security.domain.AccessToken;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /api/v1/auth/pairing/redeem} (API-AUTH, A01.1).
 *
 * @param code the pairing code from the QR code
 * @param deviceName name of the token, shown in the list of tokens (free text, at most 100 characters)
 */
public record PairingRedeemRequest(@NotNull String code,
        @Schema(maxLength = AccessToken.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String deviceName) {

    /** Never prints the code (logs, exception messages). */
    @Override
    public String toString() {
        return "PairingRedeemRequest[code=***, deviceName=" + deviceName + "]";
    }
}
