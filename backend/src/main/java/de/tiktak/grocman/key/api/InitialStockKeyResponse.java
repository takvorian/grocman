package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.key.domain.InitialStockKey;
import de.tiktak.grocman.key.domain.ShippedKey;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** The key initial stock gets by itself when it is booked as this booking type (FM-P-6, W05.4). */
public record InitialStockKeyResponse(
        @Schema(description = "Which shipped key it is, whatever it is called now.") ShippedKey shippedKey,
        @Schema(description = "OFFERED: createProduct books with it when initialStockBooking names no keyId. INACTIVE "
                + "(deactivated), OTHER_BOOKING_TYPE (its key type belongs to other booking types now) or DELETED: "
                + "createProduct takes no key in its place, not the default one either. It then books without a key, "
                + "or, when required is true, answers 400 REQUIRED on initialStockBooking.keyId.")
        InitialStockKey.State state,
        @Schema(description = "The key as it is called now; absent when it was deleted.") @Nullable Ref key) {
}
