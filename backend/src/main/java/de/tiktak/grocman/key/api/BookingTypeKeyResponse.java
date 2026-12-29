package de.tiktak.grocman.key.api;

import de.tiktak.grocman.key.domain.ShippedKey;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * An active key offered for a booking type ({@link BookingTypeResponse}).
 *
 * @param shippedKey which key shipped with the application it is, whatever it is called now (FM-K-2); absent for a key
 *     the user made
 * @param isDefault the suggestion of the dialog when the key type is not required (FM-BK-4)
 */
public record BookingTypeKeyResponse(Long id, String name, String color,
        @Schema(description = "Which of the keys shipped with the application it is, whatever it is called now. "
                + "Absent: a key the user made.") @Nullable ShippedKey shippedKey,
        Boolean isDefault) {
}
