package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.stock.domain.StockBooked;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Brings the notifications about booked products up to date right after the booking (FM-N-1), in a thread and with a
 * connection of its own: the booking only notes its products and answers. Bookings that arrive during a run share the
 * next one. A run that fails is made up for by the hourly {@link NotificationRun#run}.
 */
@Component
public class NotificationsAfterBookings implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationsAfterBookings.class);

    private final NotificationRun notifications;
    private final long delayMillis;
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("notifications-after-bookings").factory());
    private final Set<Long> waiting = new HashSet<>();

    NotificationsAfterBookings(NotificationRun notifications,
            @Value("${grocman.notification.after-booking.delay}") String delay) {
        this.notifications = notifications;
        Duration wait = DurationStyle.detectAndParse(delay);
        this.delayMillis = wait.toMillis();
    }

    /** Never throws: the booking is committed, and its answer must not fail because of notifications. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void booked(StockBooked booking) {
        synchronized (waiting) {
            boolean planned = !waiting.isEmpty();
            waiting.addAll(booking.productIds());
            if (planned) {
                return;
            }
        }
        try {
            executor.schedule(this::runWaiting, delayMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closing) {
            LOG.debug("The application ends; the first run after the next start reports about this booking");
        }
    }

    /** The run for everything booked since the last one. */
    public void runWaiting() {
        Set<Long> productIds;
        synchronized (waiting) {
            productIds = Set.copyOf(waiting);
            waiting.clear();
        }
        if (productIds.isEmpty()) {
            return;
        }
        try {
            notifications.compare(productIds);
        } catch (RuntimeException failed) {
            LOG.warn("The notifications could not be brought up to date after a booking; the next hourly run does it",
                    failed);
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
