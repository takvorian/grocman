package de.tiktak.grocman.setting.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A setting as the API shows it (W23.1, W23.4, W23.5).
 *
 * @param key the setting key
 * @param type the value type
 * @param value the stored API value; {@code null} when none is stored, and always for secrets
 * @param defaultValue the API value of the default; {@code null} when there is none
 * @param allowedValues the values to choose from; empty when the type has no fixed list
 * @param enumName enum name of the labels {@code common.enum.<enumName>.<VALUE>}, {@code null} unless an enum type
 * @param secret whether the value is a secret (never returned)
 * @param stored whether a valid value is stored (for secrets: one that can be decrypted)
 * @param version version of the stored row; {@code null} when there is none (send it back when changing, API-C-6)
 * @param changeable whether the signed-in user may change it (its permission; always for the own settings)
 * @param destinationKeys for a secret bound to its destination: the settings that say where it is sent
 *     ({@link SettingDefinition#sentTo}); empty for every other setting
 */
public record SettingState(String key, SettingType type, @Nullable Object value, @Nullable Object defaultValue,
        List<String> allowedValues, @Nullable String enumName, boolean secret, boolean stored,
        @Nullable Long version, boolean changeable, List<String> destinationKeys) {
}
