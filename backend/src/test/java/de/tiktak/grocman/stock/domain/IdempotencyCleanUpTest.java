package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import java.time.Clock;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;

/** The clean-up of old answers is bounded and never fails (FM-BK-6). */
class IdempotencyCleanUpTest {

    private static final List<Long> FULL_BATCH =
            LongStream.range(0, IdempotencyCleanUp.BATCH_SIZE).boxed().toList();

    private final IdempotencyRecordRepository records = mock(IdempotencyRecordRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final IdempotencyCleanUp cleanUp = new IdempotencyCleanUp(records, users, Clock.systemUTC(),
            mock(PlatformTransactionManager.class));

    @BeforeEach
    void setUp() {
        when(records.findUsersWithRecordsOlderThan(any())).thenReturn(List.of(1L, 2L));
        when(users.lock(anyLong())).thenReturn(true);
    }

    @Test // FM-BK-6: what is removed is limited, and one user's many records do not keep the others waiting
    void run_endsAtItsLimit_afterATurnForEveryUser() {
        when(records.findIdsOlderThan(anyLong(), any(), any())).thenReturn(FULL_BATCH);

        cleanUp.run();

        verify(records, times(IdempotencyCleanUp.MOST_RECORDS)).removeById(anyLong());
        for (long userId : List.of(1L, 2L)) {
            verify(records, times(IdempotencyCleanUp.MOST_RECORDS / IdempotencyCleanUp.BATCH_SIZE / 2))
                    .findIdsOlderThan(eq(userId), any(), any());
        }
    }

    @Test // FM-BK-6
    void run_endsWhenNothingIsLeft() {
        when(records.findIdsOlderThan(anyLong(), any(), any())).thenReturn(FULL_BATCH).thenReturn(List.of(7L));

        cleanUp.run();

        verify(records, times(3)).findIdsOlderThan(anyLong(), any(), any()); // two batches of the first user
        verify(records, times(FULL_BATCH.size() + 2)).removeById(anyLong());
    }

    @Test // FM-BK-6: the records went with the user
    void deletedUser_isPassedOver() {
        when(users.lock(1L)).thenReturn(false);
        when(records.findIdsOlderThan(anyLong(), any(), any())).thenReturn(List.of(7L));

        cleanUp.run();

        verify(records, never()).findIdsOlderThan(eq(1L), any(), any());
        verify(records).removeById(7L);
    }

    @Test // FM-BK-6: the next run tries again
    void failure_isOnlyLogged() {
        when(records.findIdsOlderThan(anyLong(), any(), any())).thenThrow(new CannotAcquireLockException("busy"));

        assertThatCode(cleanUp::run).doesNotThrowAnyException();
    }
}
