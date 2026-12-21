package de.tiktak.grocman.common.config;

import de.tiktak.grocman.common.domain.StartupAttempts;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/** Beans for the start of the application. */
@Configuration(proxyBeanMethods = false)
public class StartupConfig {

    /** Bounded attempts for creating shipped data at start (Q-I18N-7), used by every {@code *Bootstrap}. */
    @Bean
    StartupAttempts startupAttempts(PlatformTransactionManager transactionManager) {
        return new StartupAttempts(transactionManager);
    }
}
