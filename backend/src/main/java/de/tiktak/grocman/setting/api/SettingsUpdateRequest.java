package de.tiktak.grocman.setting.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Several settings changed together, all or nothing (W23, Q-NF-3).
 *
 * @param settings the changes; errors refer to {@code settings[i].key}, {@code settings[i].value}
 *     and {@code settings[i].version}
 */
public record SettingsUpdateRequest(@NotNull List<@NotNull @Valid SettingChangeRequest> settings) {

    /** How the answers of both endpoints name the entries, for the contract (M1-B0 (9)). */
    static final String ERRORS = "A 400 names the invalid entries in errors (settings[i].key, settings[i].value). A 409 "
            + "CONCURRENT_MODIFICATION always names entries (settings[i].version): those whose version is outdated or, "
            + "when another request changed a setting at the same moment, every entry of this request whose value it "
            + "would have changed. The 400 comes first: with invalid and outdated entries in one request only the "
            + "invalid ones are named, the outdated ones with the next attempt.";
}
