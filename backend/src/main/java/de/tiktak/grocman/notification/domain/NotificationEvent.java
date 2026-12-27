package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.stock.domain.ReachedStatuses.Reached;
import de.tiktak.grocman.stock.domain.StockStatus;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Something to be told about (FM-N-1).
 *
 * @param stockEntryId {@code null}: it is about the product as a whole
 */
record NotificationEvent(NotificationType type, long productId, @Nullable Long stockEntryId) {

    /** The event of a status of the stock; empty for one that nobody is told about. */
    static Optional<NotificationEvent> of(Reached reached) {
        return Optional.ofNullable(type(reached.status()))
                .map(type -> new NotificationEvent(type, reached.productId(), reached.stockEntryId()));
    }

    private static @Nullable NotificationType type(StockStatus status) {
        return switch (status) {
            case TO_CHILL -> NotificationType.TO_CHILL;
            case EXPIRING -> NotificationType.EXPIRING;
            case EXPIRED -> NotificationType.EXPIRED;
            case BELOW_MIN -> NotificationType.BELOW_MIN;
            case OPENED, OUT_OF_STOCK -> null;
        };
    }

    /** The same for the same event, and different for every other one. */
    String key() {
        return type + ":" + (stockEntryId == null ? productId : stockEntryId);
    }
}
