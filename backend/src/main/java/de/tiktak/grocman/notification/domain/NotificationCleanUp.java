package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.notification.persistence.MailedNotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Removes notifications resolved longer than {@link #RETENTION} ago, and the mails that were only about such ones
 * (FM-N). An open notification stays however old it is.
 */
@Component
public class NotificationCleanUp {

    /** Long enough for an app that was off for weeks to learn that something it still shows is resolved (FM-N-3). */
    static final Duration RETENTION = Duration.ofDays(30);
    /** Records removed in one transaction. */
    static final int BATCH_SIZE = 100;
    /** Records of each kind removed by one run; what is left waits for the next one. */
    static final int MOST_RECORDS = 10_000;
    private static final Logger LOG = LoggerFactory.getLogger(NotificationCleanUp.class);

    private final NotificationRepository notifications;
    private final NotificationReadRepository reads;
    private final NotificationMailRepository mails;
    private final MailedNotificationRepository contents;
    private final UserDirectory users;
    private final Clock clock;
    private final TransactionTemplate transactions;

    NotificationCleanUp(NotificationRepository notifications, NotificationReadRepository reads,
            NotificationMailRepository mails, MailedNotificationRepository contents, UserDirectory users, Clock clock,
            PlatformTransactionManager manager) {
        this.notifications = notifications;
        this.reads = reads;
        this.mails = mails;
        this.contents = contents;
        this.users = users;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** One run. A failure is logged; the next run tries again. */
    @Scheduled(initialDelayString = "${grocman.notification.clean-up.first-delay}",
            fixedDelayString = "${grocman.notification.clean-up.interval}")
    public void run() {
        try {
            Instant limit = clock.instant().minus(RETENTION);
            inBatches(size -> removeNotifications(limit, size));
            inBatches(size -> removeMails(limit, size));
        } catch (RuntimeException failed) {
            LOG.warn("Old notifications could not be removed; the next run tries again", failed);
        }
    }

    private void inBatches(IntUnaryOperator remove) {
        int removed = 0;
        int last = BATCH_SIZE;
        while (last == BATCH_SIZE && removed < MOST_RECORDS) {
            last = Objects.requireNonNull(transactions.execute(_ -> remove.applyAsInt(BATCH_SIZE)));
            removed += last;
        }
    }

    private int removeNotifications(Instant limit, int size) {
        List<Long> old = notifications.findIdsResolvedBefore(limit, Limit.of(size));
        if (!old.isEmpty()) {
            lock(Stream.concat(reads.findReaders(old).stream(), contents.findUsers(old).stream()));
            old.stream().sorted().forEach(notifications::removeById); // the order in which a user marks them as read
        }
        return old.size();
    }

    private int removeMails(Instant limit, int size) {
        List<Long> old = mails.findIdsWithoutNotifications(limit, Limit.of(size));
        if (!old.isEmpty()) {
            lock(mails.findUsers(old).stream());
            old.forEach(mails::removeById);
        }
        return old.size();
    }

    /** Records that go with their users: the users first, as the deletion of a user does, or the two could deadlock. */
    private void lock(Stream<Long> userIds) {
        userIds.distinct().sorted().forEach(users::lock);
    }
}
