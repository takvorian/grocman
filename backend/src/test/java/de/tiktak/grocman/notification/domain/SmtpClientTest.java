package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.MessagingException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** FM-N-4, Q-SEC-9: what the mail server does becomes one stable kind of result; encryption, sign-in, time limits. */
@Timeout(60)
@ExtendWith(OutputCaptureExtension.class)
class SmtpClientTest {

    private static final String USERNAME = "smtp-account-4711";
    private static final String PASSWORD = "Smtp-S3cret-0815";
    private static final Duration LONG = Duration.ofSeconds(30);
    private static final Duration SHORT = Duration.ofMillis(700);

    private static SSLContext certificate;

    private SmtpTestServer server;

    @BeforeAll
    static void createCertificate(@TempDir Path directory) throws Exception {
        certificate = TestCertificate.create(directory);
    }

    @AfterEach
    void stopServer() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @Test // FM-N-4: the mail arrives; without user name nobody signs in; no host name of this machine is given away
    void plainConnection_withoutSignIn() throws Exception {
        server = new SmtpTestServer(null, false);

        assertThat(send(account("localhost", SmtpSecurity.NONE, null))).isEqualTo(MailStatus.SENT);

        assertThat(server.commands()).startsWith("EHLO [127.0.0.1]", "MAIL FROM:<grocman@example.org>",
                "RCPT TO:<anna@example.org>", "DATA").contains(".", "Subject: Hello")
                .noneMatch(line -> line.startsWith("AUTH"));
    }

    @Test // FM-N-4, Q-SEC-9: user name and password are sent only once the connection is encrypted
    void startTls_signsInAfterTheEncryptionBegan() throws Exception {
        server = new SmtpTestServer(certificate, false).reply("EHLO", "250-hello\r\n250-STARTTLS\r\n250 AUTH PLAIN");

        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME))).isEqualTo(MailStatus.SENT);

        String credentials = Base64.getEncoder().encodeToString(
                (USERNAME + "\0" + USERNAME + "\0" + PASSWORD).getBytes(StandardCharsets.UTF_8));
        assertThat(server.commands()).startsWith("EHLO [127.0.0.1]", "STARTTLS", "EHLO [127.0.0.1]",
                "AUTH PLAIN " + credentials);
    }

    @Test // FM-N-4
    void tlsFromTheStart() throws Exception {
        server = new SmtpTestServer(certificate, true);

        assertThat(send(account("localhost", SmtpSecurity.TLS, USERNAME))).isEqualTo(MailStatus.SENT);
        assertThat(server.commands()).contains("RCPT TO:<anna@example.org>");
    }

    @ParameterizedTest // Q-SEC-9: a certificate for another name, for both kinds of encryption
    @CsvSource({"STARTTLS, false", "TLS, true"})
    void certificateOfAnotherServer_isRefused(SmtpSecurity security, boolean fromTheStart) throws Exception {
        server = new SmtpTestServer(certificate, fromTheStart).reply("EHLO", "250-hello\r\n250 STARTTLS");

        assertThat(send(account("127.0.0.1", security, USERNAME))).isEqualTo(MailStatus.ENCRYPTION_FAILED);
        assertThat(server.commands()).noneMatch(line -> line.startsWith("AUTH"));
    }

    @ParameterizedTest // Q-SEC-9: a certificate nobody trusts
    @CsvSource({"STARTTLS, false", "TLS, true"})
    void untrustedCertificate_isRefused(SmtpSecurity security, boolean fromTheStart) throws Exception {
        server = new SmtpTestServer(certificate, fromTheStart).reply("EHLO", "250-hello\r\n250 STARTTLS");

        try (SmtpClient client = new SmtpClient((SSLSocketFactory) SSLSocketFactory.getDefault(), LONG, LONG)) {
            assertThat(client.send(account("localhost", security, USERNAME), message()))
                    .isEqualTo(MailStatus.ENCRYPTION_FAILED);
        }
    }

    @Test // Q-SEC-9: never in plain text when encryption was demanded
    void startTlsNotOfferedOrRefused_sendsNoPassword() throws Exception {
        server = new SmtpTestServer(null, false);
        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME)))
                .isEqualTo(MailStatus.ENCRYPTION_FAILED);

        server.reply("EHLO", "250-hello\r\n250 STARTTLS").reply("STARTTLS", "454 not now");
        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME)))
                .isEqualTo(MailStatus.ENCRYPTION_FAILED);

        assertThat(server.commands()).noneMatch(line -> line.startsWith("AUTH") || line.startsWith("MAIL"));
    }

    @Test
    void tlsToAServerWithoutEncryption() throws Exception {
        server = new SmtpTestServer(null, false);

        assertThat(send(account("localhost", SmtpSecurity.TLS, null))).isEqualTo(MailStatus.ENCRYPTION_FAILED);
    }

    @Test // FM-N-4: nothing listens at a closed port of this machine
    void closedPort_isUnreachable() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))) {
            port = free.getLocalPort();
        }
        MailAccount account = new MailAccount("127.0.0.1", port, SmtpSecurity.NONE, null, "", "grocman@example.org",
                "GrocMan");

        try (SmtpClient client = client(LONG)) {
            assertThat(client.send(account, message())).isEqualTo(MailStatus.SERVER_UNREACHABLE);
        }
    }

    @ParameterizedTest // FM-N-4: each refusal has its kind
    @CsvSource({
        "GREETING, 554 no service, NOT_SENT",
        "AUTH, 535 smtp-account-4711 with Smtp-S3cret-0815 is unknown, AUTHENTICATION_FAILED",
        "MAIL, 530 sign in first, AUTHENTICATION_FAILED",
        "MAIL, 550 not your address, SENDER_REFUSED",
        "MAIL, 452 no space, NOT_SENT",
        "RCPT, 550 unknown user, RECIPIENT_REFUSED",
        "RCPT, 554 relaying denied, RECIPIENT_REFUSED",
        "RCPT, 451 try later, RECIPIENT_REFUSED",
        "DATA, 554 no mails, NOT_SENT",
        "., 554 looks like spam, NOT_SENT",
        "., hang up, NOT_SENT"})
    void refusals(String command, String reply, MailStatus expected, CapturedOutput output) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, reply);

        assertThat(send(account("localhost", SmtpSecurity.NONE, USERNAME))).isEqualTo(expected);

        // Q-SEC-9: a server may repeat what it was sent
        assertThat(output.getAll()).contains("Mail not sent: " + expected).doesNotContain(USERNAME)
                .doesNotContain(PASSWORD);
    }

    @Test // FM-N-4: once accepted, the mail is sent, however the connection ends
    void connectionEndingAfterTheMail_isStillSent() throws Exception {
        server = new SmtpTestServer(null, false).reply("QUIT", SmtpTestServer.HANG_UP);

        assertThat(send(account("localhost", SmtpSecurity.NONE, null))).isEqualTo(MailStatus.SENT);
    }

    @ParameterizedTest // FM-N-4: the time limit holds at every step
    @ValueSource(strings = {SmtpTestServer.GREETING, "EHLO", "AUTH", "RCPT", "."})
    void silentServer_endsWithTheTimeLimit(String command) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, SmtpTestServer.SILENCE);

        try (SmtpClient client = client(SHORT)) {
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, USERNAME), message()))
                    .isEqualTo(MailStatus.TIMEOUT);
        }
    }

    @Test // FM-N-4: a server that always says a little more does not hold the caller either
    void endlessAnswer_endsWithTheTimeLimit() throws Exception {
        server = new SmtpTestServer(null, false).reply("EHLO", SmtpTestServer.ENDLESS);

        try (SmtpClient client = client(SHORT)) {
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, null), message()))
                    .isEqualTo(MailStatus.TIMEOUT);
        }
    }

    @Test
    void interruptedCaller_isNotHeld() throws Exception {
        server = new SmtpTestServer(null, false).reply("EHLO", SmtpTestServer.SILENCE);

        Thread.currentThread().interrupt();
        MailStatus status = send(account("localhost", SmtpSecurity.NONE, null));

        assertThat(Thread.interrupted()).isTrue();
        assertThat(status).isEqualTo(MailStatus.NOT_SENT);
    }

    @Test
    void addressLiteral_ofBothFamilies() throws Exception {
        assertThat(SmtpClient.addressLiteral(InetAddress.getByName("192.168.1.2"))).isEqualTo("[192.168.1.2]");
        assertThat(SmtpClient.addressLiteral(InetAddress.getByName("::1"))).isEqualTo("[IPv6:0:0:0:0:0:0:0:1]");
    }

    @Test // Q-SEC-9
    void account_hidesUserNameAndPassword() {
        server = null;
        assertThat(new MailAccount("mail.example.org", 587, SmtpSecurity.TLS, USERNAME, PASSWORD,
                "grocman@example.org", "GrocMan").toString()).isEqualTo("MailAccount[mail.example.org:587, TLS]");
    }

    private MailStatus send(MailAccount account) throws MessagingException {
        try (SmtpClient client = client(LONG)) {
            return client.send(account, message());
        }
    }

    private static SmtpClient client(Duration limit) {
        return new SmtpClient(certificate.getSocketFactory(), limit, limit);
    }

    private MailAccount account(String host, SmtpSecurity security, String username) {
        return new MailAccount(host, server.port(), security, username, username == null ? "" : PASSWORD,
                "grocman@example.org", "GrocMan");
    }

    private static MailMessage message() throws MessagingException {
        return MailMessage.of(MailMessage.address("grocman@example.org", "GrocMan"),
                MailMessage.address("anna@example.org", "Anna"), "Hello", "Text",
                Instant.parse("2026-12-24T17:30:00Z"));
    }
}
