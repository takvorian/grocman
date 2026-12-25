package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.setting.domain.SecretCipher;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Encrypts the credentials of the services (Q-SEC-9) with the cipher of the secret settings. Each value is bound to its
 * service and place: copied into another row it does not decrypt.
 */
@Component
public class ProviderSecrets {

    private final SecretCipher cipher;

    ProviderSecrets(SecretCipher cipher) {
        this.cipher = cipher;
    }

    String encryptKey(long providerId, String key) {
        return cipher.encrypt(key, keyPlace(providerId));
    }

    /** Empty when there is no key or it no longer decrypts. */
    Optional<String> key(BarcodeProvider provider) {
        return Optional.ofNullable(provider.getEncryptedKey())
                .flatMap(stored -> cipher.decrypt(stored, keyPlace(provider.getId())));
    }

    StoredHeader encryptHeader(long providerId, String name, String value) {
        return new StoredHeader(name, cipher.encrypt(value, headerPlace(providerId, name)));
    }

    /** What of the stored secrets still decrypts; everything else counts as not set. */
    UsableSecrets usable(BarcodeProvider provider) {
        Set<String> headers = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        provider.getHeaders().stream().filter(header -> value(provider.getId(), header) != null)
                .map(StoredHeader::name).forEach(headers::add);
        return new UsableSecrets(key(provider).isPresent(), headers);
    }

    /**
     * Which secrets of a service are stored and decrypt.
     *
     * @param headerNames upper and lower case are the same
     */
    record UsableSecrets(boolean key, Set<String> headerNames) {

        /** Of a service that is not stored yet. */
        static final UsableSecrets NONE = new UsableSecrets(false, Set.of());
    }

    /** The plain value, {@code null} when it no longer decrypts. */
    @Nullable String value(long providerId, StoredHeader header) {
        return cipher.decrypt(header.encryptedValue(), headerPlace(providerId, header.name())).orElse(null);
    }

    private static String keyPlace(long providerId) {
        return "barcodeProvider." + providerId + ".key";
    }

    private static String headerPlace(long providerId, String name) {
        return "barcodeProvider." + providerId + ".header." + name.toLowerCase(Locale.ROOT);
    }
}
