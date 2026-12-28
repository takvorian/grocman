package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** FM-N-2: which channels an event uses and which users it reaches, by the settings as they are now. */
@Service
public class NotificationRecipients {

    private static final Comparator<UserContact> BY_NAME = Comparator
            .comparing((UserContact user) -> UniqueNames.comparisonKey(user.displayName()))
            .thenComparing(UserContact::id);

    private final SettingsService settings;
    private final NotificationSettings definitions;
    private final UserDirectory users;
    private final MailService mails;

    public NotificationRecipients(SettingsService settings, NotificationSettings definitions, UserDirectory users,
            MailService mails) {
        this.settings = settings;
        this.definitions = definitions;
        this.users = users;
        this.mails = mails;
    }

    /** Whether the channel is switched on for the event. */
    public boolean isEnabled(NotificationType type, NotificationChannel channel) {
        return settings.value(definitions.channels(type)).contains(channel);
    }

    /** Whether the user has unsubscribed from the event, which holds for every channel. */
    public boolean hasUnsubscribed(long userId, NotificationType type) {
        return settings.userValue(NotificationSettings.UNSUBSCRIBED, userId).orElse(Set.of()).contains(type);
    }

    /**
     * The users who receive a mail for the event, ordered by id: marked as recipients, active, with an e-mail address
     * and not unsubscribed from it. Nobody while the event does not use the channel {@code EMAIL}. One query, however
     * many users.
     */
    public List<UserContact> mailRecipients(NotificationType type) {
        return users.contacts(settings.value(NotificationSettings.MAIL_RECIPIENTS)).stream()
                .filter(user -> leftOutBecause(user, type) == null).toList();
    }

    /**
     * W23.5: for every event whether a mail about it reaches the user, and if not, why: by the rule of
     * {@link #mailRecipients}, and by what every mail needs to be sent. One query.
     */
    public List<MailReach> mailReach(long userId) {
        UserContact user = users.contact(userId).orElse(null);
        return Arrays.stream(NotificationType.values()).map(type -> new MailReach(type, obstacle(user, type)))
                .toList();
    }

    private @Nullable MailObstacle obstacle(@Nullable UserContact user, NotificationType type) {
        if (user == null) {
            return MailObstacle.USER_INACTIVE;
        }
        MailObstacle leftOut = leftOutBecause(user, type);
        if (leftOut != null) {
            return leftOut;
        }
        if (!mails.isConfigured()) {
            return MailObstacle.NO_MAIL_SERVER;
        }
        return MailMessage.isAddress(user.email()) ? null : MailObstacle.ADDRESS_INVALID;
    }

    /** The one rule who gets a mail for an event; {@code null}: this user does. */
    private @Nullable MailObstacle leftOutBecause(UserContact user, NotificationType type) {
        if (!user.active()) {
            return MailObstacle.USER_INACTIVE;
        }
        if (!settings.value(NotificationSettings.MAIL_RECIPIENTS).contains(user.id())) {
            return MailObstacle.NOT_A_RECIPIENT;
        }
        if (user.email() == null) {
            return MailObstacle.ADDRESS_MISSING;
        }
        if (!isEnabled(type, NotificationChannel.EMAIL)) {
            return MailObstacle.EVENT_NOT_MAILED;
        }
        return hasUnsubscribed(user.id(), type) ? MailObstacle.UNSUBSCRIBED : null;
    }

    /**
     * W23.2: everybody {@link NotificationSettings#MAIL_RECIPIENTS} can name, by name: all users, inactive ones too.
     */
    public List<UserContact> candidates() {
        return users.allContacts().stream().sorted(BY_NAME).toList();
    }
}
