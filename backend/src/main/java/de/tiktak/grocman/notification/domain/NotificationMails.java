package de.tiktak.grocman.notification.domain;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the mails about notifications (FM-N-2, FM-N-4): the daily one, "to chill" at once, and those that failed for
 * now once more. One after the other, each user's by itself, in a thread of their own: a mail server that does not
 * answer holds up nothing else. The log names the number of the user, never an address and nothing the mail server
 * said.
 */
@Component
public class NotificationMails implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationMails.class);
    /** For noting what became of the mail during which the application was stopped. */
    private static final Duration LAST_NOTES = Duration.ofSeconds(10);

    private final NotificationRun notifications;
    private final NotificationMailQueue queue;
    private final NotificationMailTexts texts;
    private final MailService mails;
    /** Holds no queue: while a round is under way, or once the application ends, another one is dropped. */
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), Thread.ofPlatform().daemon().name("notification-mails").factory(),
            new ThreadPoolExecutor.DiscardPolicy());

    NotificationMails(NotificationRun notifications, NotificationMailQueue queue, NotificationMailTexts texts,
            MailService mails) {
        this.notifications = notifications;
        this.queue = queue;
        this.texts = texts;
        this.mails = mails;
    }

    /** Only hands over; never two rounds at once. */
    @Scheduled(initialDelayString = "${grocman.notification.mail.first-delay}",
            fixedDelayString = "${grocman.notification.mail.interval}")
    public void run() {
        executor.execute(this::sendDue);
    }

    /**
     * One round. Without a mail server nothing is planned either: once there is one, only what is open then is mailed.
     * The collected mail says what is so now, not what was so at the last hourly run: the day may have changed since.
     */
    void sendDue() {
        try {
            if (!mails.isConfigured()) {
                return;
            }
            boolean collected = queue.isCollectedMailDue();
            if (collected) {
                notifications.compareAll();
            }
            queue.plan(collected);
            sendAll(queue.due());
        } catch (RuntimeException failed) {
            LOG.warn("The mails about notifications could not be prepared; the next run tries again", failed);
        }
    }

    /** Until the mail server turns out to be down or the application ends: the others stay due and count no attempt. */
    private void sendAll(List<Long> due) {
        for (long mailId : due) {
            if (Thread.currentThread().isInterrupted() || !send(mailId)) {
                return;
            }
        }
    }

    /**
     * An exception out of {@link MailService#send} says nothing about how far the mail has come: it counts as perhaps
     * arrived, as noted at the beginning of the attempt, and is never sent again (D56 h).
     *
     * @return whether the next mail has a chance
     */
    private boolean send(long mailId) {
        try {
            return queue.begin(mailId).filter(attempt -> !attempt.notifications().isEmpty()).map(this::send)
                    .orElse(true);
        } catch (RuntimeException failed) {
            LOG.warn("Mail {} about notifications failed unexpectedly", mailId, failed);
            return true;
        }
    }

    private boolean send(NotificationMailQueue.Attempt attempt) {
        Optional<MailContent> content;
        try {
            content = texts.of(attempt.notifications(), attempt.collected());
        } catch (RuntimeException unread) {
            LOG.warn("The stock could not be read for mail {} about notifications", attempt.mailId(), unread);
            tryAgainLater(attempt);
            return true;
        }
        if (content.isEmpty()) {
            return true;
        }
        MailResult result = mails.send(attempt.userId(), content.get());
        boolean stopped = Thread.interrupted(); // what is noted now must not fail because of it
        try {
            conclude(attempt, result, stopped);
        } finally {
            if (stopped) {
                Thread.currentThread().interrupt();
            }
        }
        return !result.isServerDown();
    }

    private void conclude(NotificationMailQueue.Attempt attempt, MailResult result, boolean stopped) {
        if (result.isSent()) {
            queue.markSent(attempt.mailId(), attempt.notifications().stream().map(Notification::getId).toList());
        } else if (result.status() == MailStatus.NOT_CONFIGURED) {
            queue.withdraw(attempt.mailId()); // the settings were changed a moment ago
        } else if (result.mayHaveArrived()) {
            LOG.warn("Mail {} about notifications to user {} may have arrived: {}; it is not sent again",
                    attempt.mailId(), attempt.userId(), result.status());
        } else if (stopped) {
            queue.takeBackAttempt(attempt.mailId());
        } else if (result.isTemporary()) {
            LOG.warn("Mail {} about notifications to user {} failed for now: {} (attempt {} of {})", attempt.mailId(),
                    attempt.userId(), result.status(), attempt.number(), NotificationMail.MAX_ATTEMPTS);
            tryAgainLater(attempt);
        } else if (result.concernsRecipient()) {
            LOG.warn("Mail {} about notifications to user {} failed: {}; it is not sent again", attempt.mailId(),
                    attempt.userId(), result.status());
        } else {
            LOG.warn("Mail {} about notifications to user {} failed: {}; please check the settings of the mail server. "
                    + "What is still so then goes into the next daily mail", attempt.mailId(), attempt.userId(),
                    result.status());
            queue.giveUp(attempt.mailId());
        }
    }

    private void tryAgainLater(NotificationMailQueue.Attempt attempt) {
        if (!queue.tryAgainLater(attempt.mailId())) {
            LOG.warn("Mail {} about notifications to user {} is given up", attempt.mailId(), attempt.userId());
        }
    }

    /** Stops the mail under way and waits until it is noted what became of it. */
    @Override
    public void close() {
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(LAST_NOTES.toSeconds(), TimeUnit.SECONDS)) {
                LOG.warn("The mail under way did not end in time; it is not sent again");
            }
        } catch (InterruptedException impatient) {
            Thread.currentThread().interrupt();
        }
    }
}
