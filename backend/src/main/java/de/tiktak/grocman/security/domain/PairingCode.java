package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Instant;

/**
 * A one-time pairing code (A01.1, D5): signs the app in from the QR code of the web profile. Holds only the SHA-256
 * hash of the code ({@link AccessTokenSecrets}); redeeming deletes the row.
 */
@Entity
public class PairingCode extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private Long userAccountId;

    @Column(nullable = false, unique = true, updatable = false, length = AccessTokenSecrets.HASH_LENGTH)
    private String codeHash;

    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    protected PairingCode() {
    }

    PairingCode(long userAccountId, String codeHash, Instant expiresAt) {
        this.userAccountId = userAccountId;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }

    public long getUserAccountId() {
        return userAccountId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    /** Expired from {@code expiresAt} on (inclusive). */
    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
