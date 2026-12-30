package de.tiktak.grocman.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import jakarta.mail.MessagingException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.logging.ConsoleHandler;
import java.util.logging.Handler;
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
import org.slf4j.LoggerFactory;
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

    private static TestCertificate certificate;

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
        server = new SmtpTestServer(certificate.context(), false)
                .reply("EHLO", "250-hello\r\n250-STARTTLS\r\n250 AUTH PLAIN");

        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME))).isEqualTo(MailStatus.SENT);

        String credentials = Base64.getEncoder().encodeToString(
                (USERNAME + "\0" + USERNAME + "\0" + PASSWORD).getBytes(StandardCharsets.UTF_8));
        assertThat(server.commands()).startsWith("EHLO [127.0.0.1]", "STARTTLS", "EHLO [127.0.0.1]",
                "AUTH PLAIN " + credentials);
    }

    @Test // FM-N-4
    void tlsFromTheStart() throws Exception {
        server = new SmtpTestServer(certificate.context(), true);

        assertThat(send(account("localhost", SmtpSecurity.TLS, USERNAME))).isEqualTo(MailStatus.SENT);
        assertThat(server.commands()).contains("RCPT TO:<anna@example.org>");
    }

    @ParameterizedTest // Q-SEC-9: a certificate for another name, for both kinds of encryption
    @CsvSource({"STARTTLS, false", "TLS, true"})
    void certificateOfAnotherServer_isRefused(SmtpSecurity security, boolean fromTheStart) throws Exception {
        server = new SmtpTestServer(certificate.context(), fromTheStart).reply("EHLO", "250-hello\r\n250 STARTTLS");

        assertThat(send(account("127.0.0.1", security, USERNAME))).isEqualTo(MailStatus.ENCRYPTION_FAILED);
        assertThat(server.commands()).noneMatch(line -> line.startsWith("AUTH"));
    }

    @ParameterizedTest // Q-SEC-9: a certificate nobody trusts
    @CsvSource({"STARTTLS, false", "TLS, true"})
    void untrustedCertificate_isRefused(SmtpSecurity security, boolean fromTheStart) throws Exception {
        server = new SmtpTestServer(certificate.context(), fromTheStart).reply("EHLO", "250-hello\r\n250 STARTTLS");

        try (SmtpClient client = new SmtpClient((SSLSocketFactory) SSLSocketFactory.getDefault(), LONG, LONG)) {
            assertThat(client.send(account("localhost", security, USERNAME), message()).status())
                    .isEqualTo(MailStatus.ENCRYPTION_FAILED);
        }
    }

    @Test // Q-SEC-9: never in plain text when encryption was demanded
    void startTlsNotOfferedOrRefused_sendsNoPassword() throws Exception {
        server = new SmtpTestServer(null, false);
        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME)))
                .isEqualTo(MailStatus.ENCRYPTION_FAILED);

        server.reply("EHLO", "250-hello\r\n250 STARTTLS").reply("STARTTLS", "502 not here");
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
            assertThat(client.send(account, message()).status()).isEqualTo(MailStatus.SERVER_UNREACHABLE);
        }
    }

    @ParameterizedTest // FM-N-4: each refusal has its kind, and says whether trying again later can help
    @CsvSource({
        "GREETING, 554 no service, NOT_SENT",
        "AUTH, 535 smtp-account-4711 with Smtp-S3cret-0815 is unknown, AUTHENTICATION_FAILED",
        "MAIL, 530 sign in first, AUTHENTICATION_FAILED",
        "RCPT, 530 sign in first, AUTHENTICATION_FAILED",
        "DATA, 530 sign in first, AUTHENTICATION_FAILED",
        "MAIL, 550 not your address, SENDER_REFUSED",
        "RCPT, 550 unknown user, RECIPIENT_REFUSED",
        "RCPT, 554 relaying denied, RECIPIENT_REFUSED",
        "DATA, 554 no mails, NOT_SENT",
        "., 554 looks like spam, NOT_SENT"})
    void refusals_forGood(String command, String reply, MailStatus expected, CapturedOutput output) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, reply);

        assertThat(send(account("localhost", SmtpSecurity.NONE, USERNAME))).isEqualTo(expected);

        assertThat(expected.isTemporary()).isFalse();
        // Q-SEC-9: a server may repeat what it was sent
        assertThat(output.getAll()).contains("Mail not sent: " + expected).doesNotContain(USERNAME)
                .doesNotContain(PASSWORD);
    }

    @ParameterizedTest // FM-N-4: 4xx at any step, also greylisting of a recipient
    @CsvSource({"GREETING, 421 too busy", "AUTH, 454 temporary authentication failure", "MAIL, 452 no space",
        "RCPT, 451 greylisted", "RCPT, 421 shutting down", "DATA, 451 later", "., 451 later"})
    void refusals_forNow(String command, String reply) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, reply);

        MailStatus status = send(account("localhost", SmtpSecurity.NONE, USERNAME));

        assertThat(status).isEqualTo(MailStatus.TEMPORARILY_REFUSED);
        assertThat(status.isTemporary()).isTrue();
    }

    @Test // FM-N-4
    void startTls_refusedForNow() throws Exception {
        server = new SmtpTestServer(certificate.context(), false).reply("EHLO", "250-hello\r\n250 STARTTLS")
                .reply("STARTTLS", "454 not now");

        assertThat(send(account("localhost", SmtpSecurity.STARTTLS, USERNAME)))
                .isEqualTo(MailStatus.TEMPORARILY_REFUSED);
    }

    @ParameterizedTest // FM-N-4: the connection breaks off, at whatever step
    @ValueSource(strings = {SmtpTestServer.GREETING, "EHLO", "AUTH", "MAIL", "RCPT", "DATA", "."})
    void brokenConnection_isUnreachable(String command) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, SmtpTestServer.HANG_UP);

        MailStatus status = send(account("localhost", SmtpSecurity.NONE, USERNAME));

        assertThat(status).isEqualTo(MailStatus.SERVER_UNREACHABLE);
        assertThat(status.isTemporary()).isTrue();
    }

    @ParameterizedTest // Q-SEC-9: whatever is logged, nothing the server says and nothing of the mail
    @ValueSource(strings = {SmtpTestServer.GREETING, "EHLO", "MAIL", "RCPT", "."})
    void echoingServer_isNotLogged(String command, CapturedOutput output) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, "550 " + USERNAME + " may not, says the server");

        MailStatus status = everythingLogged(() -> send(account("localhost", SmtpSecurity.NONE, USERNAME)));

        assertThat(status).isNotEqualTo(MailStatus.SENT);
        expectNothingOfTheConversation(output);
    }

    @Test // Q-SEC-9, Q-NF-4: nor when everything goes well
    void sentMail_isNotLogged(CapturedOutput output) throws Exception {
        server = new SmtpTestServer(certificate.context(), false).reply("EHLO",
                "250-hello, says the server\r\n250-STARTTLS\r\n250 AUTH LOGIN PLAIN DIGEST-MD5");

        MailStatus status = everythingLogged(() -> send(account("localhost", SmtpSecurity.STARTTLS, USERNAME)));

        assertThat(status).isEqualTo(MailStatus.SENT);
        expectNothingOfTheConversation(output);
    }

    /** Every logger that exists by now, whatever set its level; then the log as before. */
    private static MailStatus everythingLogged(Callable<MailStatus> sending) throws Exception {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Logger application = (Logger) LoggerFactory.getLogger("de.tiktak.grocman");
        Level rootLevel = root.getLevel();
        Level applicationLevel = application.getLevel();
        java.util.logging.Logger library = java.util.logging.Logger.getLogger("");
        java.util.logging.Level libraryLevel = library.getLevel();
        Handler console = new ConsoleHandler();
        console.setLevel(java.util.logging.Level.ALL);
        root.setLevel(Level.TRACE);
        application.setLevel(Level.TRACE);
        library.setLevel(java.util.logging.Level.ALL);
        library.addHandler(console);
        try {
            java.util.logging.Logger.getLogger("org.eclipse.angus.mail.other").finest("library at every level");
            return sending.call();
        } finally {
            library.removeHandler(console);
            library.setLevel(libraryLevel);
            application.setLevel(applicationLevel);
            root.setLevel(rootLevel);
        }
    }

    private static void expectNothingOfTheConversation(CapturedOutput output) {
        assertThat(output.getAll()).contains("library at every level").doesNotContain(USERNAME, PASSWORD,
                "says the server", "example.org", "Hello", "Body of the mail", "MAIL FROM", "RCPT TO", "Anna");
    }

    @Test // FM-N-4, Q-SEC-9: a defect is found by its stack frames; a message could quote the server
    void defect_isLoggedWithoutMessages(CapturedOutput output) throws Exception {
        server = new SmtpTestServer(null, false);
        SSLSocketFactory defective = mock(SSLSocketFactory.class);
        when(defective.createSocket(any(Socket.class), anyString(), anyInt(), anyBoolean()))
                .thenThrow(new IllegalStateException(PASSWORD, new IllegalArgumentException(USERNAME)));

        try (SmtpClient client = new SmtpClient(defective, LONG, LONG)) {
            assertThat(client.send(account("localhost", SmtpSecurity.TLS, USERNAME), message()).status())
                    .isEqualTo(MailStatus.NOT_SENT);
        }

        assertThat(output.getAll()).contains("ERROR", "java.lang.IllegalStateException",
                "java.lang.IllegalArgumentException", "at de.tiktak.grocman.notification.domain.SmtpClient.encrypted")
                .doesNotContain(USERNAME, PASSWORD);
    }

    @ParameterizedTest // Q-SEC-9: a server of one's own, trusted through the file
    @CsvSource({"STARTTLS, false", "TLS, true"})
    void trustedFile_admitsTheCertificatesInIt(SmtpSecurity security, boolean fromTheStart, @TempDir Path directory)
            throws Exception {
        server = new SmtpTestServer(certificate.context(), fromTheStart)
                .reply("EHLO", "250-hello\r\n250-STARTTLS\r\n250 AUTH PLAIN");
        String another = TestCertificate.create(directory).pem();
        Path onlyAnother = Files.writeString(directory.resolve("another.pem"), another);
        Path both = Files.writeString(directory.resolve("both.pem"), "my server\n" + another + certificate.pem());

        assertThat(sendTrusting(onlyAnother, "localhost", security)).isEqualTo(MailStatus.ENCRYPTION_FAILED);
        assertThat(sendTrusting(both, "127.0.0.1", security)).isEqualTo(MailStatus.ENCRYPTION_FAILED); // its name
        assertThat(server.commands()).noneMatch(line -> line.startsWith("AUTH"));
        assertThat(sendTrusting(both, "localhost", security)).isEqualTo(MailStatus.SENT);
        assertThat(send(new SmtpClient(new SmtpEnvironment(null, null, null, null)), "localhost", security))
                .isEqualTo(MailStatus.ENCRYPTION_FAILED); // every other connection trusts what it did
    }

    @Test // Q-SEC-9: in addition to the certificates of the JVM, not in their place
    void trustedFile_keepsThoseOfTheJvm(@TempDir Path directory) throws Exception {
        Path file = Files.writeString(directory.resolve("own.pem"), certificate.pem());

        assertThat(SmtpCertificates.trusted(file.toString())).contains(certificate.certificate())
                .containsAll(SmtpCertificates.ofTheJvm()).hasSizeGreaterThan(1);
    }

    @Test // Q-SEC-9: a file that cannot be used stops the start and names the variable
    void trustedFile_thatCannotBeUsed(@TempDir Path directory) throws Exception {
        Path empty = Files.createFile(directory.resolve("empty.pem"));
        Path noCertificate = Files.writeString(directory.resolve("text.pem"), "no certificate");
        Path broken = Files.writeString(directory.resolve("broken.pem"),
                certificate.pem() + certificate.pem().replaceFirst("M", "x"));

        Path withKey = Files.writeString(directory.resolve("key.pem"), certificate.pem()
                + "-----BEGIN PRIVATE KEY-----\nMAA=\n-----END PRIVATE KEY-----\n");

        for (Path file : List.of(withKey, empty, noCertificate, broken, directory, directory.resolve("missing.pem"))) {
            assertThatThrownBy(() -> SmtpCertificates.socketFactory(file.toString())).as(file.toString())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("GROCMAN_SMTP_TRUSTED_CERTIFICATES_FILE")
                    .hasMessageContaining("no private key")
                    .hasMessageContaining(file.toString());
        }
    }

    private MailStatus sendTrusting(Path file, String host, SmtpSecurity security) throws MessagingException {
        return send(new SmtpClient(new SmtpEnvironment(null, null, null, file.toString())), host, security);
    }

    private MailStatus send(SmtpClient client, String host, SmtpSecurity security) throws MessagingException {
        try (client) {
            return client.send(account(host, security, USERNAME), message()).status();
        }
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
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, USERNAME), message()).status())
                    .isEqualTo(MailStatus.TIMEOUT);
            assertThat(server.clientLeft(LONG.toSeconds())).as("connection closed").isTrue();
        }
    }

    @Test // FM-N-4: a server that always says a little more does not hold the caller either
    void endlessAnswer_endsWithTheTimeLimit() throws Exception {
        server = new SmtpTestServer(null, false).reply("EHLO", SmtpTestServer.ENDLESS);

        try (SmtpClient client = client(SHORT)) {
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, null), message()).status())
                    .isEqualTo(MailStatus.TIMEOUT);
        }
    }

    @ParameterizedTest // FM-N-4: only once the end of the mail is sent may it have arrived without an answer
    @CsvSource({
        "MAIL, hang up, SERVER_UNREACHABLE, false", "DATA, hang up, SERVER_UNREACHABLE, false",
        "., hang up, SERVER_UNREACHABLE, true",
        "RCPT, silence, TIMEOUT, false", "DATA, silence, TIMEOUT, false", "., silence, TIMEOUT, true",
        "., 451 later, TEMPORARILY_REFUSED, false", "., 554 spam, NOT_SENT, false", "., 250 accepted, SENT, true"})
    void mayHaveArrived(String command, String reply, MailStatus status, boolean expected) throws Exception {
        server = new SmtpTestServer(null, false).reply(command, reply);

        try (SmtpClient client = client(SHORT)) {
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, null), message()))
                    .isEqualTo(new SmtpClient.Delivery(status, expected));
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

    @ParameterizedTest // FM-N-2, D56 h: the application ends: whether the mail may have arrived is known then too
    @CsvSource({"RCPT, false", "., true"})
    void interruptedWhileTheServerIsSilent_saysWhetherItMayHaveArrived(String command, boolean expected)
            throws Exception {
        server = new SmtpTestServer(null, false).reply(command, SmtpTestServer.SILENCE);
        Thread caller = Thread.currentThread();
        Thread.ofVirtual().start(() -> {
            server.awaitCommand(command);
            caller.interrupt();
        });

        try (SmtpClient client = client(LONG)) {
            assertThat(client.send(account("localhost", SmtpSecurity.NONE, null), message()))
                    .isEqualTo(new SmtpClient.Delivery(MailStatus.NOT_SENT, expected));
        }
        assertThat(Thread.interrupted()).isTrue();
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
            return client.send(account, message()).status();
        }
    }

    private static SmtpClient client(Duration limit) {
        return new SmtpClient(certificate.context().getSocketFactory(), limit, limit);
    }

    private MailAccount account(String host, SmtpSecurity security, String username) {
        return new MailAccount(host, server.port(), security, username, username == null ? "" : PASSWORD,
                "grocman@example.org", "GrocMan");
    }

    private static MailMessage message() throws MessagingException {
        return MailMessage.of(MailMessage.address("grocman@example.org", "GrocMan"),
                MailMessage.address("anna@example.org", "Anna"), "Hello", "Body of the mail",
                Instant.parse("2026-12-24T17:30:00Z"));
    }
}
