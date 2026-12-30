package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

/** Marking as read is tried again a bounded number of times (W00.5, D70); the races are in NotificationLocksIT. */
class NotificationServiceTest {

    private static final long USER = 3;
    private static final List<Long> IDS = List.of(1L, 2L);

    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationReadRepository reads = mock(NotificationReadRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final CurrentUser currentUser = mock(CurrentUser.class);
    private final NotificationService service = new NotificationService(notifications, reads,
            mock(NotificationViews.class), mock(NotificationRecipients.class), users, currentUser, Clock.systemUTC(),
            mock(PlatformTransactionManager.class));

    @BeforeEach
    void setUp() {
        when(currentUser.require()).thenReturn(new AuthenticatedUser(USER, "reader", Set.of(), false));
        when(users.lockShared(USER)).thenReturn(true);
        when(notifications.findExistingIds(any())).thenReturn(IDS);
    }

    private static DataIntegrityViolationException violationOf(String constraint) {
        return new DataIntegrityViolationException("rejected",
                new ConstraintViolationException("rejected", new SQLException(), constraint));
    }

    @Test // W00.5: another request is in the way every time: the user is asked to try again
    void everyAttemptLost_isAConflict() {
        when(reads.saveAllAndFlush(any())).thenThrow(violationOf("uk_notification_read_notification_user"));

        assertThatThrownBy(() -> service.markRead(IDS)).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode())
                        .isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));

        verify(reads, times(NotificationService.MAX_ATTEMPTS)).saveAllAndFlush(any());
    }

    @Test // W00.5: what no other attempt can mend is not tried again
    void anotherViolation_isThrownAtOnce() {
        DataIntegrityViolationException rejected = violationOf("fk_other");
        when(reads.saveAllAndFlush(any())).thenThrow(rejected);

        assertThatThrownBy(() -> service.markRead(IDS)).isSameAs(rejected);

        verify(reads, times(1)).saveAllAndFlush(any());
    }
}
