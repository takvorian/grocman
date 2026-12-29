package de.tiktak.grocman.notification.domain;

import org.jspecify.annotations.Nullable;

/**
 * Whether a mail about an event reaches a user (FM-N-2).
 *
 * @param obstacle {@code null}: it does, as far as the application can know
 */
public record MailReach(NotificationType type, @Nullable MailObstacle obstacle) {

    /** Whether the event belongs into the mails to the user, even if they cannot be sent at the moment. */
    boolean isMeant() {
        return obstacle == null || !obstacle.leavesOut();
    }
}
