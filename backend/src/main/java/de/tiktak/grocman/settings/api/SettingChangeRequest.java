package de.tiktak.grocman.settings.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * One setting to change (W23, API-C-6).
 *
 * @param key the setting key
 * @param value the new value in the JSON type of the setting; {@code null} resets it to the default (deletes a
 *     secret); absent leaves a secret unchanged and is an error for any other setting
 * @param version the {@code version} read with the setting; {@code null} only when it read none (never changed)
 */
public record SettingChangeRequest(
        @NotNull @Size(max = 100) String key,
        @Schema(implementation = Object.class, description = "JSON type depends on the setting's type; null resets to "
                + "the default; absent keeps a secret unchanged",
                types = {"string", "integer", "number", "boolean", "array", "null"})
        @JsonDeserialize(using = ExactJsonDeserializer.class) @Nullable JsonNode value,
        @Schema(description = "The version read with the setting, null when it had none") @Nullable Long version) {

    /** Without the value: it may be a secret. */
    @Override
    public String toString() {
        return "SettingChangeRequest[" + key + ", version " + version + "]";
    }
}
