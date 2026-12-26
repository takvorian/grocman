package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Defaults of the connection to the mail server from the environment ({@code GROCMAN_SMTP_HOST},
 * {@code GROCMAN_SMTP_PORT}, {@code GROCMAN_SMTP_SECURITY}), so that a stack can name the mail server beside it
 * ({@code deploy/docker-compose.dev.yml}: Mailpit). They apply as long as the settings (FM-SET) are not changed. User
 * name, password and sender come from the settings only.
 *
 * @param host empty or absent: no mail server
 * @param port empty or absent: {@value #SUBMISSION_PORT}
 * @param security empty or absent: {@code STARTTLS}
 */
@ConfigurationProperties("grocman.smtp")
public record SmtpDefaults(@Nullable String host, @Nullable Integer port, @Nullable SmtpSecurity security) {

    static final int SUBMISSION_PORT = 587;

    public SmtpDefaults {
        host = host == null ? "" : host.strip();
        port = port == null ? SUBMISSION_PORT : port;
        security = security == null ? SmtpSecurity.STARTTLS : security;
    }
}
