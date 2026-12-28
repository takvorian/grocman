package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.Instant;

/** A user has read a notification (W00.5); the database deletes it with either of them. */
@Entity
public class NotificationRead extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private long notificationId;

    @Column(nullable = false, updatable = false)
    private long userId;

    @Column(nullable = false, updatable = false)
    private Instant readAt;

    protected NotificationRead() {
    }

    NotificationRead(long notificationId, long userId, Instant readAt) {
        this.notificationId = notificationId;
        this.userId = userId;
        this.readAt = readAt;
    }
}
