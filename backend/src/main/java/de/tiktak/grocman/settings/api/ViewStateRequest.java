package de.tiktak.grocman.settings.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Remembered state of a view (FM-SET "gemerkte Filter und Spalten", Q-UX-2).
 *
 * @param content any JSON object the client wants back later (filters, columns, sorting), at most 4000 characters as
 *     compact text; every string and property name must be storable text (no NUL, no unpaired surrogate)
 * @param version the {@code version} read before; {@code null} when nothing is stored (API-C-6)
 */
public record ViewStateRequest(
        @Schema(implementation = Object.class, types = "object", description = "Any JSON object of at most 4000 "
                + "characters, without repeated property names; returned as the same JSON value (numbers exact)")
        @JsonDeserialize(using = ExactJsonDeserializer.class) @NotNull JsonNode content,
        @Nullable Long version) {
}
