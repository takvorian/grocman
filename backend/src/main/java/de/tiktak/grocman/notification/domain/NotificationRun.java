package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.notification.persistence.NotificationGuardRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.stock.domain.ReachedStatuses;
import de.tiktak.grocman.stock.domain.StockStatusService;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Compares the status of the stock with the open notifications (FM-N-1): creates what is new and resolves what is no
 * longer so. Every run locks the {@link NotificationGuard} before it reads anything ({@code READ_COMMITTED}), so runs
 * follow one another, and the later one sees all that was booked and reported before it: nothing is reported twice, and
 * no resolution is lost to a run that read an older state. A run locks nothing but that row and notifications, never a
 * product or a stock entry: it does not wait for bookings, and no booking waits for it.
 */
@Component
public class NotificationRun {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationRun.class);

    private final NotificationRepository notifications;
    private final NotificationGuardRepository guard;
    private final StockStatusService stock;
    private final Clock clock;
    private final TransactionTemplate transactions;

    NotificationRun(NotificationRepository notifications, NotificationGuardRepository guard, StockStatusService stock,
            Clock clock, PlatformTransactionManager manager) {
        this.notifications = notifications;
        this.guard = guard;
        this.stock = stock;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** All stock; also finds what no booking causes: a day has passed, a minimum stock or a setting was changed. */
    @Scheduled(initialDelayString = "${grocman.notification.run.first-delay}",
            fixedDelayString = "${grocman.notification.run.interval}")
    public void run() {
        try {
            compareAll();
        } catch (RuntimeException failed) {
            LOG.warn("The notifications could not be brought up to date; the next run tries again", failed);
        }
    }

    void compareAll() {
        transactions.executeWithoutResult(_ -> {
            guard.lock();
            compare(stock.statuses(), notifications.findOpen());
        });
    }

    /** Only these products and their parent products. */
    void compare(Collection<Long> productIds) {
        transactions.executeWithoutResult(_ -> {
            guard.lock();
            ReachedStatuses statuses = stock.statusesOf(productIds);
            compare(statuses, statuses.productIds().isEmpty() ? List.of()
                    : notifications.findOpenOfProducts(statuses.productIds()));
        });
    }

    private void compare(ReachedStatuses statuses, List<Notification> open) {
        Map<String, NotificationEvent> events = statuses.reached().stream().map(NotificationEvent::of)
                .flatMap(Optional::stream).collect(Collectors.toMap(NotificationEvent::key, Function.identity()));
        Instant now = clock.instant();
        Set<String> known = new HashSet<>();
        for (Notification notification : open) {
            if (events.containsKey(notification.getOpenKey())) {
                known.add(notification.getOpenKey());
            } else {
                notification.resolve(now);
            }
        }
        notifications.saveAll(events.values().stream().filter(event -> !known.contains(event.key()))
                .map(Notification::new).toList());
    }
}
