package de.tiktak.grocman.notification.domain;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the mails about notifications (FM-N-2, FM-N-4): the daily one, "to chill" at once, and those that failed for
 * now once more. One after the other, each user's by itself. The log names the number of the user, never an address and
 * nothing the mail server said.
 */
@Component
public class NotificationMails {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationMails.class);

    private final NotificationMailQueue queue;
    private final NotificationMailTexts texts;
    private final MailService mails;

    NotificationMails(NotificationMailQueue queue, NotificationMailTexts texts, MailService mails) {
        this.queue = queue;
        this.texts = texts;
        this.mails = mails;
    }

    /** Without a mail server nothing is planned either: once there is one, only what is open then is mailed. */
    @Scheduled(initialDelayString = "${grocman.notification.mail.first-delay}",
            fixedDelayString = "${grocman.notification.mail.interval}")
    public void run() {
        if (!mails.isConfigured()) {
            return;
        }
        try {
            queue.plan();
            queue.due().forEach(this::send);
        } catch (RuntimeException failed) {
            LOG.warn("The mails about notifications could not be prepared; the next run tries again", failed);
        }
    }

    private void send(long mailId) {
        try {
            queue.begin(mailId).filter(attempt -> !attempt.notifications().isEmpty()).ifPresent(this::send);
        } catch (RuntimeException failed) {
            LOG.warn("Mail {} about notifications failed; it is not sent again", mailId, failed);
        }
    }

    private void send(NotificationMailQueue.Attempt attempt) {
        Optional<MailContent> content;
        try {
            content = texts.of(attempt.notifications(), attempt.collected());
        } catch (RuntimeException unread) {
            LOG.warn("The stock could not be read for mail {} about notifications", attempt.mailId(), unread);
            tryAgainLater(attempt);
            return;
        }
        if (content.isPresent()) {
            conclude(attempt, mails.send(attempt.userId(), content.get()));
        }
    }

    private void conclude(NotificationMailQueue.Attempt attempt, MailResult result) {
        if (result.isSent()) {
            queue.markSent(attempt.mailId(), attempt.notifications().stream().map(Notification::getId).toList());
        } else if (result.status() == MailStatus.NOT_CONFIGURED) {
            queue.withdraw(attempt.mailId()); // the settings were changed a moment ago
        } else if (result.isTemporary() && !result.mayHaveArrived()) {
            LOG.warn("Mail {} about notifications to user {} failed for now: {} (attempt {} of {})", attempt.mailId(),
                    attempt.userId(), result.status(), attempt.number(), NotificationMail.MAX_ATTEMPTS);
            tryAgainLater(attempt);
        } else {
            LOG.warn("Mail {} about notifications to user {} failed: {}; it is not sent again", attempt.mailId(),
                    attempt.userId(), result.status());
        }
    }

    private void tryAgainLater(NotificationMailQueue.Attempt attempt) {
        if (!queue.tryAgainLater(attempt.mailId())) {
            LOG.warn("Mail {} about notifications to user {} is given up", attempt.mailId(), attempt.userId());
        }
    }
}
