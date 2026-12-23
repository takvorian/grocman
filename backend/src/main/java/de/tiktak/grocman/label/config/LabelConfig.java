package de.tiktak.grocman.label.config;

import de.tiktak.grocman.label.domain.LabelFormatsBootstrap;
import de.tiktak.grocman.label.domain.LabelSettings;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the label module: its setting and its shipped formats. */
@Configuration(proxyBeanMethods = false)
public class LabelConfig {

    @Bean
    SettingDefinition<Long> defaultLabelFormatSetting() {
        return LabelSettings.DEFAULT_FORMAT;
    }

    /** Shipped label formats (FM-QR-5, Q-I18N-7), after Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton labelFormatsBootstrapAtStart(LabelFormatsBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
