package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * A mail about notifications to one user (FM-N-2). Every user has mails of their own, so what becomes of one never
 * touches another. It counts as finished from the moment an attempt begins until that attempt is known to have failed
 * for now: a mail that may have arrived is never sent again, whatever happens in between.
 */
@Entity
public class NotificationMail extends BaseEntity {

    /** Attempts for one mail, the first one included; the waits between them are 5, 15, 45 and 135 minutes. */
    static final int MAX_ATTEMPTS = 5;
    private static final Duration FIRST_WAIT = Duration.ofMinutes(5);
    private static final int WAIT_FACTOR = 3;

    @Column(nullable = false, updatable = false)
    private long userId;

    /** The day of a collected mail; {@code null}: a mail sent at once. */
    @Column(updatable = false)
    private @Nullable LocalDate collectedOn;

    @Column(nullable = false)
    private int attempts;

    private @Nullable Instant nextAttemptAt;

    private @Nullable Instant sentAt;

    @Column(nullable = false)
    private boolean givenUp;

    protected NotificationMail() {
    }

    NotificationMail(long userId, @Nullable LocalDate collectedOn, Instant now) {
        this.userId = userId;
        this.collectedOn = collectedOn;
        this.nextAttemptAt = now;
    }

    long getUserId() {
        return userId;
    }

    boolean isCollected() {
        return collectedOn != null;
    }

    int getAttempts() {
        return attempts;
    }

    @Nullable Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    @Nullable Instant getSentAt() {
        return sentAt;
    }

    /** It is not tried again, and no attempt can have arrived: its notifications may go into another mail. */
    boolean isGivenUp() {
        return givenUp;
    }

    /**
     * Whether what it says may go into the collected mail of the day: it is given up, or that mail takes its place
     * because it still waits since an earlier day.
     */
    boolean yieldsTo(LocalDate day) {
        return givenUp || nextAttemptAt != null && collectedOn != null && collectedOn.isBefore(day);
    }

    void beginAttempt() {
        attempts++;
        nextAttemptAt = null;
    }

    void markSent(Instant now) {
        sentAt = now;
    }

    /** After an attempt that certainly did not arrive. */
    void tryAgainLater(Instant now) {
        if (attempts >= MAX_ATTEMPTS) {
            giveUp();
            return;
        }
        nextAttemptAt = now.plus(FIRST_WAIT.multipliedBy((long) Math.pow(WAIT_FACTOR, attempts - 1.0)));
    }

    /** After an attempt cut short by the end of the application, which certainly did not arrive: it does not count. */
    void takeBackAttempt(Instant now) {
        attempts--;
        nextAttemptAt = now;
    }

    void giveUp() {
        givenUp = true;
        nextAttemptAt = null;
    }
}
