package de.tiktak.grocman.common.config;

import de.tiktak.grocman.common.domain.CurrentUserProvider;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.time.Clock;
import java.util.Optional;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Replaceable default beans of the common module. Registered as auto-configuration (see
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}) so that it is evaluated
 * after all application beans: a module replaces a default by declaring its own bean of the same type.
 */
@AutoConfiguration
public class CommonDefaultsConfig {

    /** The only source of the current time; never call {@code now()} without it (ArchUnit). */
    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** No users yet: every change is recorded as made by the system. Replaced by the security module. */
    @Bean
    @ConditionalOnMissingBean
    CurrentUserProvider currentUserProvider() {
        return Optional::empty;
    }

    /** Shipped texts from the property files. Replaced by the i18n module (texts in the database). */
    @Bean
    @ConditionalOnMissingBean
    MessageResolver messageResolver() {
        return new PropertiesMessageResolver();
    }
}
