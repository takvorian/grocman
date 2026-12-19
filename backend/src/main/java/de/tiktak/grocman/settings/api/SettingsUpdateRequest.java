package de.tiktak.grocman.settings.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Several settings changed together, all or nothing (W23, Q-NF-3).
 *
 * @param settings the changes; errors refer to {@code settings[i].key} and {@code settings[i].value}
 */
public record SettingsUpdateRequest(@NotNull List<@NotNull @Valid SettingChangeRequest> settings) {
}
