package de.tiktak.grocman.settings.config;

import de.tiktak.grocman.settings.domain.ColorScheme;
import de.tiktak.grocman.settings.domain.GeneralSettings;
import de.tiktak.grocman.settings.domain.SecretCipher;
import de.tiktak.grocman.settings.domain.SettingDefinition;
import de.tiktak.grocman.settings.domain.SettingsService;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.Currency;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Wiring of the settings module: the key for secrets, the module's own settings, the snapshot at start. */
@Configuration(proxyBeanMethods = false)
public class SettingsConfig {

    private static final String DEVELOPMENT_PROFILE = "dev";

    /** Q-SEC-9: refuses to start without a usable {@code GROCMAN_SECRET_KEY}. */
    @Bean
    SecretCipher secretCipher(@Value("${grocman.settings.secret-key:}") String secretKey, Environment environment) {
        return SecretCipher.forConfiguredKey(secretKey, environment.matchesProfiles(DEVELOPMENT_PROFILE));
    }

    @Bean
    SettingDefinition<ZoneId> timeZoneSetting() {
        return GeneralSettings.TIME_ZONE;
    }

    @Bean
    SettingDefinition<Currency> currencySetting() {
        return GeneralSettings.CURRENCY;
    }

    @Bean
    SettingDefinition<DayOfWeek> weekStartSetting() {
        return GeneralSettings.WEEK_START;
    }

    @Bean
    SettingDefinition<ColorScheme> colorSchemeSetting() {
        return GeneralSettings.COLOR_SCHEME;
    }

    @Bean
    SettingDefinition<ColorScheme> userColorSchemeSetting() {
        return GeneralSettings.USER_COLOR_SCHEME;
    }

    /** After Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton settingsSnapshotAtStart(SettingsService settings) {
        return settings::loadAtStart;
    }
}
