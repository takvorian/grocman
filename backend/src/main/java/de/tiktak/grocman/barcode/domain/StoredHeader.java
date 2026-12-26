package de.tiktak.grocman.barcode.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * A request header of a configured service (FM-BC-6).
 *
 * @param encryptedValue Q-SEC-9: every value is treated as a secret, most headers carry a key
 */
@Embeddable
public record StoredHeader(
        @Column(nullable = false, length = NAME_MAX_LENGTH) String name,
        @Column(nullable = false, length = BarcodeProvider.ENCRYPTED_MAX_LENGTH) String encryptedValue) {

    public static final int NAME_MAX_LENGTH = 100;

    @Override
    public String toString() {
        return "StoredHeader[" + name + "]";
    }
}
