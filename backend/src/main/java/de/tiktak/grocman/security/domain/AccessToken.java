package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.TimePrecision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A personal access token (Q-SEC-3) of the app or of a script. Holds only the SHA-256 hash of the token
 * ({@link AccessTokenSecrets}); the token itself exists only in the response that created it. Revoking deletes the row.
 */
@Entity
public class AccessToken extends BaseEntity {

    /** Longest token name (device or script name). */
    public static final int NAME_MAX_LENGTH = 100;
    /** "Last used" is recorded at most this often per token, so that requests rarely write (Q-SEC-3). */
    public static final Duration LAST_USE_INTERVAL = Duration.ofMinutes(5);

    @Column(nullable = false, updatable = false)
    private Long userAccountId;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, unique = true, updatable = false, length = AccessTokenSecrets.HASH_LENGTH)
    private String tokenHash;

    @Column(updatable = false)
    private Instant expiresAt;

    private Instant lastUsedAt;

    protected AccessToken() {
    }

    AccessToken(long userAccountId, String name, String tokenHash, @Nullable Instant expiresAt) {
        this.userAccountId = userAccountId;
        this.name = name;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public long getUserAccountId() {
        return userAccountId;
    }

    public String getName() {
        return name;
    }

    public Optional<Instant> getExpiresAt() {
        return Optional.ofNullable(expiresAt);
    }

    public Optional<Instant> getLastUsedAt() {
        return Optional.ofNullable(lastUsedAt);
    }

    /** Expired from {@code expiresAt} on (inclusive); a token without expiry never expires. */
    public boolean isExpired(Instant now) {
        return expiresAt != null && !now.isBefore(expiresAt);
    }

    /** Whether a use at {@code now} should be recorded: never recorded, or last recorded {@link #LAST_USE_INTERVAL} ago. */
    boolean isLastUseDue(Instant now) {
        return lastUsedAt == null || !now.isBefore(lastUsedAt.plus(LAST_USE_INTERVAL));
    }

    /** Records a use at {@code now}, truncated to the stored precision. */
    void recordUse(Instant now) {
        lastUsedAt = TimePrecision.toStored(now);
    }
}
