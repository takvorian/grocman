package de.tiktak.grocman.settings.api;

import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Remembered state of a view of the signed-in user (FM-SET, Q-UX-2).
 *
 * @param viewKey the key the client chose
 * @param content the JSON object as stored
 * @param version send it back when changing or deleting (API-C-6)
 */
public record ViewStateResponse(
        String viewKey,
        @Schema(implementation = Object.class, types = "object", description = "The JSON object as stored") @JsonRawValue String content,
        long version) {
}
