package de.tiktak.grocman.notification.domain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.jspecify.annotations.Nullable;

/**
 * Certificates trusted for the mail server beside those of the JVM (Q-SEC-9), so that a server of one's own with a
 * self-signed certificate needs no connection without encryption. Only {@link SmtpClient} uses them; the JVM and every
 * other connection of the application trust what they did. The name of the server is still checked.
 */
final class SmtpCertificates {

    private static final String VARIABLE = "GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE";

    private SmtpCertificates() {
    }

    /**
     * @param file PEM file with one or more certificates; empty: only what the JVM trusts
     * @throws IllegalStateException when the file cannot be used; it stops the start, because every mail would fail
     */
    static SSLSocketFactory socketFactory(String file) {
        if (file.isEmpty()) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustManagers(store(trusted(file))), null);
            return context.getSocketFactory();
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("The certificates of " + VARIABLE + " cannot be used", impossible);
        }
    }

    private static Collection<? extends Certificate> read(String file) throws GeneralSecurityException {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        Collection<? extends Certificate> certificates;
        try (InputStream content = Files.newInputStream(Path.of(file))) {
            certificates = factory.generateCertificates(content);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException unusable) {
            throw unusable(file, unusable.getClass().getSimpleName());
        }
        if (certificates.isEmpty()) {
            throw unusable(file, "no certificate in it");
        }
        return certificates;
    }

    private static IllegalStateException unusable(String file, String reason) {
        return new IllegalStateException(VARIABLE + " must name a readable PEM file with at least one certificate and "
                + "nothing but certificates, no private key: " + file + " (" + reason + ")");
    }

    /** The certificates of the JVM and those of the file. */
    static List<Certificate> trusted(String file) throws GeneralSecurityException {
        return Stream.<Certificate>concat(ofTheJvm().stream(), read(file).stream()).toList();
    }

    private static KeyStore store(List<Certificate> certificates) throws GeneralSecurityException {
        KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
        try {
            trusted.load(null, null);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible); // nothing is read
        }
        int number = 0;
        for (Certificate certificate : certificates) {
            trusted.setCertificateEntry(String.valueOf(number++), certificate);
        }
        return trusted;
    }

    static List<X509Certificate> ofTheJvm() throws GeneralSecurityException {
        return Stream.of(trustManagers(null)).filter(X509TrustManager.class::isInstance)
                .flatMap(manager -> Stream.of(((X509TrustManager) manager).getAcceptedIssuers())).toList();
    }

    /** @param trusted {@code null}: the certificates of the JVM */
    private static TrustManager[] trustManagers(@Nullable KeyStore trusted) throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trusted);
        return factory.getTrustManagers();
    }
}
