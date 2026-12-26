package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * What the environment says about the mail server: defaults of the connection to the mail server from the environment ({@code GROCMAN_SMTP_HOST},
 * {@code GROCMAN_SMTP_PORT}, {@code GROCMAN_SMTP_SECURITY}), so that a stack can name the mail server beside it
 * ({@code deploy/docker-compose.dev.yml}: Mailpit). They apply as long as the settings (FM-SET) are not changed. User
 * name, password and sender come from the settings only. The certificates are no setting: a file beside the application,
 * {@code GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE}.
 *
 * @param host empty or absent: no mail server
 * @param port empty or absent: {@value #SUBMISSION_PORT}
 * @param security empty or absent: {@code STARTTLS}
 * @param trustedCertificatesFile PEM file ({@link SmtpCertificates}); empty or absent: only what the JVM trusts
 */
@ConfigurationProperties("grocman.smtp")
public record SmtpEnvironment(@Nullable String host, @Nullable Integer port, @Nullable SmtpSecurity security,
        @Nullable String trustedCertificatesFile) {

    static final int SUBMISSION_PORT = 587;

    public SmtpEnvironment {
        host = host == null ? "" : host.strip();
        port = port == null ? SUBMISSION_PORT : port;
        security = security == null ? SmtpSecurity.STARTTLS : security;
        trustedCertificatesFile = trustedCertificatesFile == null ? "" : trustedCertificatesFile.strip();
    }
}
