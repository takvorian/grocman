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
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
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
 * has the kind of the failure, the reply code and the class of the exception. The library writes the whole conversation
 * into loggers of its own; {@link #SILENCED} drops every record of them, whatever level is set.
 */
@Component
class SmtpClient implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SmtpClient.class);
    /**
     * The loggers of {@code java.util.logging} the library writes to (it names those of a transport after the package
     * of its class). A filter decides after the level and drops the record before any handler, the bridge to the
     * application's log included. Kept here, because the JVM forgets a logger nobody holds, and its filter with it.
     */
    private static final List<java.util.logging.Logger> SILENCED = silenced(Transport.class.getPackageName(),
            Transport.class.getPackageName() + ".protocol", SMTPTransport.class.getPackageName(),
            SMTPTransport.class.getPackageName() + ".protocol", "org.eclipse.angus.mail.auth",
            "org.eclipse.angus.mail.util.socket");
    private static final Duration CONNECT_LIMIT = Duration.ofSeconds(8);
    /** Shorter than the 30 s after which a client of the API gives up. */
    private static final Duration TOTAL_LIMIT = Duration.ofSeconds(25);
    private static final String STARTTLS = "STARTTLS";
    private static final int OK = 250;
    private static final int READY_FOR_TLS = 220;
    private static final int AUTHENTICATION_REQUIRED = 530;
    /** Replies from here on refuse for now, those from {@link #PERMANENT} on for good (RFC 5321, 4.2.1). */
    private static final int TEMPORARY = 400;
    private static final int PERMANENT = 500;
    /** Of the library: the server has closed the connection. */
    private static final int BROKEN_OFF = -1;

    private final SSLSocketFactory encryption;
    private final Duration connectLimit;
    private final Duration totalLimit;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    SmtpClient(SmtpEnvironment environment) {
        this(SmtpCertificates.socketFactory(environment.trustedCertificatesFile()), CONNECT_LIMIT, TOTAL_LIMIT);
    }

    /** @param encryption decides which certificates are trusted; tests trust the one of their server */
    SmtpClient(SSLSocketFactory encryption, Duration connectLimit, Duration totalLimit) {
        this.encryption = encryption;
        this.connectLimit = connectLimit;
        this.totalLimit = totalLimit;
    }

    /** Sends the mail to its recipients; never throws because of the server. */
    Delivery send(MailAccount account, MimeMessage message) {
        AtomicBoolean handedOver = new AtomicBoolean();
        Outcome outcome = send(account, message, handedOver);
        if (outcome.status() != MailStatus.SENT) {
            LOG.warn("Mail not sent: {} (last reply code {}, {})", outcome.status(), outcome.replyCode(),
                    outcome.exceptionName());
        }
        // read only now: the connection is closed, so nothing can be handed over any more
        return new Delivery(outcome.status(), handedOver.get());
    }

    private Outcome send(MailAccount account, MimeMessage message, AtomicBoolean handedOver) {
        try (Socket socket = new Socket()) {
            return result(executor.submit(() -> deliver(account, message, socket, handedOver)));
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
            LOG.error("Sending a mail failed because of a defect", withoutMessages(defect.getCause()));
            return Outcome.failed(MailStatus.NOT_SENT, 0, defect.getCause());
        }
    }

    private Outcome deliver(MailAccount account, MimeMessage message, Socket socket, AtomicBoolean handedOver)
            throws MessagingException {
        try {
            InetAddress address = InetAddress.getByName(account.host());
            // keeps the name as it was entered: an address would otherwise be looked up to check the certificate
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(account.host(), address.getAddress()),
                    account.port()), Math.toIntExact(connectLimit.toMillis()));
        } catch (IOException noConnection) {
            return Outcome.failed(MailStatus.SERVER_UNREACHABLE, 0, noConnection);
        }
        SMTPTransport transport = new Transport(session(account), handedOver);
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
            return Outcome.failed(sendFailure(transport, failure), transport.getLastReturnCode(), failure);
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
        return kind(transport, failure, cause(failure, AuthenticationFailedException.class).isPresent()
                ? MailStatus.AUTHENTICATION_FAILED : MailStatus.NOT_SENT);
    }

    /** STARTTLS is demanded, but the server does not offer it after a successful greeting. */
    private static boolean lacksStartTls(MailAccount account, SMTPTransport transport) {
        return account.security() == SmtpSecurity.STARTTLS && transport.getLastReturnCode() == OK
                && !transport.supportsExtension(STARTTLS);
    }

    private static MailStatus sendFailure(SMTPTransport transport, MessagingException failure) {
        if (cause(failure, SMTPAddressFailedException.class).isPresent()) {
            return kind(transport, failure, MailStatus.RECIPIENT_REFUSED);
        }
        return kind(transport, failure, cause(failure, SMTPSenderFailedException.class).isPresent()
                ? MailStatus.SENDER_REFUSED : MailStatus.NOT_SENT);
    }

    /** What holds at every step of the conversation; {@code refused}: what a refusal for good means at this one. */
    private static MailStatus kind(SMTPTransport transport, Exception failure, MailStatus refused) {
        int reply = transport.getLastReturnCode();
        if (reply == BROKEN_OFF || cause(failure, IOException.class).isPresent()) {
            return MailStatus.SERVER_UNREACHABLE;
        }
        if (reply >= TEMPORARY && reply < PERMANENT) {
            return MailStatus.TEMPORARILY_REFUSED;
        }
        return reply == AUTHENTICATION_REQUIRED ? MailStatus.AUTHENTICATION_FAILED : refused;
    }

    private static List<java.util.logging.Logger> silenced(String... names) {
        List<java.util.logging.Logger> loggers = Stream.of(names).map(java.util.logging.Logger::getLogger).toList();
        loggers.forEach(logger -> logger.setFilter(record -> false));
        return loggers;
    }

    /**
     * Q-SEC-9: a copy for the log with the classes and stack frames of a defect and its causes. The messages are left
     * out: one of the library may quote the server.
     */
    private static Throwable withoutMessages(Throwable defect) {
        Throwable copy = new Throwable(defect.getClass().getName(),
                defect.getCause() == null ? null : withoutMessages(defect.getCause()));
        copy.setStackTrace(defect.getStackTrace());
        return copy;
    }

    private static <T extends Throwable> Optional<T> cause(Throwable failure, Class<T> type) {
        return Stream.iterate(failure, cause -> cause != null, Throwable::getCause).filter(type::isInstance)
                .map(type::cast).findFirst();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    /** @param mayHaveArrived see {@link MailResult} */
    record Delivery(MailStatus status, boolean mayHaveArrived) {

        /** Nothing has left this machine. */
        static Delivery none(MailStatus status) {
            return new Delivery(status, false);
        }
    }

    /**
     * Tells a refused STARTTLS from other refusals, which the library reports with the same exception, and notes when
     * the whole mail has been handed over without a refusal.
     */
    private static final class Transport extends SMTPTransport {

        private final AtomicBoolean handedOver;

        Transport(Session session, AtomicBoolean handedOver) {
            super(session, null);
            this.handedOver = handedOver;
        }

        /** Sends the line that ends the mail and waits for the answer to the mail. */
        @Override
        protected void finishData() throws IOException, MessagingException {
            handedOver.set(true);
            try {
                super.finishData();
            } catch (MessagingException failure) {
                if (getLastReturnCode() >= TEMPORARY) {
                    handedOver.set(false); // the server has answered that it does not take the mail
                }
                throw failure;
            }
        }

        @Override
        protected void startTLS() throws MessagingException {
            try {
                super.startTLS();
            } catch (MessagingException refused) {
                boolean forGood = getLastReturnCode() == READY_FOR_TLS || getLastReturnCode() >= PERMANENT;
                throw forGood ? new MessagingException(STARTTLS, new SSLException(refused)) : refused;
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
