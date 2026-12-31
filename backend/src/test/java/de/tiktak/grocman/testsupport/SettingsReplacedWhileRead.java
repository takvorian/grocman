package de.tiktak.grocman.testsupport;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import de.tiktak.grocman.setting.domain.SecretCipher;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import de.tiktak.grocman.setting.domain.SettingRegistry;
import de.tiktak.grocman.setting.domain.SettingScope;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.domain.StoredSetting;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Q-SEC-9: real settings that somebody replaces at the worst moment, right after the first call of the
 * {@link SettingsService} has got its answer. Code that asks the service more than once for settings that belong
 * together (a secret and where it is sent) gets a mixture and fails its test.
 */
public final class SettingsReplacedWhileRead {

    private SettingsReplacedWhileRead() {
    }

    /**
     * @param before canonical values by definition, secrets in plain text
     * @param after the values that replace them
     */
    public static SettingsService of(Map<SettingDefinition<?>, String> before,
            Map<SettingDefinition<?>, String> after) {
        SecretCipher cipher = SecretCipher.forConfiguredKey("unit-test-key-0123456789abcdefghij", false);
        SettingRepository repository = mock(SettingRepository.class);
        SettingsService real = new SettingsService(repository, new SettingRegistry(before.keySet()), cipher);
        store(repository, before, cipher);
        real.loadAtStart();
        AtomicBoolean replaced = new AtomicBoolean();
        return mock(SettingsService.class, withSettings().spiedInstance(real).defaultAnswer(call -> {
            Object answer = call.callRealMethod();
            if (!replaced.getAndSet(true)) {
                store(repository, after, cipher);
                real.loadAtStart();
            }
            return answer;
        }));
    }

    private static void store(SettingRepository repository, Map<SettingDefinition<?>, String> values,
            SecretCipher cipher) {
        List<StoredSetting> rows = values.entrySet().stream().map(entry -> {
            SettingDefinition<?> definition = entry.getKey();
            String value = definition.isSecret() ? cipher.encrypt(entry.getValue(), definition.key())
                    : entry.getValue();
            return new StoredSetting(definition.key(), value, SettingScope.GLOBAL, null);
        }).toList();
        doReturn(rows).when(repository).findAllStored(anyString());
    }
}
