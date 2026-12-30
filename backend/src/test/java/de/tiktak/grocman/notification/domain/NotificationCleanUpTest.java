package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.notification.persistence.MailedNotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.time.Clock;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;

/** The clean-up of notifications is bounded, never fails and locks the users first (FM-N). */
class NotificationCleanUpTest {

    private static final List<Long> FULL_BATCH =
            LongStream.range(0, NotificationCleanUp.BATCH_SIZE).boxed().toList();

    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationReadRepository reads = mock(NotificationReadRepository.class);
    private final NotificationMailRepository mails = mock(NotificationMailRepository.class);
    private final MailedNotificationRepository contents = mock(MailedNotificationRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final NotificationCleanUp cleanUp = new NotificationCleanUp(notifications, reads, mails, contents, users,
            Clock.systemUTC(), mock(PlatformTransactionManager.class));

    @Test // FM-N
    void run_endsAtItsLimit() {
        when(notifications.findIdsResolvedBefore(any(), any())).thenReturn(FULL_BATCH);

        cleanUp.run();

        verify(notifications, times(NotificationCleanUp.MOST_RECORDS)).removeById(anyLong());
    }

    @Test // W24.4: every user once, in the order of their ids, before the records that go with them
    void run_locksTheUsersFirst() {
        when(notifications.findIdsResolvedBefore(any(), any())).thenReturn(List.of(5L));
        when(reads.findReaders(any())).thenReturn(List.of(9L, 2L));
        when(contents.findUsers(any())).thenReturn(List.of(4L, 2L));

        cleanUp.run();

        InOrder order = inOrder(users, notifications);
        order.verify(users).lock(2);
        order.verify(users).lock(4);
        order.verify(users).lock(9);
        order.verify(notifications).removeById(5);
    }

    @Test // FM-N: the next run tries again
    void failure_isOnlyLogged() {
        when(notifications.findIdsResolvedBefore(any(), any())).thenThrow(new CannotAcquireLockException("busy"));

        assertThatCode(cleanUp::run).doesNotThrowAnyException();
    }
}
