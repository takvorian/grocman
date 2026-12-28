package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationSpecifications;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The notifications of the signed-in user (W00.5, API-SYS). */
@Service
public class NotificationService {

    static final String READ_ONCE = "uk_notification_read_notification_user";

    private final NotificationRepository notifications;
    private final NotificationReadRepository reads;
    private final NotificationViews views;
    private final NotificationRecipients recipients;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final TransactionTemplate transactions;

    NotificationService(NotificationRepository notifications, NotificationReadRepository reads,
            NotificationViews views, NotificationRecipients recipients, CurrentUser currentUser, Clock clock,
            PlatformTransactionManager manager) {
        this.notifications = notifications;
        this.reads = reads;
        this.views = views;
        this.recipients = recipients;
        this.currentUser = currentUser;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
    }

    /** @param read whether the signed-in user has read it */
    public record Shown(NotificationView notification, boolean read) {
    }

    /**
     * The events that use the channel and that the user has not unsubscribed from (FM-N-2).
     *
     * @param since see {@link NotificationFilter}
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<Shown> list(NotificationChannel channel, @Nullable Instant since, boolean unreadOnly,
            Pageable pageable) {
        long userId = currentUser.require().id();
        Set<NotificationType> types = Arrays.stream(NotificationType.values())
                .filter(type -> recipients.isEnabled(type, channel) && !recipients.hasUnsubscribed(userId, type))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(NotificationType.class)));
        if (types.isEmpty()) {
            return Page.empty(pageable);
        }
        Page<Notification> page = notifications.findAll(NotificationSpecifications.matching(
                new NotificationFilter(userId, types, since, unreadOnly)), pageable);
        List<Long> ids = page.map(Notification::getId).getContent();
        Set<Long> read = ids.isEmpty() ? Set.of() : reads.findReadIds(userId, ids);
        return new PageImpl<>(views.of(page.getContent()).stream()
                .map(view -> new Shown(view, read.contains(view.id()))).toList(), pageable, page.getTotalElements());
    }

    /** Marks it as read by the signed-in user; a second time changes nothing. */
    public void markRead(long id) {
        long userId = currentUser.require().id();
        try {
            transactions.executeWithoutResult(_ -> markRead(id, userId));
        } catch (DataIntegrityViolationException rejected) {
            if (!UniqueViolations.isViolated(rejected, READ_ONCE)) {
                throw rejected;
            } // else another request of the same user has just done it
        }
    }

    private void markRead(long id, long userId) {
        if (!notifications.existsById(id)) {
            throw new NotFoundException(ErrorCodes.NOT_FOUND);
        }
        if (!reads.existsByNotificationIdAndUserId(id, userId)) {
            reads.saveAndFlush(new NotificationRead(id, userId, clock.instant()));
        }
    }
}
