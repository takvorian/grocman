package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.security.domain.UserContact;
import de.tiktak.grocman.security.domain.UserDirectory;
import de.tiktak.grocman.setting.domain.SettingDefinition;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.testsupport.SettingsReplacedWhileRead;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FM-N-4, Q-SEC-9: which account a mail is sent with. */
class MailServiceTest {

    private static final long USER_ID = 7;
    private static final MailAccount FIRST = new MailAccount("one.example.org", 587, SmtpSecurity.STARTTLS,
            "user-one", "password-one", "one@example.org", "One");
    private static final MailAccount SECOND = new MailAccount("two.example.org", 465, SmtpSecurity.TLS,
            "user-two", "password-two", "two@example.org", "Two");

    private final NotificationSettings definitions =
            new NotificationSettings(new SmtpEnvironment(null, null, null, null));
    private final UserDirectory users = mock(UserDirectory.class);
    private final MailTexts texts = mock(MailTexts.class);
    private final SmtpClient client = mock(SmtpClient.class);

    @Test // Q-SEC-9: all settings of the server are replaced while they are read; every mail uses one set of them
    void replacedSettings_neverSendAPasswordToTheOtherServer() {
        when(users.contact(USER_ID)).thenReturn(
                Optional.of(new UserContact(USER_ID, "Ada", "ada@example.org", "en", true)));
        when(texts.language(any())).thenReturn(Locale.ENGLISH);
        when(texts.subject(any(), any())).thenReturn("Subject");
        when(texts.body(any(), any())).thenReturn("Body");
        when(client.send(any(), any())).thenReturn(SmtpClient.Delivery.none(MailStatus.SENT));
        SettingsService settings = SettingsReplacedWhileRead.of(values(FIRST), values(SECOND));
        MailService mails = new MailService(users, settings, definitions, texts, client,
                Clock.fixed(Instant.parse("2026-01-15T10:00:00Z"), ZoneOffset.UTC));

        mails.send(USER_ID, mock(MailContent.class));
        mails.send(USER_ID, mock(MailContent.class));

        ArgumentCaptor<MailAccount> accounts = ArgumentCaptor.forClass(MailAccount.class);
        verify(client, times(2)).send(accounts.capture(), any());
        assertThat(accounts.getAllValues().equals(List.of(FIRST, SECOND)))
                .as("used %s", accounts.getAllValues().stream()
                        .map(account -> account + " with " + account.password()).toList()).isTrue();
    }

    private Map<SettingDefinition<?>, String> values(MailAccount account) {
        return Map.of(definitions.smtpHost(), account.host(),
                definitions.smtpPort(), Integer.toString(account.port()),
                definitions.smtpSecurity(), account.security().name(),
                NotificationSettings.SMTP_USERNAME, account.username(),
                definitions.smtpPassword(), account.password(),
                NotificationSettings.SENDER_ADDRESS, account.senderAddress(),
                NotificationSettings.SENDER_NAME, account.senderName());
    }
}
