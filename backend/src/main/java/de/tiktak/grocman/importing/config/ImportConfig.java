package de.tiktak.grocman.importing.config;

import de.tiktak.grocman.importing.domain.GrocySettings;
import de.tiktak.grocman.importing.domain.ImportRunLog;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the import: its settings, and the runs a stop of the application has cut off (FM-IMP-5). */
@Configuration(proxyBeanMethods = false)
public class ImportConfig {

    @Bean
    SettingDefinition<String> grocyAddressSetting() {
        return GrocySettings.ADDRESS;
    }

    @Bean
    SettingDefinition<String> grocyApiKeySetting() {
        return GrocySettings.API_KEY;
    }

    @Bean
    SmartInitializingSingleton interruptedImportsAtStart(ImportRunLog log) {
        return log::interruptLeftOvers;
    }
}
