package de.tiktak.grocman.setting.domain;

import java.util.Optional;

/** The global settings of one moment ({@link SettingsService#view()}): a change made meanwhile does not show. */
public final class SettingsView {

    private final SettingsSnapshot snapshot;
    private final SecretCipher cipher;

    SettingsView(SettingsSnapshot snapshot, SecretCipher cipher) {
        this.snapshot = snapshot;
        this.cipher = cipher;
    }

    /** The value of a global, non-secret setting: the stored one or the default. */
    public <T> T value(SettingDefinition<T> definition) {
        SettingsService.requireScope(definition, SettingScope.GLOBAL);
        if (definition.isSecret()) {
            throw new IllegalArgumentException("Read secrets with secret(): " + definition.key());
        }
        T defaultValue = definition.defaultValue();
        return snapshot.globalValue(definition.key()).map(definition.codec()::parse).orElse(defaultValue);
    }

    /** The plaintext of a secret setting (Q-SEC-9); empty when none is stored or it cannot be decrypted. */
    public Optional<String> secret(SettingDefinition<String> definition) {
        if (!definition.isSecret()) {
            throw new IllegalArgumentException("Not a secret: " + definition.key());
        }
        return snapshot.globalValue(definition.key()).flatMap(value -> cipher.decrypt(value, definition.key()));
    }
}
