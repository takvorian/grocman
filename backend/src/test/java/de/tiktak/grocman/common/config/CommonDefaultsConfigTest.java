package de.tiktak.grocman.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.CurrentUserProvider;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The default beans of common exist and are replaced by a module's own bean (security, i18n). */
class CommonDefaultsConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CommonDefaultsConfig.class));

    @Test
    void defaults_areUtcClockSystemUserAndPropertyTexts() {
        runner.run(context -> {
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneOffset.UTC);
            assertThat(context.getBean(CurrentUserProvider.class).currentUserId()).isEmpty();
            assertThat(context.getBean(MessageResolver.class)).isInstanceOf(PropertiesMessageResolver.class);
        });
    }

    @Test
    void moduleBeans_replaceTheDefaults() {
        runner.withUserConfiguration(ModuleBeans.class).run(context -> {
            assertThat(context).hasSingleBean(Clock.class).hasSingleBean(CurrentUserProvider.class)
                    .hasSingleBean(MessageResolver.class);
            assertThat(context.getBean(CurrentUserProvider.class).currentUserId()).contains(42L);
            assertThat(context.getBean(MessageResolver.class).resolve("k", Locale.ENGLISH)).isEqualTo("db");
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class ModuleBeans {

        @Bean
        Clock fixedClock() {
            return Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        }

        @Bean
        CurrentUserProvider securityUserProvider() {
            return () -> Optional.of(42L);
        }

        @Bean
        MessageResolver databaseMessageResolver() {
            return new MessageResolver() {
                @Override
                public String resolve(String key, Locale locale, Object... args) {
                    return "db";
                }

                @Override
                public Set<Locale> supportedLocales() {
                    return Set.of(FALLBACK_LOCALE);
                }

                @Override
                public Locale defaultLocale() {
                    return FALLBACK_LOCALE;
                }
            };
        }
    }
}
