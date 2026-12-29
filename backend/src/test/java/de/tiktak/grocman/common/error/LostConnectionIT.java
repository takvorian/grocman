package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.SerializationContext;

/** A client that went away while its answer was written is no error of the application (API-C-5, Q-NF-4). */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LostConnectionIT {

    private static final int TIMEOUT_MILLIS = 60_000;
    /** Together many megabytes: more than the buffers of any operating system take from a client that does not read. */
    private static final int REQUESTS = 60;
    private static final int SMALL_BUFFER = 1024;
    private static final String TEXTS = "GET /api/v1/i18n/en?scope=web HTTP/1.1\r\nHost: localhost\r\n";

    @LocalServerPort
    private int port;
    @Autowired
    private GlobalExceptionHandler handler;
    @Autowired
    private TestUsers users;

    private final BlockingQueue<ILoggingEvent> logged = new LinkedBlockingQueue<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
        @Override
        protected void append(ILoggingEvent event) {
            logged.add(event);
        }
    };
    private Level level;

    @BeforeEach
    void listen() {
        level = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(appender);
        logger.setLevel(level);
    }

    private ResponseEntity<ProblemResponse> handled(Exception ex) {
        return handler.handleUnwritable(ex, new MockHttpServletRequest("GET", "/api/v1/stock"));
    }

    private static HttpMessageNotWritableException notWritable(Throwable cause) {
        return new HttpMessageNotWritableException("Could not write JSON", cause);
    }

    /** As Jackson wraps what happens inside a value. */
    private static DatabindException whileWriting(Exception cause) {
        return (DatabindException) DatabindException.wrapWithPath((SerializationContext) null, cause,
                new JacksonException.Reference(null, "content"));
    }

    @Test // whatever the operating system calls it: only the types count
    void lostConnection_isNeitherLoggedAsAnErrorNorAnswered() {
        IOException reset = new IOException("whatever the operating system says");
        for (Exception lost : new Exception[] {new ClientAbortException(reset),
                new AsyncRequestNotUsableException("failed to write", reset), notWritable(reset),
                notWritable(JacksonIOException.construct(new ClientAbortException(reset))),
                notWritable(whileWriting(new AsyncRequestNotUsableException("failed to write", reset))),
                notWritable(new AsyncRequestNotUsableException("failed to write", reset))}) {
            assertThat(handled(lost)).as(lost.toString()).isNull();
            assertThat(logged.remove()).satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
                assertThat(event.getThrowableProxy()).isNull();
                assertThat(event.getFormattedMessage()).contains("GET /api/v1/stock").doesNotContain("whatever");
            });
        }
        assertThat(logged).isEmpty();
    }

    @Test // also with the very words of a lost connection, and also when a value could not read something itself
    void answerThatCannotBeSerialised_staysAnError() {
        UncheckedIOException unreadable = new UncheckedIOException(new IOException("Broken pipe"));
        for (Exception defect : new Exception[] {notWritable(new IllegalStateException("Broken pipe")),
                notWritable(whileWriting(unreadable)),
                new HttpMessageNotWritableException("No converter")}) {
            assertThat(handled(defect).getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(logged.remove()).satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getThrowableProxy()).isNotNull();
            });
        }
    }

    @Test // a real Tomcat: the client leaves in the middle of a large answer
    void clientThatLeaves_isNoError() throws Exception {
        try (Socket socket = new Socket()) {
            socket.setReceiveBufferSize(SMALL_BUFFER);
            socket.setSoTimeout(TIMEOUT_MILLIS);
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), TIMEOUT_MILLIS);
            String request = TEXTS + "Authorization: Bearer " + users.tokenWithPermissions().token() + "\r\n\r\n";
            socket.getOutputStream().write(request.repeat(REQUESTS).getBytes(StandardCharsets.US_ASCII));
            assertThat(new String(socket.getInputStream().readNBytes("HTTP/1.1 200".length()),
                    StandardCharsets.US_ASCII)).isEqualTo("HTTP/1.1 200");
            socket.setSoLinger(true, 0); // closing resets the connection, whatever has not been read
        }

        ILoggingEvent event = logged.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        assertThat(event).as("the answer that could not be written").isNotNull();
        assertThat(event.getLevel()).isEqualTo(Level.DEBUG);
        assertThat(event.getFormattedMessage()).contains("The client went away", "/api/v1/i18n/{");
        assertThat(nextAnswer()).startsWith("HTTP/1.1 200 ").contains("GrocMan");
        assertThat(logged).isEmpty();
    }

    private String nextAnswer() throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(TIMEOUT_MILLIS);
            socket.getOutputStream().write((TEXTS + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
}
