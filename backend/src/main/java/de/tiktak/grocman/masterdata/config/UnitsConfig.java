package de.tiktak.grocman.masterdata.config;

import de.tiktak.grocman.masterdata.domain.UnitsBootstrap;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the units of the master data module. */
@Configuration(proxyBeanMethods = false)
public class UnitsConfig {

    /** Shipped units and global conversions (FM-U-7, Q-I18N-7), after Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton unitsBootstrapAtStart(UnitsBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
