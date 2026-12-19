package de.tiktak.grocman.keys.config;

import de.tiktak.grocman.keys.domain.KeysBootstrap;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the keys module. */
@Configuration(proxyBeanMethods = false)
public class KeysConfig {

    /** Shipped key types and keys (FM-K-2, FM-K-4, Q-I18N-7), after Liquibase and before requests are served. */
    @Bean
    SmartInitializingSingleton keysBootstrapAtStart(KeysBootstrap bootstrap) {
        return bootstrap::initialize;
    }
}
