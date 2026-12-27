package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Removes the answers of booking requests that are older than {@link BookingRequests#RETENTION}, whoever sent them
 * (FM-BK-6). It runs on its own, shortly after the start and then once a day, and not with a booking: no booking fails
 * with it, and the records go even if nobody books any more.
 */
@Component
public class IdempotencyCleanUp {

    private static final Logger LOG = LoggerFactory.getLogger(IdempotencyCleanUp.class);
    /** Records removed in one transaction, and of one user before the next one has a turn. */
    static final int BATCH_SIZE = 100;
    /** Records removed by one run; what is left waits for the next one. */
    static final int MOST_RECORDS = 10_000;

    private final IdempotencyRecordRepository records;
    private final UserDirectory users;
    private final Clock clock;
    private final TransactionTemplate transactions;

    IdempotencyCleanUp(IdempotencyRecordRepository records, UserDirectory users, Clock clock,
            PlatformTransactionManager manager) {
        this.records = records;
        this.users = users;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** One run. A failure is logged; the next run tries again. */
    @Scheduled(initialDelayString = "${grocman.stock.clean-up.first-delay}",
            fixedDelayString = "${grocman.stock.clean-up.interval}")
    public void run() {
        run(MOST_RECORDS);
    }

    /**
     * Gives every user with old records a turn, then again those who have some left. Only what is removed counts for
     * the limit, however many users there are, and the user with the oldest record comes first: what one run leaves is
     * the first that the next one takes, so nobody's records stay for good.
     */
    void run(int mostRecords) {
        try {
            Instant limit = clock.instant().minus(BookingRequests.RETENTION);
            int left = mostRecords;
            Queue<Long> waiting = new ArrayDeque<>(records.findUsersWithRecordsOlderThan(limit));
            while (!waiting.isEmpty() && left > 0) {
                long userId = waiting.remove();
                int size = Math.min(BATCH_SIZE, left);
                int removed = removeBatch(userId, limit, size);
                left -= removed;
                if (removed == size) {
                    waiting.add(userId); // there may be more
                }
            }
            if (!waiting.isEmpty()) {
                LOG.info("Removed {} old answers of booking requests, the most for one run; the next run goes on",
                        mostRecords);
            }
        } catch (RuntimeException failed) {
            LOG.warn("Old answers of booking requests could not be removed; the next run tries again", failed);
        }
    }

    /**
     * Locks the user before the records, as the deletion of the user does: the two, and two clean-ups, wait for each
     * other and never crosswise. Everything else that holds the user or one of these records waits for none of the
     * others: a booking only writes a record of its own, which is not old. So nobody's request can fail because of a
     * clean-up; it waits at most until one batch is removed.
     */
    private int removeBatch(long userId, Instant limit, int size) {
        return Objects.requireNonNull(transactions.execute(_ -> {
            if (!users.lock(userId)) {
                return 0; // the records went with the user
            }
            List<Long> old = records.findIdsOlderThan(userId, limit, Limit.of(size));
            old.forEach(records::removeById);
            return old.size();
        }));
    }
}
