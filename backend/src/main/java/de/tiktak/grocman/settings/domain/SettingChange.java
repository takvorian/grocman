package de.tiktak.grocman.settings.domain;

import org.jspecify.annotations.Nullable;

/**
 * One requested change of a setting (W23, FM-SET).
 *
 * @param key the setting key
 * @param valuePresent whether the request contained a value at all; an absent value leaves a secret unchanged and is
 *     an error for every other setting
 * @param value the new API value ({@code String}, {@code BigInteger}, {@code BigDecimal}, {@code Boolean},
 *     {@code List<String>}); {@code null} resets the setting to its default (deletes a secret)
 * @param version the version the client read; {@code null} when no value was stored (API-C-6)
 */
public record SettingChange(String key, boolean valuePresent, @Nullable Object value, @Nullable Long version) {

    /** Without the value: it may be a secret. */
    @Override
    public String toString() {
        return "SettingChange[" + key + ", version " + version + "]";
    }
}
