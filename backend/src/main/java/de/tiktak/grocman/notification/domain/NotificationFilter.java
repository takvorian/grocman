package de.tiktak.grocman.notification.domain;

import java.time.Instant;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Which notifications a user is shown (API-SYS).
 *
 * @param types the events shown to this user, not empty
 * @param since {@code null}: only open ones; else those created or resolved at this time or later
 * @param unreadOnly without those this user has read
 */
public record NotificationFilter(long userId, Set<NotificationType> types, @Nullable Instant since,
        boolean unreadOnly) {
}
