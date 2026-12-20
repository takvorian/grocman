package de.tiktak.grocman.settings.api;

import com.fasterxml.jackson.annotation.JsonRawValue;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Remembered state of a view of the signed-in user (FM-SET, Q-UX-2).
 *
 * @param viewKey the key the client chose
 * @param content the JSON object as stored; absent when nothing is stored
 * @param version send it back when changing or deleting (API-C-6); absent when nothing is stored, then a change
 *     sends no version
 */
public record ViewStateResponse(
        String viewKey,
        @Schema(implementation = Object.class, types = "object", description = "The JSON object as stored; absent "
                + "when nothing is stored") @JsonRawValue @Nullable String content,
        @Schema(description = "Absent when nothing is stored: then PUT sends no version") @Nullable Long version) {
}
