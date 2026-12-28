package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.security.domain.UserDirectory;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * W23.2 "Vorschau": the daily mail to the signed-in user as it would be now (FM-N-2, FM-N-4). It goes the way of a real
 * one, with the same rules for the stock, the recipient, what is news and the words, but plans, notes and sends nothing
 * and locks nothing.
 */
@Service
public class DailyMailPreviewService {

    private final CurrentUser currentUser;
    private final NotificationRecipients recipients;
    private final NotificationRun run;
    private final NotificationMailQueue queue;
    private final NotificationMailTexts contents;
    private final MailTexts texts;
    private final UserDirectory users;
    private final TransactionTemplate snapshot;

    DailyMailPreviewService(CurrentUser currentUser, NotificationRecipients recipients, NotificationRun run,
            NotificationMailQueue queue, NotificationMailTexts contents, MailTexts texts, UserDirectory users,
            PlatformTransactionManager manager) {
        this.currentUser = currentUser;
        this.recipients = recipients;
        this.run = run;
        this.queue = queue;
        this.contents = contents;
        this.texts = texts;
        this.users = users;
        this.snapshot = new TransactionTemplate(manager);
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    public DailyMailPreview forCurrentUser() {
        long userId = currentUser.require().id();
        List<MailReach> reach = recipients.mailReach(userId);
        Set<NotificationType> meant = reach.stream().filter(MailReach::isMeant).map(MailReach::type)
                .collect(Collectors.toSet());
        return new DailyMailPreview(commonObstacle(reach), meant.isEmpty() ? null : write(userId, meant));
    }

    /** Of the events that do not reach the user the one that comes nearest; none as soon as one event does. */
    private static @Nullable MailObstacle commonObstacle(List<MailReach> reach) {
        List<MailObstacle> obstacles = reach.stream().map(MailReach::obstacle).filter(Objects::nonNull).toList();
        return obstacles.size() < reach.size() ? null : obstacles.stream().max(Comparator.naturalOrder()).orElse(null);
    }

    private DailyMailPreview.@Nullable Written write(long userId, Set<NotificationType> meant) {
        Optional<MailContent> content = snapshot.execute(_ -> contents.of(queue.news(userId, run.openAfterwards()
                .stream().filter(one -> meant.contains(one.getType())).toList()), true));
        return content.flatMap(found -> users.contact(userId).map(user -> write(user, found))).orElse(null);
    }

    private DailyMailPreview.Written write(UserContact user, MailContent content) {
        Locale language = texts.language(user);
        return new DailyMailPreview.Written(language, texts.subject(content, language),
                texts.paragraphs(content, language));
    }
}
