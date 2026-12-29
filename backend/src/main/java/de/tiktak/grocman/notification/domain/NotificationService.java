package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.notification.persistence.NotificationReadRepository;
import de.tiktak.grocman.notification.persistence.NotificationRepository;
import de.tiktak.grocman.notification.persistence.NotificationSpecifications;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The notifications of the signed-in user (W00.5, API-SYS). */
@Service
public class NotificationService {

    /**
     * Attempts to mark: one is lost only when another transaction has just marked or removed one of the notifications,
     * and the next one sees that. More tabs than this do not mark the same at the same moment.
     */
    static final int MAX_ATTEMPTS = 5;
    private static final String READ_ONCE = "uk_notification_read_notification_user";
    private static final String NOTIFICATION_KEY = "fk_notification_read_notification";

    private final NotificationRepository notifications;
    private final NotificationReadRepository reads;
    private final NotificationViews views;
    private final NotificationRecipients recipients;
    private final UserDirectory users;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final TransactionTemplate transactions;

    NotificationService(NotificationRepository notifications, NotificationReadRepository reads,
            NotificationViews views, NotificationRecipients recipients, UserDirectory users, CurrentUser currentUser,
            Clock clock, PlatformTransactionManager manager) {
        this.notifications = notifications;
        this.reads = reads;
        this.views = views;
        this.recipients = recipients;
        this.users = users;
        this.currentUser = currentUser;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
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
        if (mark(List.of(id)).isEmpty()) {
            throw new NotFoundException(ErrorCodes.NOT_FOUND);
        }
    }

    /**
     * Marks these as read by the signed-in user, all in one transaction (W00.5). One that does not exist any more needs
     * no mark; those that have one keep it.
     */
    public void markRead(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            mark(ids);
        }
    }

    /**
     * @return those of them that exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when every attempt was lost
     */
    private List<Long> mark(Collection<Long> ids) {
        long userId = currentUser.require().id();
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                return transactions.execute(_ -> mark(ids, userId));
            } catch (DataIntegrityViolationException rejected) {
                if (!isLost(rejected)) {
                    throw rejected;
                }
            }
        }
        throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
    }

    /** One of them was marked by another request, or removed by the clean-up, since this attempt read them. */
    private static boolean isLost(DataIntegrityViolationException rejected) {
        return UniqueViolations.isViolated(rejected, READ_ONCE)
                || UniqueViolations.isViolated(rejected, NOTIFICATION_KEY);
    }

    /**
     * The marks go with their user, so the user is locked before anything else, as {@link NotificationCleanUp} does: it
     * would otherwise hold the user and wait for a notification while this holds the notification and waits for the
     * user. The lock is shared, so that no booking of the user is waited for. The marks are written in the order of the
     * notifications, in which these are written and removed too.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user was deleted meanwhile
     */
    private List<Long> mark(Collection<Long> ids, long userId) {
        if (!users.lockShared(userId)) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        List<Long> existing = notifications.findExistingIds(ids);
        if (!existing.isEmpty()) {
            Set<Long> read = reads.findReadIds(userId, existing);
            Instant now = clock.instant();
            reads.saveAllAndFlush(existing.stream().filter(id -> !read.contains(id))
                    .map(id -> new NotificationRead(id, userId, now)).toList());
        }
        return existing;
    }
}
