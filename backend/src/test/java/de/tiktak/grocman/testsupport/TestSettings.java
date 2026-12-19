package de.tiktak.grocman.testsupport;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.settings.domain.SettingCodecs;
import de.tiktak.grocman.settings.domain.SettingDefinition;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Test-only setting definitions (FM-SET): one per value type, a secret (Q-SEC-9, no real secret setting exists in M0),
 * one that needs another permission, a per-user one. Add with {@code @Import(TestSettings.class)}; the keys exist only
 * in contexts that import this class (elsewhere their rows are ignored with a WARN).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSettings {

    public static final SettingDefinition<String> TEXT = SettingDefinition
            .global("test.text", SettingCodecs.text(20), "default text");
    public static final SettingDefinition<Long> INTEGER = SettingDefinition
            .global("test.integer", SettingCodecs.integer(1, 100), 10L);
    public static final SettingDefinition<BigDecimal> DECIMAL = SettingDefinition
            .global("test.decimal", SettingCodecs.decimal(BigDecimal.ZERO, new BigDecimal("99.99"), 2),
                    new BigDecimal("1.5"));
    public static final SettingDefinition<Boolean> FLAG = SettingDefinition
            .global("test.flag", SettingCodecs.bool(), Boolean.FALSE);
    public static final SettingDefinition<String> CHOICE = SettingDefinition
            .global("test.choice", SettingCodecs.choice("STARTTLS", "SSL", "NONE"), "STARTTLS");
    public static final SettingDefinition<Set<ChronoUnit>> UNITS = SettingDefinition
            .global("test.units", SettingCodecs.enumSet(ChronoUnit.class), Set.of(ChronoUnit.DAYS));
    public static final SettingDefinition<LocalTime> TIME = SettingDefinition
            .global("test.time", SettingCodecs.timeOfDay(), LocalTime.of(7, 0));
    /** Readable and changeable with MASTERDATA_WRITE instead of SETTINGS_ADMIN. */
    public static final SettingDefinition<Long> MASTERDATA_LIMIT = SettingDefinition
            .global("test.masterdataLimit", SettingCodecs.integer(0, 9), 1L).changeableWith(Permission.MASTERDATA_WRITE);
    public static final SettingDefinition<String> SECRET = SettingDefinition.secret("test.apiKey", 200);
    public static final SettingDefinition<Long> USER_NUMBER = SettingDefinition
            .perUser("test.userNumber", SettingCodecs.integer(0, 1000), 5L);
    /** Only for the parallel writers, so that they never disturb the others. */
    public static final SettingDefinition<Long> COUNTER_A = SettingDefinition
            .global("test.counterA", SettingCodecs.integer(0, 1_000_000), 0L);
    public static final SettingDefinition<Long> COUNTER_B = SettingDefinition
            .global("test.counterB", SettingCodecs.integer(0, 1_000_000), 0L);

    @Bean
    SettingDefinition<String> testText() {
        return TEXT;
    }

    @Bean
    SettingDefinition<Long> testInteger() {
        return INTEGER;
    }

    @Bean
    SettingDefinition<BigDecimal> testDecimal() {
        return DECIMAL;
    }

    @Bean
    SettingDefinition<Boolean> testFlag() {
        return FLAG;
    }

    @Bean
    SettingDefinition<String> testChoice() {
        return CHOICE;
    }

    @Bean
    SettingDefinition<Set<ChronoUnit>> testUnits() {
        return UNITS;
    }

    @Bean
    SettingDefinition<LocalTime> testTime() {
        return TIME;
    }

    @Bean
    SettingDefinition<Long> testMasterdataLimit() {
        return MASTERDATA_LIMIT;
    }

    @Bean
    SettingDefinition<String> testSecret() {
        return SECRET;
    }

    @Bean
    SettingDefinition<Long> testUserNumber() {
        return USER_NUMBER;
    }

    @Bean
    SettingDefinition<Long> testCounterA() {
        return COUNTER_A;
    }

    @Bean
    SettingDefinition<Long> testCounterB() {
        return COUNTER_B;
    }
}
