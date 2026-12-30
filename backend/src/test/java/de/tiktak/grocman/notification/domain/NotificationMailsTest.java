package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.notification.domain.NotificationMailQueue.Attempt;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;

/** What becomes of a mail when something fails that no mail server is to blame for (FM-N-2, D56 h). */
class NotificationMailsTest {

    private static final long WAIT_SECONDS = 30;
    private static final MailContent CONTENT = new MailContent(MailText.of("subject"), List.of());

    private final NotificationMailQueue queue = mock(NotificationMailQueue.class);
    private final NotificationMailTexts texts = mock(NotificationMailTexts.class);
    private final MailService service = mock(MailService.class);
    private final NotificationRun run = mock(NotificationRun.class);
    private final NotificationMails mails = new NotificationMails(run, queue, texts, service);

    @BeforeEach
    void setUp() {
        when(service.isConfigured()).thenReturn(true);
        when(queue.due()).thenReturn(List.of(1L, 2L));
        when(queue.begin(anyLong())).thenAnswer(call -> Optional.of(new Attempt(call.getArgument(0), 7, 1, true,
                List.of(new Notification(new NotificationEvent(NotificationType.EXPIRED, 3, 4L))))));
        when(texts.of(any(), anyBoolean())).thenReturn(Optional.of(CONTENT));
        when(service.send(anyLong(), any())).thenReturn(new MailResult(MailStatus.SENT, "a@example.org", false));
    }

    @AfterEach
    void close() {
        mails.close();
        Thread.interrupted(); // set by some of the tests
    }

    private static MailResult failed(MailStatus status, boolean mayHaveArrived) {
        return new MailResult(status, "a@example.org", mayHaveArrived);
    }

    @Test // FM-N-4
    void withoutMailServer_nothingIsTouched() {
        when(service.isConfigured()).thenReturn(false);

        mails.sendDue();

        verifyNoInteractions(queue);
    }

    @Test // FM-N-4: the mail server was taken out of the settings a moment ago
    void settingsRemovedMeanwhile_freeTheNotifications() {
        when(service.send(anyLong(), any())).thenReturn(new MailResult(MailStatus.NOT_CONFIGURED, null, false));

        mails.sendDue();

        verify(queue).withdraw(1);
        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue, never()).markSent(anyLong(), any());
    }

    @Test // D56 h: nothing was sent yet, so it is tried again
    void unreadableStock_isTriedAgain() {
        when(texts.of(any(), anyBoolean())).thenThrow(new CannotAcquireLockException("busy"));

        mails.sendDue();

        verify(queue).tryAgainLater(1);
        verify(queue).tryAgainLater(2);
        verify(service, never()).send(anyLong(), any());
    }

    @Test // FM-N-2: nothing of it is so any more
    void nothingLeftToSay_isNotSent() {
        when(texts.of(any(), anyBoolean())).thenReturn(Optional.empty());

        mails.sendDue();

        verify(service, never()).send(anyLong(), any());
        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue).giveUp(1); // nothing was mailed, so it does not count as mailed
        verify(queue).giveUp(2);
    }

    @Test // D56 h: a defect in one mail keeps no other from being sent, and it may have arrived
    void defectInOneMail_leavesTheOthers() {
        when(service.send(anyLong(), any())).thenThrow(new IllegalStateException("defect"))
                .thenReturn(new MailResult(MailStatus.SENT, "a@example.org", false));

        mails.sendDue();

        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue, never()).markSent(eq(1L), any());
        verify(queue).markSent(eq(2L), any());
    }

    @Test // FM-N-2: the next run tries again
    void failedPlan_isOnlyLogged() {
        doThrow(new CannotAcquireLockException("busy")).when(queue).plan(anyBoolean());

        assertThatCode(mails::sendDue).doesNotThrowAnyException();
        verify(service, never()).send(anyLong(), any());
    }

    @Test // FM-N-2: the schedule only hands over, and a round that is still at work is never joined by a second one
    void rounds_runOneAtATimeInTheirOwnThread() throws Exception {
        CompletableFuture<Thread> sender = new CompletableFuture<>();
        CountDownLatch answer = new CountDownLatch(1);
        when(service.send(anyLong(), any())).thenAnswer(_ -> {
            sender.complete(Thread.currentThread());
            answer.await();
            return failed(MailStatus.SENT, true);
        });

        mails.run();
        assertThat(sender.get(WAIT_SECONDS, TimeUnit.SECONDS)).isNotSameAs(Thread.currentThread());
        mails.run();
        mails.run();
        answer.countDown();

        verify(queue, timeout(WAIT_SECONDS * 1000)).markSent(eq(2L), any());
        mails.close();
        verify(service, times(1)).isConfigured();
    }

    @ParameterizedTest // FM-N-2: a server that is down is not asked again in this round; the others count no attempt
    @CsvSource({"SERVER_UNREACHABLE, false", "TIMEOUT, false", "TIMEOUT, true"})
    void serverDown_endsTheRound(MailStatus status, boolean mayHaveArrived) {
        when(service.send(anyLong(), any())).thenReturn(failed(status, mayHaveArrived));

        mails.sendDue();

        verify(queue).begin(1);
        verify(queue, never()).begin(2);
        verify(queue, times(mayHaveArrived ? 0 : 1)).tryAgainLater(1);
    }

    @ParameterizedTest // D56 h: whoever is to blame, it has certainly not arrived: free for the next daily mail
    @EnumSource(value = MailStatus.class, names = {"ENCRYPTION_FAILED", "AUTHENTICATION_FAILED", "SENDER_REFUSED",
        "RECIPIENT_REFUSED", "USER_INACTIVE", "ADDRESS_MISSING", "NOT_SENT"})
    void failureForGood_givesUpTheMailOnly(MailStatus status) {
        when(service.send(anyLong(), any())).thenReturn(failed(status, false));

        mails.sendDue();

        verify(queue).giveUp(1);
        verify(queue).giveUp(2);
        verify(queue, never()).tryAgainLater(anyLong());
    }

    @ParameterizedTest // D56 h: only a mail that may have arrived is final, as noted at the beginning of the attempt
    @EnumSource(value = MailStatus.class, names = {"SERVER_UNREACHABLE", "TIMEOUT", "NOT_SENT"})
    void unclearFailure_isFinal(MailStatus status) {
        when(service.send(anyLong(), any())).thenReturn(failed(status, true));

        mails.sendDue();

        verify(queue, never()).giveUp(anyLong());
        verify(queue, never()).tryAgainLater(anyLong());
        verify(queue, never()).takeBackAttempt(anyLong());
        verify(queue, never()).withdraw(anyLong());
        verify(queue, times(status == MailStatus.NOT_SENT ? 1 : 0)).begin(2);
    }

    @ParameterizedTest // FM-N-2, D56 h: the application ends during the first mail; the second is not begun
    @CsvSource({"false, 1", "true, 0"})
    void interruptedMail_isTakenBackUnlessItMayHaveArrived(boolean mayHaveArrived, int takenBack) {
        when(service.send(anyLong(), any())).thenAnswer(_ -> {
            Thread.currentThread().interrupt();
            return failed(MailStatus.NOT_SENT, mayHaveArrived);
        });
        doAnswer(_ -> {
            assertThat(Thread.currentThread().isInterrupted()).as("noting it is not disturbed").isFalse();
            return null;
        }).when(queue).takeBackAttempt(1);

        mails.sendDue();

        assertThat(Thread.currentThread().isInterrupted()).isTrue();
        verify(queue, times(takenBack)).takeBackAttempt(1);
        verify(queue, never()).giveUp(anyLong());
        verify(queue, never()).begin(2);
    }

    @Test // FM-N-1, FM-N-2: the daily mail says what is so now; every other round reads no stock
    void dailyMail_isPrecededByAComparison() {
        mails.sendDue();
        verify(run, never()).compareAll();
        verify(queue).plan(false);

        when(queue.isCollectedMailDue()).thenReturn(true);
        mails.sendDue();
        InOrder order = inOrder(run, queue);
        order.verify(run).compareAll();
        order.verify(queue).plan(true);
    }

    @Test // FM-N-2: only the collected mail waits for a comparison; those at once and the retries are sent
    void failedComparison_holdsUpOnlyTheCollectedMail() {
        when(queue.isCollectedMailDue()).thenReturn(true);
        doThrow(new CannotAcquireLockException("busy")).when(run).compareAll();

        mails.sendDue();

        verify(queue).plan(false);
        verify(queue, never()).plan(true);
        verify(queue).markSent(eq(1L), any());
        verify(queue).markSent(eq(2L), any());
    }

    @Test // FM-N-2, D56 h: the application ends while the server is silent: the mail is cut short, and what became of
    // it is noted before the connections of the database are closed
    void close_interruptsTheMailAndWaitsForItsNote() throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        when(service.send(anyLong(), any())).thenAnswer(_ -> silentServer(sending));
        CompletableFuture<Boolean> noted = new CompletableFuture<>();
        Thread closing = new Thread(mails::close);
        doAnswer(_ -> {
            Awaitility.await().atMost(Duration.ofSeconds(WAIT_SECONDS)).until(() -> Set.of(
                    Thread.State.TIMED_WAITING, Thread.State.TERMINATED).contains(closing.getState()));
            return noted.complete(closing.isAlive());
        }).when(queue).takeBackAttempt(1);
        mails.run();
        assertThat(sending.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

        closing.start();
        closing.join(Duration.ofSeconds(WAIT_SECONDS));

        assertThat(closing.isAlive()).as("still closing").isFalse();
        assertThat(noted).as("noted while it was closing").isCompletedWithValue(true);
        verify(queue, never()).begin(2);
    }

    /** Never answers; ends like {@link MailService#send} when it is interrupted. */
    private static MailResult silentServer(CountDownLatch sending) {
        sending.countDown();
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        return failed(MailStatus.NOT_SENT, false);
    }
}
