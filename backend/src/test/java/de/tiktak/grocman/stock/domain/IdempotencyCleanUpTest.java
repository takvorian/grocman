package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.time.Clock;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;

/** The clean-up of old answers is bounded and never fails (FM-BK-6). */
class IdempotencyCleanUpTest {

    private static final List<Long> FULL_BATCH =
            LongStream.range(0, IdempotencyCleanUp.BATCH_SIZE).boxed().toList();

    private final IdempotencyRecordRepository records = mock(IdempotencyRecordRepository.class);
    private final IdempotencyCleanUp cleanUp = new IdempotencyCleanUp(records, Clock.systemUTC(),
            mock(PlatformTransactionManager.class));

    @Test // FM-BK-6
    void run_endsAfterItsLastBatch() {
        when(records.findIdsOlderThan(any(), any())).thenReturn(FULL_BATCH);

        cleanUp.run();

        verify(records, times(IdempotencyCleanUp.MOST_BATCHES)).findIdsOlderThan(any(), any());
    }

    @Test // FM-BK-6
    void run_endsWhenNothingIsLeft() {
        when(records.findIdsOlderThan(any(), any())).thenReturn(FULL_BATCH).thenReturn(List.of(7L));

        cleanUp.run();

        verify(records, times(2)).findIdsOlderThan(any(), any());
        verify(records, times(FULL_BATCH.size() + 1)).removeById(anyLong());
    }

    @Test // FM-BK-6: the next run tries again
    void failure_isOnlyLogged() {
        when(records.findIdsOlderThan(any(), any())).thenThrow(new CannotAcquireLockException("busy"));

        assertThatCode(cleanUp::run).doesNotThrowAnyException();
    }
}
