package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.notification.config.NotificationConfig;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import java.util.Map;
import org.assertj.core.util.Throwables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/** FM-SET: the environment gives the defaults of the mail server; a wrong one stops the start. */
class NotificationSettingsTest {

    /** As long as a part of a name may be. */
    private static final String LONG_LABEL =
            "a12345678ba12345678ba12345678ba12345678ba12345678ba12345678bc12";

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
    @ValueSource(strings = {"", "mailpit", "smtp.example.org", "smtp.example.org.", "mail_relay",
        "xn--mller-kva.example.org", LONG_LABEL + ".example.org", " mail.example.org\t", "0x7f.example.org",
        "192.168.1.5", "::1", "fd00::12", "::ffff:192.168.1.5"})
    void hosts(String host) {
        assertThat(new NotificationSettings(new SmtpEnvironment(host, null, null, null)).smtpHost().defaultValue())
                .isEqualTo(host.strip());
    }

    @ParameterizedTest // FM-SET
    @ValueSource(strings = {"smtp.example.org:587", "smtp://x", "a b", "-x", "a/b", "[::1]", "smtp\nx", "a..b", ".a",
        "a-.b", ":::", "1::2::3", "fe80::1%1", "999.1.1.1", "1.2.3", "0x7f000001", "127.0.0.0x1",
        "smtp.müller.example.org", LONG_LABEL + "x.example.org", "user:Smtp-S3cret-0815@smtp.example.org"})
    void noHosts_stopTheStart(String host) {
        assertThatThrownBy(() -> new NotificationSettings(new SmtpEnvironment(host, null, null, null)))
                .isInstanceOf(IllegalStateException.class).hasMessage("GROCMAN_SMTP_HOST must be the name or the "
                        + "IP address of the mail server, without port and protocol; other letters than a to z "
                        + "only in the ASCII form (xn--...)")
                .hasStackTraceContaining("HOST_NAME_INVALID")
                .satisfies(failure -> assertThat(Throwables.getStackTrace(failure)).doesNotContain("S3cret"));
    }

    @Test
    void impossiblePort_stopsTheStart() {
        assertThatThrownBy(() -> new NotificationSettings(new SmtpEnvironment(null, 70_000, null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("GROCMAN_SMTP_PORT must be a number from 1 to 65535");
    }

    @ParameterizedTest // FM-SET: what the administrator reads when the start stops
    @CsvSource({"GROCMAN_SMTP_HOST, smtp.example.org:587, GROCMAN_SMTP_HOST must be the name",
        "GROCMAN_SMTP_PORT, 0, GROCMAN_SMTP_PORT must be a number",
        "GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE, /missing.pem, GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE must name"})
    void invalidVariable_isNamed(String variable, String value, String message) {
        withEnvironment(Map.of(variable, value)).withBean(SmtpClient.class).run(context ->
                assertThat(context.getStartupFailure()).hasStackTraceContaining(message));
    }

    @ParameterizedTest // FM-SET: values the environment cannot be read as
    @CsvSource({"GROCMAN_SMTP_PORT, smtp", "GROCMAN_SMTP_SECURITY, SSL"})
    void unreadableVariable_isNamed(String variable, String value) {
        withEnvironment(Map.of(variable, value)).run(context -> {
            Throwable failure = context.getStartupFailure();
            while (!(failure instanceof BindException)) {
                failure = failure.getCause();
            }
            // what Spring Boot prints when the start stops
            assertThat(((BindException) failure).getProperty().getOrigin()).asString().contains(variable);
        });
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
