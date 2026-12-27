package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.notification.domain.NotificationMailQueue.Attempt;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;

/** What becomes of a mail when something fails that no mail server is to blame for (FM-N-2, D56 h). */
class NotificationMailsTest {

    private static final MailContent CONTENT = new MailContent(MailText.of("subject"), List.of());

    private final NotificationMailQueue queue = mock(NotificationMailQueue.class);
    private final NotificationMailTexts texts = mock(NotificationMailTexts.class);
    private final MailService service = mock(MailService.class);
    private final NotificationMails mails = new NotificationMails(queue, texts, service);

    @BeforeEach
    void setUp() {
        when(service.isConfigured()).thenReturn(true);
        when(queue.due()).thenReturn(List.of(1L, 2L));
        when(queue.begin(anyLong())).thenAnswer(call -> Optional.of(new Attempt(call.getArgument(0), 7, 1, true,
                List.of(new Notification(new NotificationEvent(NotificationType.EXPIRED, 3, 4L))))));
        when(texts.of(any(), anyBoolean())).thenReturn(Optional.of(CONTENT));
        when(service.send(anyLong(), any())).thenReturn(new MailResult(MailStatus.SENT, "a@example.org", false));
    }

    @Test // FM-N-4
    void withoutMailServer_nothingIsTouched() {
        when(service.isConfigured()).thenReturn(false);

        mails.run();

        verifyNoInteractions(queue);
    }

    @Test // FM-N-4: the mail server was taken out of the settings a moment ago
    void settingsRemovedMeanwhile_freeTheNotifications() {
        when(service.send(anyLong(), any())).thenReturn(new MailResult(MailStatus.NOT_CONFIGURED, null, false));

        mails.run();

        verify(queue).withdraw(1);
        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue, never()).markSent(anyLong(), any());
    }

    @Test // D56 h: nothing was sent yet, so it is tried again
    void unreadableStock_isTriedAgain() {
        when(texts.of(any(), anyBoolean())).thenThrow(new CannotAcquireLockException("busy"));

        mails.run();

        verify(queue).tryAgainLater(1);
        verify(queue).tryAgainLater(2);
        verify(service, never()).send(anyLong(), any());
    }

    @Test // FM-N-2: nothing of it is so any more
    void nothingLeftToSay_isNotSent() {
        when(texts.of(any(), anyBoolean())).thenReturn(Optional.empty());

        mails.run();

        verify(service, never()).send(anyLong(), any());
        verify(queue, never()).tryAgainLater(anyLong());
    }

    @Test // D56 h: a defect in one mail keeps no other from being sent, and it may have arrived
    void defectInOneMail_leavesTheOthers() {
        when(service.send(anyLong(), any())).thenThrow(new IllegalStateException("defect"))
                .thenReturn(new MailResult(MailStatus.SENT, "a@example.org", false));

        mails.run();

        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue, never()).markSent(eq(1L), any());
        verify(queue).markSent(eq(2L), any());
    }

    @Test // FM-N-2: the next run tries again
    void failedPlan_isOnlyLogged() {
        doThrow(new CannotAcquireLockException("busy")).when(queue).plan();

        assertThatCode(mails::run).doesNotThrowAnyException();
        verify(service, never()).send(anyLong(), any());
    }
}
