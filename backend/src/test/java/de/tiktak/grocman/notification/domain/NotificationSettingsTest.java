package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.notification.config.NotificationConfig;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/** FM-SET: the environment gives the defaults of the mail server; a wrong one stops the start. */
class NotificationSettingsTest {

    @Test // FM-SET: the variables of the Compose files, as the container passes them
    void environment_givesTheDefaults() {
        withEnvironment(Map.of("GROCMAN_SMTP_HOST", "mailpit", "GROCMAN_SMTP_PORT", "1025", "GROCMAN_SMTP_SECURITY",
                "NONE")).run(context -> {
                    NotificationSettings settings = context.getBean(NotificationSettings.class);
                    assertThat(settings.smtpHost().defaultValue()).isEqualTo("mailpit");
                    assertThat(settings.smtpPort().defaultValue()).isEqualTo(1025L);
                    assertThat(settings.smtpSecurity().defaultValue()).isEqualTo(SmtpSecurity.NONE);
                });
    }

    @Test // FM-SET: an empty variable is an absent one
    void emptyVariables_leaveTheUsualDefaults() {
        withEnvironment(Map.of("GROCMAN_SMTP_HOST", "", "GROCMAN_SMTP_PORT", "", "GROCMAN_SMTP_SECURITY", ""))
                .run(context -> {
                    NotificationSettings settings = context.getBean(NotificationSettings.class);
                    assertThat(settings.smtpHost().defaultValue()).isEmpty();
                    assertThat(settings.smtpPort().defaultValue()).isEqualTo(587L);
                    assertThat(settings.smtpSecurity().defaultValue()).isEqualTo(SmtpSecurity.STARTTLS);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "mailpit", "smtp.example.org", "smtp.example.org.", "mail_relay", "192.168.1.5", "::1",
        "fd00::12", "::ffff:192.168.1.5"})
    void hosts(String host) {
        assertThat(new NotificationSettings(new SmtpDefaults(host, null, null)).smtpHost().defaultValue())
                .isEqualTo(host);
    }

    @ParameterizedTest // FM-SET
    @ValueSource(strings = {"smtp.example.org:587", "smtp://x", "a b", "-x", "a/b", "[::1]", "smtp\nx"})
    void noHosts_stopTheStart(String host) {
        assertThatThrownBy(() -> new NotificationSettings(new SmtpDefaults(host, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("notifications.smtpHost")
                .hasMessageContaining("HOST_NAME_INVALID");
    }

    @Test
    void impossiblePort_stopsTheStart() {
        assertThatThrownBy(() -> new NotificationSettings(new SmtpDefaults(null, 70_000, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("notifications.smtpPort");
    }

    @Test // FM-SET: every declared setting reaches the registry, for each event its channels
    void everyDefinition_isABean() {
        withEnvironment(Map.of()).run(context -> assertThat(context.getBeansOfType(SettingDefinition.class).values())
                .extracting(definition -> definition.key()).doesNotHaveDuplicates()
                .hasSize(11 + NotificationType.values().length));
    }

    private static ApplicationContextRunner withEnvironment(Map<String, Object> variables) {
        return new ApplicationContextRunner().withUserConfiguration(NotificationConfig.class)
                .withBean(NotificationSettings.class)
                .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables)));
    }
}
