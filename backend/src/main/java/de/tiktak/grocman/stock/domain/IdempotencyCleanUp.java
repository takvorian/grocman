package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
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
    /** Records removed in one transaction. */
    static final int BATCH_SIZE = 100;
    /** Transactions of one run; what is left waits for the next one. */
    static final int MOST_BATCHES = 100;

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
        try {
            Instant limit = clock.instant().minus(BookingRequests.RETENTION);
            int batches = 0;
            for (long userId : records.findUsersWithRecordsOlderThan(limit)) {
                int removed = BATCH_SIZE;
                while (removed == BATCH_SIZE && batches < MOST_BATCHES) {
                    removed = removeBatch(userId, limit);
                    batches++;
                }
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
    private int removeBatch(long userId, Instant limit) {
        return Objects.requireNonNull(transactions.execute(_ -> {
            if (!users.lock(userId)) {
                return 0; // the records went with the user
            }
            List<Long> old = records.findIdsOlderThan(userId, limit, Limit.of(BATCH_SIZE));
            old.forEach(records::removeById);
            return old.size();
        }));
    }
}
