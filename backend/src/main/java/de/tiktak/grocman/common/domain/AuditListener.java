package de.tiktak.grocman.common.domain;

import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Fills the audit columns of {@link BaseEntity} on every insert and update (Q-SEC-10). Hibernate obtains it from the
 * Spring context, so it uses the {@link Clock} and {@link CurrentUserProvider} beans.
 *
 * <p>Not Spring Data auditing: that leaves {@code updated_by} unchanged when no user is signed in, so a change made by
 * the system would still name the previous user. Here an absent user always means {@code null} ("system").
 */
public class AuditListener {

    private final Clock clock;
    private final CurrentUserProvider currentUserProvider;

    public AuditListener(Clock clock, CurrentUserProvider currentUserProvider) {
        this.clock = clock;
        this.currentUserProvider = currentUserProvider;
    }

    @PrePersist
    void beforeInsert(BaseEntity entity) {
        entity.markCreated(now(), currentUser());
    }

    @PreUpdate
    void beforeUpdate(BaseEntity entity) {
        entity.markUpdated(now(), currentUser());
    }

    /** Microseconds: the precision of the {@code DATETIME(6)} columns, so stored and in-memory values are equal. */
    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private Long currentUser() {
        return currentUserProvider.currentUserId().orElse(null);
    }
}
