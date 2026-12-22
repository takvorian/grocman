package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lets one picture at a time into the decoder, in the order of arrival (FM-L-2), so that parallel uploads wait instead
 * of multiplying the decoder's memory. A wait that takes too long, or too many waiting already, is answered like a lock
 * timeout of the database.
 */
final class DecodingQueue {

    private static final Logger LOG = LoggerFactory.getLogger(DecodingQueue.class);

    /**
     * Most uploads that wait: each keeps its file in memory. Checked without a lock, so uploads arriving at the same
     * moment can exceed it by a few, which is accepted.
     */
    static final int MAX_WAITING = 4;

    private final Semaphore decoder = new Semaphore(1, true);

    /**
     * Runs {@code decoding} once every earlier one has ended.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} at once when {@link #MAX_WAITING}
     *     others wait already, when the wait takes longer than {@code maxWait}, or when the waiting thread is
     *     interrupted (it stays interrupted); {@code decoding} has not run then
     */
    <T> T run(Duration maxWait, Supplier<T> decoding) {
        if (waiting() >= MAX_WAITING || !enter(maxWait)) {
            LOG.warn("A picture was not decoded: the decoder was busy with others");
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        try {
            return decoding.get();
        } finally {
            decoder.release();
        }
    }

    private boolean enter(Duration maxWait) {
        try {
            return decoder.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** How many wait for the decoder (an estimate while others arrive or leave). */
    int waiting() {
        return decoder.getQueueLength();
    }
}
