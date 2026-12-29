package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.notification.persistence.MailedNotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationGuardRepository;
import de.tiktak.grocman.notification.persistence.NotificationMailRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which mails about notifications there are to send, and what became of them (FM-N-2). Every method is a short
 * transaction of its own; the mail server is asked in between, outside of all of them ({@link NotificationMails}).
 */
@Component
class NotificationMailQueue {

    /**
     * An attempt that has begun.
     *
     * @param notifications what is still open and still wanted by the user; may be empty
     */
    record Attempt(long mailId, long userId, int number, boolean collected, List<Notification> notifications) {
    }

    private final NotificationRepository notifications;
    private final NotificationMailRepository mails;
    private final MailedNotificationRepository contents;
    private final NotificationGuardRepository guard;
    private final NotificationRecipients recipients;
    private final SettingsService settings;
    private final Clock clock;

    NotificationMailQueue(NotificationRepository notifications, NotificationMailRepository mails,
            MailedNotificationRepository contents, NotificationGuardRepository guard,
            NotificationRecipients recipients, SettingsService settings, Clock clock) {
        this.notifications = notifications;
        this.mails = mails;
        this.contents = contents;
        this.guard = guard;
        this.recipients = recipients;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public boolean isCollectedMailDue() {
        Instant now = clock.instant();
        return isCollectedMailDue(guard.read(), now, LocalDate.ofInstant(now, settings.timeZone()));
    }

    /**
     * Plans the mails for what is open and in no mail to its recipients yet: once a day everything, from the set time
     * on, and "to chill" at any time if the installation wants it at once.
     *
     * @param collected whether the collected mail may be planned: the notifications have been brought up to date for it
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void plan(boolean collected) {
        NotificationGuard state = guard.lock();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, settings.timeZone());
        if (collected && isCollectedMailDue(state, now, today)) {
            state.setCollectedOn(today);
            mails.findWaitingOfDaysBefore(today).forEach(NotificationMail::giveUp); // the new one says what is still so
            plan(notifications.findOpen(), today, now);
        } else if (settings.value(NotificationSettings.TO_CHILL_AT_ONCE)) {
            plan(notifications.findOpenOfType(NotificationType.TO_CHILL), null, now);
        }
    }

    /**
     * From the set time until the end of the day, so a server that was down makes up for it. When the clock is put
     * forward over the set time, it is due that much later; of a time that exists twice the first counts.
     */
    private boolean isCollectedMailDue(NotificationGuard state, Instant now, LocalDate today) {
        LocalDate last = state.getCollectedOn();
        return (last == null || last.isBefore(today)) && !now.isBefore(today
                .atTime(settings.value(NotificationSettings.DAILY_MAIL_TIME)).atZone(settings.timeZone()).toInstant());
    }

    private void plan(List<Notification> open, @Nullable LocalDate day, Instant now) {
        if (open.isEmpty()) {
            return;
        }
        Map<Long, Map<Long, MailedNotification>> mailed = new HashMap<>();
        contents.findOfOpenNotifications().forEach(one -> mailed
                .computeIfAbsent(one.getUserId(), _ -> new HashMap<>()).put(one.getNotificationId(), one));
        byRecipient(open).forEach((userId, wanted) -> {
            Map<Long, MailedNotification> before = mailed.getOrDefault(userId, Map.of());
            List<Notification> news = wanted.stream().filter(one -> isNews(before.get(one.getId()), day)).toList();
            if (!news.isEmpty()) {
                NotificationMail mail = mails.save(new NotificationMail(userId, day, now));
                news.forEach(one -> put(one, before.get(one.getId()), mail));
            }
        });
    }

    private SequencedMap<Long, List<Notification>> byRecipient(List<Notification> open) {
        SequencedMap<Long, List<Notification>> byUser = new TreeMap<>();
        open.stream().collect(Collectors.groupingBy(Notification::getType)).forEach((type, ofType) ->
                recipients.mailRecipients(type).forEach(user ->
                        byUser.computeIfAbsent(user.id(), _ -> new ArrayList<>()).addAll(ofType)));
        return byUser;
    }

    /** What was in a mail that was given up goes into the next collected mail, never into another one at once. */
    private static boolean isNews(@Nullable MailedNotification before, @Nullable LocalDate day) {
        return before == null || day != null && before.getMail().yieldsTo(day);
    }

    /**
     * W23.2: what of these the collected mail to the user would name if it were planned now. Plans nothing.
     *
     * @param open open or about to be reported, of events the user gets mails for
     */
    @Transactional(readOnly = true)
    public List<Notification> news(long userId, List<Notification> open) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), settings.timeZone());
        Map<Long, MailedNotification> mailed = contents.findOfOpenNotifications().stream()
                .filter(one -> one.getUserId() == userId)
                .collect(Collectors.toMap(MailedNotification::getNotificationId, Function.identity()));
        return open.stream().filter(one -> isNews(mailed.get(one.getId()), today)).toList();
    }

    private void put(Notification notification, @Nullable MailedNotification before, NotificationMail mail) {
        if (before == null) {
            contents.save(new MailedNotification(mail, notification.getId()));
        } else {
            before.moveTo(mail);
        }
    }

    @Transactional(readOnly = true)
    public List<Long> due() {
        return mails.findDue(clock.instant());
    }

    /**
     * Notes the attempt before anything is sent: if the application ends in the middle of it, the mail may have
     * arrived and is not sent again. What the user does not want any more leaves the mail: it has not been mailed, and
     * is news should they want it again. Empty if there is nothing to do any more.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<Attempt> begin(long mailId) {
        return mails.findById(mailId).filter(mail -> mail.getNextAttemptAt() != null).map(mail -> {
            mail.beginAttempt();
            Map<NotificationType, Boolean> wanted = new HashMap<>();
            Map<Boolean, List<Notification>> open = notifications.findOpenOfMail(mailId).stream()
                    .collect(Collectors.partitioningBy(one -> wanted.computeIfAbsent(one.getType(),
                            type -> isWanted(mail.getUserId(), type))));
            if (!open.get(false).isEmpty()) {
                contents.removeFromMail(mailId, open.get(false).stream().map(Notification::getId).toList());
            }
            return new Attempt(mailId, mail.getUserId(), mail.getAttempts(), mail.isCollected(), open.get(true));
        });
    }

    private boolean isWanted(long userId, NotificationType type) {
        return recipients.mailRecipients(type).stream().anyMatch(user -> user.id() == userId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void markSent(long mailId, Collection<Long> notificationIds) {
        guard.lock();
        Instant now = clock.instant();
        mails.findById(mailId).ifPresent(mail -> mail.markSent(now));
        notifications.findAllById(notificationIds).forEach(one -> one.markMailed(now));
    }

    /** @return whether there is another attempt */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean tryAgainLater(long mailId) {
        return mails.findById(mailId).map(mail -> {
            mail.tryAgainLater(clock.instant());
            return !mail.isGivenUp();
        }).orElse(false);
    }

    /** After an attempt that certainly did not arrive, because the application ends: the next start sends it. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void takeBackAttempt(long mailId) {
        mails.findById(mailId).ifPresent(mail -> mail.takeBackAttempt(clock.instant()));
    }

    /** After an attempt that certainly did not arrive: what is still open goes into the next collected mail. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void giveUp(long mailId) {
        mails.findById(mailId).ifPresent(NotificationMail::giveUp);
    }

    /** As if it had never been planned: its notifications are free for the next mail. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdraw(long mailId) {
        mails.removeById(mailId);
    }
}
