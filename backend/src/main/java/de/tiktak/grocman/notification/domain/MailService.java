package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.domain.SettingsView;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends mails to users (FM-N-4), with the settings as they are now and in the language of the recipient, never that of
 * the request. What prevents a mail is a {@link MailResult}, not an exception.
 */
@Service
public class MailService {

    private final UserDirectory users;
    private final SettingsService settings;
    private final NotificationSettings definitions;
    private final MailTexts texts;
    private final SmtpClient client;
    private final Clock clock;

    MailService(UserDirectory users, SettingsService settings, NotificationSettings definitions, MailTexts texts,
            SmtpClient client, Clock clock) {
        this.users = users;
        this.settings = settings;
        this.definitions = definitions;
        this.texts = texts;
        this.client = client;
        this.clock = clock;
    }

    /** Whether a mail server and a sender are set; without them every {@link #send} is {@code NOT_CONFIGURED}. */
    public boolean isConfigured() {
        return account().isPresent();
    }

    /**
     * Sends a mail and waits until the mail server has answered, at most 25 seconds. When the waiting thread is
     * interrupted, it ends at once with {@code NOT_SENT}, {@link MailResult#mayHaveArrived} as ever, and the thread
     * stays interrupted.
     *
     * @throws IllegalStateException inside a transaction: its connection and its locks would wait for the mail server
     */
    public MailResult send(long userId, MailContent content) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Mails must be sent outside a transaction");
        }
        Optional<UserContact> user = users.contact(userId).filter(UserContact::active);
        if (user.isEmpty()) {
            return new MailResult(MailStatus.USER_INACTIVE, null, false);
        }
        if (user.get().email() == null) {
            return new MailResult(MailStatus.ADDRESS_MISSING, null, false);
        }
        SmtpClient.Delivery delivery = account().map(account -> send(account, user.get(), content))
                .orElse(SmtpClient.Delivery.none(MailStatus.NOT_CONFIGURED));
        return new MailResult(delivery.status(), user.get().email(), delivery.mayHaveArrived());
    }

    private SmtpClient.Delivery send(MailAccount account, UserContact user, MailContent content) {
        InternetAddress recipient;
        try {
            recipient = MailMessage.address(user.email(), user.displayName());
        } catch (AddressException noAddress) {
            return SmtpClient.Delivery.none(MailStatus.RECIPIENT_REFUSED);
        }
        return client.send(account, message(account, recipient, texts.language(user), content));
    }

    private MailMessage message(MailAccount account, InternetAddress recipient, Locale language,
            MailContent content) {
        try {
            InternetAddress sender = MailMessage.address(account.senderAddress(), account.senderName());
            return MailMessage.of(sender, recipient, texts.subject(content, language), texts.body(content, language),
                    clock.instant());
        } catch (MessagingException defect) {
            throw new IllegalStateException("The mail could not be built", defect);
        }
    }

    private Optional<MailAccount> account() {
        SettingsView stored = settings.view(); // Q-SEC-9: the password goes only to the server it was saved with
        String host = stored.value(definitions.smtpHost());
        String sender = stored.value(NotificationSettings.SENDER_ADDRESS);
        if (host.isEmpty() || sender.isEmpty()) {
            return Optional.empty();
        }
        String username = stored.value(NotificationSettings.SMTP_USERNAME);
        return Optional.of(new MailAccount(host, stored.value(definitions.smtpPort()).intValue(),
                stored.value(definitions.smtpSecurity()), username.isEmpty() ? null : username,
                stored.secret(definitions.smtpPassword()).orElse(""), sender,
                stored.value(NotificationSettings.SENDER_NAME)));
    }
}
