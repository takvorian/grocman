package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** FM-N-2: which channels an event uses and which users it reaches, by the settings as they are now. */
@Service
public class NotificationRecipients {

    private final SettingsService settings;
    private final NotificationSettings definitions;
    private final UserDirectory users;

    public NotificationRecipients(SettingsService settings, NotificationSettings definitions, UserDirectory users) {
        this.settings = settings;
        this.definitions = definitions;
        this.users = users;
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
        if (!isEnabled(type, NotificationChannel.EMAIL)) {
            return List.of();
        }
        return users.contacts(settings.value(NotificationSettings.MAIL_RECIPIENTS)).stream()
                .filter(user -> user.active() && user.email() != null)
                .filter(user -> !hasUnsubscribed(user.id(), type)).toList();
    }
}
