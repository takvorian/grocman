package de.tiktak.grocman.setting.api;

import de.tiktak.grocman.setting.domain.SettingType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A setting (W23.1, W23.4, W23.5, API-BASE {@code /settings}).
 *
 * @param key the setting key, {@code <group>.<name>}
 * @param type the value type; it decides the JSON type of {@code value} and {@code defaultValue}
 * @param value the stored value; absent when none is stored (the default applies), always absent for
 *     secrets
 * @param defaultValue the default; absent when there is none
 * @param allowedValues the values to choose from (CHOICE, ENUM, ENUM_SET, and sorted the time zones of TIME_ZONE and
 *     the currency codes of CURRENCY); absent otherwise
 * @param enumName for ENUM and ENUM_SET: labels are {@code common.enum.<enumName>.<VALUE>}
 * @param secret the value is a secret: written only, never returned (Q-SEC-9)
 * @param stored a valid value is stored (for secrets: one that can be decrypted)
 * @param version version of the setting's row; absent only when the setting was never changed. A reset keeps
 *     the row and its version, so it may be set while {@code stored} is false. Send it back when changing.
 */
public record SettingResponse(
        String key,
        SettingType type,
        @Schema(description = "JSON type depends on type: string, integer, number, boolean or array of strings",
                types = {"string", "integer", "number", "boolean", "array"}) @Nullable Object value,
        @Schema(description = "Same JSON type as value",
                types = {"string", "integer", "number", "boolean", "array"}) @Nullable Object defaultValue,
        @Nullable List<String> allowedValues,
        @Nullable String enumName,
        boolean secret,
        boolean stored,
        @Schema(description = "Version of the setting's row, absent only when it was never changed; "
                + "kept across resets; send it back unchanged") @Nullable Long version,
        @Schema(description = "Whether the signed-in user may change it: holds the setting's permission (global "
                + "settings), always true for the own settings. A change without it is 403.") boolean changeable,
        @Schema(description = "Only for a secret that is bound to where it is sent (Q-SEC-9): the keys of the settings "
                + "that name its destination. While the secret is stored, a change of one of them is 400 "
                + "STORED_SECRET_BOUND unless the same request sets or deletes the secret. Absent for every other "
                + "setting.") @Nullable List<String> destinationKeys) {
}
