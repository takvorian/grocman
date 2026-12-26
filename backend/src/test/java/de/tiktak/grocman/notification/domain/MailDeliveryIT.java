package de.tiktak.grocman.notification.domain;

import static de.tiktak.grocman.notification.domain.NotificationTestData.SMTP_PASSWORD;
import static de.tiktak.grocman.notification.domain.NotificationTestData.SMTP_USERNAME;
import static de.tiktak.grocman.notification.domain.NotificationTestData.mailServer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionOperations;

/**
 * FM-N-4, W23.2, Q-SEC-9: mails sent with the saved settings to a mail server inside this JVM and read back there, and
 * the test mail of the settings page with all its answers.
 */
@IntegrationTest
@Import(NotificationTestData.class)
@ExtendWith(OutputCaptureExtension.class)
class MailDeliveryIT {

    private static final String TEST_MAIL = "/api/v1/notifications/test-mail";
    private static final int LONGEST_LINE = 998;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private NotificationTestData data;

    @Autowired
    private MailService mails;

    @Autowired
    private TestUsers users;

    @Autowired
    private TransactionOperations transactions;

    private GreenMail mailbox;

    @BeforeEach
    void startMailServer() {
        data.resetSettings();
        mailbox = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
                .withConfiguration(new GreenMailConfiguration().withUser("grocman@example.org", SMTP_USERNAME,
                        SMTP_PASSWORD));
        mailbox.start();
    }

    @AfterEach
    void stopMailServer() {
        mailbox.stop();
        data.resetSettings();
    }

    @Test // W23.2, FM-N-4: in the language of the recipient, whatever the request asks for
    void testMail_arrivesInTheLanguageOfTheUser() throws Exception {
        data.change(mailServer(port(), true)).andExpect(status().isOk());
        long german = data.createUser("Jörg Müller", "joerg@example.org", "de");
        long english = data.createUser("Ann", "ann@example.org", "en");

        testMail(german, "en").andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value("joerg@example.org"));
        testMail(english, "de").andExpect(status().isOk());

        MimeMessage toGerman = mailbox.getReceivedMessages()[0];
        assertThat(toGerman.getSubject()).isEqualTo("GrocMan: Testmail");
        assertThat(text(toGerman)).isEqualTo("Dies ist eine Testmail. Mit den gespeicherten Einstellungen kann "
                + "GrocMan E-Mails versenden.\r\n\r\nSie erhalten sie, weil sie auf der Einstellungsseite für Ihren "
                + "Benutzer angefordert wurde.");
        assertThat(toGerman.getFrom()).containsExactly(
                new InternetAddress("grocman@example.org", "Küche, GrocMan", "UTF-8"));
        assertThat(((InternetAddress) toGerman.getFrom()[0]).getPersonal()).isEqualTo("Küche, GrocMan");
        InternetAddress recipient = (InternetAddress) toGerman.getRecipients(Message.RecipientType.TO)[0];
        assertThat(recipient.getAddress()).isEqualTo("joerg@example.org");
        assertThat(recipient.getPersonal()).isEqualTo("Jörg Müller");
        assertThat(mailbox.getReceivedMessages()[1].getSubject()).isEqualTo("GrocMan: test mail");
    }

    @Test // FM-N-4: any text of later packages: umlauts, a line longer than SMTP allows, headers
    void anyContent_arrivesUnchanged() throws Exception {
        data.change(mailServer(port(), false)).andExpect(status().isOk());
        long user = data.createUser("Ann", "ann@example.org", "de");
        String longLine = "Käse und Brötchen, ".repeat(100).strip();
        String longAscii = "x".repeat(LONGEST_LINE + 200);
        Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        // a key without text is shown as it is, so the words of the test need no shipped text
        MailResult result = mails.send(user, new MailContent(MailText.of("Grüße: 3 × läuft ab"),
                List.of(List.of(MailText.of(longLine), MailText.of(".")), List.of(MailText.of("Größe")))));
        assertThat(mails.send(user, new MailContent(MailText.of("ascii"), List.of(List.of(MailText.of(longAscii)))))
                .isSent()).isTrue();

        assertThat(result).isEqualTo(new MailResult(MailStatus.SENT, "ann@example.org", true));
        MimeMessage received = mailbox.getReceivedMessages()[0];
        assertThat(received.getSubject()).isEqualTo("Grüße: 3 × läuft ab");
        assertThat(text(received)).isEqualTo(longLine + "\r\n.\r\n\r\nGröße");
        assertThat(received.getContentType()).isEqualToIgnoringCase("text/plain; charset=UTF-8");
        assertThat(received.getMessageID()).matches("<[0-9a-f-]{36}@example\\.org>");
        assertThat(received.getHeader("Auto-Submitted")).containsExactly("auto-generated");
        assertThat(received.getSentDate().toInstant()).isBetween(before, Instant.now());
        assertThat(text(mailbox.getReceivedMessages()[1])).isEqualTo(longAscii);
    }

    @Test // FM-N-4, FM-SET: a sender whose domain has an umlaut is stored as typed and converted when sending
    void internationalSender() throws Exception {
        data.change(mailServer(port(), false)).andExpect(status().isOk());
        data.change(Map.of("notifications.senderAddress", " a@müller.example.org ")).andExpect(status().isOk());
        long user = data.createUser("Ann", "ann@example.org", null);

        testMail(user, "en").andExpect(status().isOk());

        MimeMessage received = mailbox.getReceivedMessages()[0];
        assertThat(((InternetAddress) received.getFrom()[0]).getAddress()).isEqualTo("a@xn--mller-kva.example.org");
        assertThat(received.getMessageID()).endsWith("@xn--mller-kva.example.org>");
        assertThat(data.read("/api/v1/settings", NotificationTestData.ADMIN).get("notifications.senderAddress")
                .get("value").asString()).isEqualTo("a@müller.example.org");
    }

    @Test // FM-N-4: what prevents a mail is a result, no exception
    void usersNoMailCanBeSentTo() throws Exception {
        data.change(mailServer(port(), false)).andExpect(status().isOk());
        long inactive = data.createUser("Inactive", "inactive@example.org", null);
        data.deactivate(inactive);
        long withoutAddress = data.createUser("Nobody", null, null);
        long unusableAddress = data.createUser("Umlaut", "jörg@example.org", null);
        MailContent content = new MailContent(MailText.of("x"), List.of(List.of(MailText.of("y"))));

        assertThat(mails.send(inactive, content)).isEqualTo(new MailResult(MailStatus.USER_INACTIVE, null, false));
        assertThat(mails.send(Long.MAX_VALUE, content).status()).isEqualTo(MailStatus.USER_INACTIVE);
        assertThat(mails.send(withoutAddress, content))
                .isEqualTo(new MailResult(MailStatus.ADDRESS_MISSING, null, false));
        assertThat(mails.send(unusableAddress, content).status()).isEqualTo(MailStatus.RECIPIENT_REFUSED);
        assertThat(mailbox.getReceivedMessages()).isEmpty();

        refused(testMail(withoutAddress, "de"), "MAIL_ADDRESS_MISSING")
                .andExpect(jsonPath("$.detail").value("Ihr Benutzer hat keine E-Mail-Adresse. Tragen Sie in Ihrem "
                        + "Profil eine ein und versuchen Sie es erneut."));
    }

    @Test // W23.2: nothing is set, or only a part
    void notConfigured() throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        assertThat(mails.isConfigured()).isFalse();
        refused(testMail(user, "en"), "MAIL_NOT_CONFIGURED").andExpect(jsonPath("$.detail").value(
                "No mails can be sent yet: enter the mail server and the sender address and save the settings."));

        data.change(Map.of("notifications.smtpHost", "127.0.0.1")).andExpect(status().isOk());
        assertThat(mails.isConfigured()).isFalse();
        data.change(Map.of("notifications.senderAddress", "grocman@example.org")).andExpect(status().isOk());
        assertThat(mails.isConfigured()).isTrue();
    }

    @Test // FM-N-4: nothing listens there
    void unreachable() throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        data.change(mailServer(port(), false)).andExpect(status().isOk());
        mailbox.stop();

        refused(testMail(user, "en"), "MAIL_SERVER_UNREACHABLE");
    }

    @Test // Q-SEC-9: neither user name nor password in the answer or in the log, however much is logged
    void wrongPassword_isNamedWithoutTheCredentials(CapturedOutput output) throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        Map<String, Object> settings = mailServer(port(), true);
        settings.put("notifications.smtpPassword", "wrong-" + SMTP_PASSWORD);
        data.change(settings).andExpect(status().isOk());

        // the mail server of the test runs in this JVM and logs what it receives; that is not the application's log
        ((Logger) LoggerFactory.getLogger("com.icegreen.greenmail")).setLevel(Level.OFF);
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level level = root.getLevel();
        String body;
        root.setLevel(Level.TRACE);
        try {
            body = refused(testMail(user, "en"), "MAIL_AUTHENTICATION_FAILED").andReturn().getResponse()
                    .getContentAsString();
        } finally {
            root.setLevel(level);
            ((Logger) LoggerFactory.getLogger("com.icegreen.greenmail")).setLevel(null);
        }

        String encoded = Base64.getEncoder().encodeToString(SMTP_USERNAME.getBytes(StandardCharsets.UTF_8));
        assertThat(body).doesNotContain(SMTP_USERNAME).doesNotContain(SMTP_PASSWORD);
        assertThat(output.getAll()).contains("Mail not sent: AUTHENTICATION_FAILED").doesNotContain(SMTP_USERNAME)
                .doesNotContain(SMTP_PASSWORD).doesNotContain(encoded);
        assertThat(mailbox.getReceivedMessages()).isEmpty();
    }

    @ParameterizedTest // FM-N-4, W23.2
    @CsvSource({"RCPT, 550 unknown, MAIL_RECIPIENT_REFUSED", "MAIL, 550 not yours, MAIL_SENDER_REFUSED",
        "RCPT, 451 greylisted, MAIL_TEMPORARILY_REFUSED",
        "., 554 spam, MAIL_NOT_SENT"})
    void refusals_haveTheirCodes(String command, String reply, String code) throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        try (SmtpTestServer server = new SmtpTestServer(null, false).reply(command, reply)) {
            data.change(mailServer(server.port(), false)).andExpect(status().isOk());
            refused(testMail(user, "en"), code);
        }
    }

    @Test // W23.2: the encryption is what the setting says
    void missingEncryption() throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        try (SmtpTestServer server = new SmtpTestServer(null, false)) {
            Map<String, Object> settings = mailServer(server.port(), true);
            settings.put("notifications.smtpSecurity", "STARTTLS");
            data.change(settings).andExpect(status().isOk());
            refused(testMail(user, "en"), "MAIL_ENCRYPTION_FAILED");
        }
    }

    @Test // FM-N-4: a transaction would wait for the mail server
    void insideATransaction_isRefused() {
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> mails.send(1, new MailContent(
                MailText.of("x"), List.of())))).isInstanceOf(IllegalStateException.class);
    }

    @Test // Q-SEC-5, Q-SEC-7, W23.2
    void testMail_needsThePermissionToChangeSettings() throws Exception {
        long user = data.createUser("Ann", "ann@example.org", null);
        mvc.perform(post(TEST_MAIL).with(users.anonymous())).andExpect(status().isUnauthorized());
        for (Permission permission : Permission.values()) {
            if (permission != Permission.SETTINGS_ADMIN) {
                mvc.perform(post(TEST_MAIL).with(NotificationTestData.as(user, permission)))
                        .andExpect(status().isForbidden());
            }
        }
    }

    @Test // Q-SEC-3: like the settings themselves, also with an access token
    void testMail_withAnAccessToken() throws Exception {
        TestToken token = users.tokenWithPermissions(Permission.SETTINGS_ADMIN);

        mvc.perform(post(TEST_MAIL).with(token)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("MAIL_ADDRESS_MISSING"));
    }

    private int port() {
        return mailbox.getSmtp().getPort();
    }

    private ResultActions testMail(long userId, String language) throws Exception {
        RequestPostProcessor user = NotificationTestData.as(userId, Permission.SETTINGS_ADMIN);
        return mvc.perform(post(TEST_MAIL).with(user).header(HttpHeaders.ACCEPT_LANGUAGE, language));
    }

    private static ResultActions refused(ResultActions answer, String code) throws Exception {
        return answer.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value(code));
    }

    /** The decoded text; the line break at its end is not part of what is compared. */
    private static String text(MimeMessage message) throws Exception {
        return ((String) message.getContent()).stripTrailing();
    }
}
