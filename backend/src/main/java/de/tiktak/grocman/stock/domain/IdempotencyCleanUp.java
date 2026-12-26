package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.time.Clock;
import java.util.List;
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
 * (FM-BK-6). It runs on its own, shortly after the start and then once a day, and not with a booking: no booking waits
 * for it or fails with it, and the records go even if nobody books any more.
 */
@Component
public class IdempotencyCleanUp {

    private static final Logger LOG = LoggerFactory.getLogger(IdempotencyCleanUp.class);
    /** Records removed in one transaction. */
    static final int BATCH_SIZE = 100;
    /** Transactions of one run; what is left waits for the next one. */
    static final int MOST_BATCHES = 100;

    private final IdempotencyRecordRepository records;
    private final Clock clock;
    private final TransactionTemplate transactions;

    IdempotencyCleanUp(IdempotencyRecordRepository records, Clock clock, PlatformTransactionManager manager) {
        this.records = records;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** One run. A failure is logged; the next run tries again. */
    @Scheduled(initialDelayString = "${grocman.stock.clean-up.first-delay}",
            fixedDelayString = "${grocman.stock.clean-up.interval}")
    public void run() {
        try {
            int batches = 0;
            while (batches < MOST_BATCHES && removeBatch() == BATCH_SIZE) {
                batches++;
            }
        } catch (RuntimeException failed) {
            LOG.warn("Old answers of booking requests could not be removed; the next run tries again", failed);
        }
    }

    /**
     * Reads the ids without a lock and deletes them one by one in ascending order: a clean-up only locks records it
     * deletes, never one a booking is writing, and two clean-ups wait for each other instead of running into a
     * deadlock.
     */
    private int removeBatch() {
        List<Long> old = records.findIdsOlderThan(clock.instant().minus(BookingRequests.RETENTION),
                Limit.of(BATCH_SIZE));
        transactions.executeWithoutResult(_ -> old.forEach(records::removeById));
        return old.size();
    }
}
