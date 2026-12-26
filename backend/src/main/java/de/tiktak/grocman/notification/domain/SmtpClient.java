package de.tiktak.grocman.notification.domain;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Authenticator;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.eclipse.angus.mail.smtp.SMTPTransport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Hands mails to the mail server (FM-N-4): one connection per mail, one time limit for opening the connection and one
 * for everything together. The limits of the library count single steps only, so that a server answering one byte at a
 * time could hold the caller for ever; here the socket is closed when the time is up.
 *
 * <p>The server is the one an administrator set, so every address is allowed, also of the home network and of this
 * machine: a mail server beside the application is a normal case. Unlike a barcode service, nothing the server says
 * leaves this class but the kind of a failure.
 *
 * <p>Q-SEC-9: the answers of a server may repeat the user name. They go neither into the log nor to the caller; the log
 * has the kind of the failure, the reply code and the class of the exception. The library's own log is held at WARN
 * ({@code application.yaml}).
 */
@Component
class SmtpClient implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SmtpClient.class);
    private static final Duration CONNECT_LIMIT = Duration.ofSeconds(8);
    /** Shorter than the 30 s after which a client of the API gives up. */
    private static final Duration TOTAL_LIMIT = Duration.ofSeconds(25);
    private static final String STARTTLS = "STARTTLS";
    private static final int OK = 250;
    private static final int AUTHENTICATION_REQUIRED = 530;

    private final SSLSocketFactory encryption;
    private final Duration connectLimit;
    private final Duration totalLimit;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    SmtpClient() {
        this((SSLSocketFactory) SSLSocketFactory.getDefault(), CONNECT_LIMIT, TOTAL_LIMIT);
    }

    /** @param encryption decides which certificates are trusted; tests trust the one of their server */
    SmtpClient(SSLSocketFactory encryption, Duration connectLimit, Duration totalLimit) {
        this.encryption = encryption;
        this.connectLimit = connectLimit;
        this.totalLimit = totalLimit;
    }

    /** Sends the mail to its recipients; never throws because of the server. */
    MailStatus send(MailAccount account, MimeMessage message) {
        try (Socket socket = new Socket()) {
            Outcome outcome = result(executor.submit(() -> deliver(account, message, socket)));
            if (outcome.status() != MailStatus.SENT) {
                LOG.warn("Mail not sent: {} (last reply code {}, {})", outcome.status(), outcome.replyCode(),
                        outcome.exceptionName());
            }
            return outcome.status();
        } catch (IOException notClosed) {
            throw new IllegalStateException("Closing the connection to the mail server failed", notClosed);
        }
    }

    private Outcome result(Future<Outcome> running) {
        try {
            return running.get(totalLimit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException tooSlow) {
            return Outcome.failed(MailStatus.TIMEOUT, 0, tooSlow);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return Outcome.failed(MailStatus.NOT_SENT, 0, stopped);
        } catch (ExecutionException defect) {
            return Outcome.failed(MailStatus.NOT_SENT, 0, defect.getCause());
        }
    }

    private Outcome deliver(MailAccount account, MimeMessage message, Socket socket) throws MessagingException {
        try {
            InetAddress address = InetAddress.getByName(account.host());
            // keeps the name as it was entered: an address would otherwise be looked up for the check of the certificate
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(account.host(), address.getAddress()),
                    account.port()), Math.toIntExact(connectLimit.toMillis()));
        } catch (IOException noConnection) {
            return Outcome.failed(MailStatus.SERVER_UNREACHABLE, 0, noConnection);
        }
        SMTPTransport transport = new Transport(session(account));
        transport.setLocalHost(addressLiteral(socket.getLocalAddress()));
        try {
            transport.connect(account.security() == SmtpSecurity.TLS ? encrypted(socket, account) : socket);
        } catch (MessagingException | IOException failure) {
            return Outcome.failed(connectFailure(account, transport, failure), transport.getLastReturnCode(), failure);
        }
        return deliver(message, transport);
    }

    private static Outcome deliver(MimeMessage message, SMTPTransport transport) {
        try {
            transport.sendMessage(message, message.getAllRecipients());
            return new Outcome(MailStatus.SENT, transport.getLastReturnCode(), "");
        } catch (MessagingException failure) {
            return Outcome.failed(sendFailure(failure), transport.getLastReturnCode(), failure);
        } finally {
            closeQuietly(transport);
        }
    }

    /** The server has already accepted or refused the mail: how the connection ends changes nothing about it. */
    private static void closeQuietly(SMTPTransport transport) {
        try {
            transport.close();
        } catch (MessagingException alreadyGone) {
            LOG.debug("The mail server ended the connection itself ({})", alreadyGone.getClass().getSimpleName());
        }
    }

    private Session session(MailAccount account) {
        Properties properties = new Properties();
        properties.put("mail.smtp.starttls.required",
                String.valueOf(account.security() == SmtpSecurity.STARTTLS));
        properties.put("mail.smtp.ssl.socketFactory", encryption);
        properties.put("mail.smtp.ssl.checkserveridentity", "true");
        properties.put("mail.smtp.quitwait", "false");
        properties.put("mail.debug.auth.username", "false");
        properties.put("mail.smtp.auth", String.valueOf(account.username() != null));
        return Session.getInstance(properties, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return account.username() == null ? null
                        : new PasswordAuthentication(account.username(), account.password());
            }
        });
    }

    private SSLSocket encrypted(Socket socket, MailAccount account) throws IOException {
        SSLSocket encrypted = (SSLSocket) encryption.createSocket(socket, account.host(), account.port(), true);
        SSLParameters parameters = encrypted.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS"); // the certificate must name the host
        encrypted.setSSLParameters(parameters);
        encrypted.startHandshake();
        return encrypted;
    }

    /** How the client introduces itself: by its address, because the library would look up a name for it (RFC 5321). */
    static String addressLiteral(InetAddress address) {
        String text = address.getHostAddress();
        return address instanceof Inet6Address ? "[IPv6:" + text.replaceFirst("%.*", "") + "]" : "[" + text + "]";
    }

    private static MailStatus connectFailure(MailAccount account, SMTPTransport transport, Exception failure) {
        if (cause(failure, SSLException.class).isPresent() || lacksStartTls(account, transport)) {
            return MailStatus.ENCRYPTION_FAILED;
        }
        if (cause(failure, AuthenticationFailedException.class).isPresent()) {
            return MailStatus.AUTHENTICATION_FAILED;
        }
        return cause(failure, IOException.class).isPresent() ? MailStatus.SERVER_UNREACHABLE : MailStatus.NOT_SENT;
    }

    /** STARTTLS is demanded, but the server does not offer it after a successful greeting. */
    private static boolean lacksStartTls(MailAccount account, SMTPTransport transport) {
        return account.security() == SmtpSecurity.STARTTLS && transport.getLastReturnCode() == OK
                && !transport.supportsExtension(STARTTLS);
    }

    private static MailStatus sendFailure(MessagingException failure) {
        if (cause(failure, SMTPAddressFailedException.class).isPresent()) {
            return MailStatus.RECIPIENT_REFUSED;
        }
        if (cause(failure, SMTPSenderFailedException.class).isPresent()) {
            return MailStatus.SENDER_REFUSED;
        }
        return cause(failure, SMTPSendFailedException.class)
                .filter(refused -> refused.getReturnCode() == AUTHENTICATION_REQUIRED).isPresent()
                ? MailStatus.AUTHENTICATION_FAILED : MailStatus.NOT_SENT;
    }

    private static <T extends Throwable> Optional<T> cause(Throwable failure, Class<T> type) {
        return Stream.iterate(failure, cause -> cause != null, Throwable::getCause).filter(type::isInstance)
                .map(type::cast).findFirst();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    /** Tells a refused STARTTLS from other refusals: the library reports both with the same exception. */
    private static final class Transport extends SMTPTransport {

        Transport(Session session) {
            super(session, null);
        }

        @Override
        protected void startTLS() throws MessagingException {
            try {
                super.startTLS();
            } catch (MessagingException refused) {
                throw new MessagingException(STARTTLS, new SSLException(refused));
            }
        }
    }

    /** What happened, without anything the server said. */
    private record Outcome(MailStatus status, int replyCode, String exceptionName) {

        static Outcome failed(MailStatus status, int replyCode, Throwable failure) {
            return new Outcome(status, replyCode, failure.getClass().getName());
        }
    }
}
