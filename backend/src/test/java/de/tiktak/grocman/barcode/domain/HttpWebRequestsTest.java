package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-3, FM-BC-6, D34 (f), (g): the rules for requests to other servers, against a server on this machine. */
class HttpWebRequestsTest {

    private static final int MAX_BYTES = 1000;
    private static final Duration PATIENT = Duration.ofSeconds(20);
    private static final Duration SHORT = Duration.ofMillis(300);
    private static final String SECRET = "top-secret";

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch testEnded = new CountDownLatch(1);
    private final List<String> requested = new CopyOnWriteArrayList<>();
    /** The application's client, except that it may reach this machine. */
    private final HttpWebRequests web = new HttpWebRequests((address, scope) -> address.isLoopbackAddress());
    private HttpServer server;

    private interface Handler {
        void handle(HttpExchange exchange) throws Exception;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.start();
    }

    @AfterEach
    void stopServer() throws IOException {
        testEnded.countDown();
        web.close();
        server.stop(0);
        executor.shutdownNow();
    }

    private void on(String path, Handler handler) {
        server.createContext(path, exchange -> {
            requested.add(exchange.getRequestURI().getPath());
            try (exchange) {
                handler.handle(exchange);
            } catch (Exception ended) {
                // the client has gone, as intended
            }
        });
    }

    private static void send(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
    }

    private WebCall request(String path, Duration timeout) {
        return new WebCall(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path),
                Map.of("User-Agent", "GrocMan/test", "X-Key", SECRET), NetworkScope.PUBLIC, timeout, MAX_BYTES);
    }

    private void assertFails(WebRequests requests, WebCall request, LookupFailure reason) {
        assertThatThrownBy(() -> requests.get(request)).isInstanceOfSatisfying(WebFailure.class, failure -> {
            assertThat(failure.reason()).isEqualTo(reason);
            assertThat(failure).hasMessage(reason.name()).hasNoCause();
        });
    }

    @Test
    void anAnswer_isReturnedWithStatusBodyAndRetryAfter() throws Exception {
        on("/", exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "17");
            send(exchange, 429, exchange.getRequestHeaders().getFirst("User-Agent").getBytes(StandardCharsets.UTF_8));
        });

        WebAnswer answer = web.get(request("/", PATIENT));

        assertThat(answer.status()).isEqualTo(429);
        assertThat(answer.body()).asString().isEqualTo("GrocMan/test");
        assertThat(answer.retryAfter()).isEqualTo("17");
    }

    @Test
    void anAnswerWithoutBody_isEmpty() throws Exception {
        on("/", exchange -> send(exchange, 204, new byte[0]));

        assertThat(web.get(request("/", PATIENT)).body()).isEmpty();
    }

    @Test // FM-BC-3
    void noAnswerInTime_isATimeout() {
        on("/", exchange -> testEnded.await());

        assertFails(web, request("/", SHORT), LookupFailure.TIMEOUT);
    }

    @Test // FM-BC-3: the limit is for the whole answer, not for the pause between two bytes
    void anAnswerThatTrickles_isATimeout() {
        on("/", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            OutputStream body = exchange.getResponseBody();
            while (testEnded.getCount() > 0) {
                body.write('x');
                body.flush();
                Thread.sleep(50);
            }
        });

        assertFails(web, request("/", SHORT), LookupFailure.TIMEOUT);
    }

    @Test
    void anAnswerOfTheLargestSize_isRead() throws Exception {
        on("/", exchange -> send(exchange, 200, new byte[MAX_BYTES]));

        assertThat(web.get(request("/", PATIENT)).body()).hasSize(MAX_BYTES);
    }

    @Test
    void aLargerAnswer_isRefused() {
        on("/", exchange -> send(exchange, 200, new byte[MAX_BYTES + 1]));

        assertFails(web, request("/", PATIENT), LookupFailure.TOO_LARGE);
    }

    @Test // it does not wait for the end of an endless answer
    void anEndlessAnswer_isRefusedAtOnce() {
        on("/", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            while (testEnded.getCount() > 0) {
                exchange.getResponseBody().write(new byte[MAX_BYTES]);
            }
        });

        assertFails(web, request("/", PATIENT), LookupFailure.TOO_LARGE);
    }

    @Test
    void theSizeOfACompressedAnswer_countsUncompressed() throws Exception {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(new byte[MAX_BYTES * 100]);
        }
        assertThat(compressed.size()).isLessThan(MAX_BYTES);
        on("/", exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            send(exchange, 200, compressed.toByteArray());
        });

        assertFails(web, request("/", PATIENT), LookupFailure.TOO_LARGE);
    }

    @Test // a redirect would lead to an unchecked address and take the key along
    void aRedirect_isNotFollowed() throws Exception {
        on("/old", exchange -> {
            exchange.getResponseHeaders().set("Location", "/new");
            send(exchange, 302, new byte[0]);
        });
        on("/new", exchange -> send(exchange, 200, new byte[1]));

        assertThat(web.get(request("/old", PATIENT)).status()).isEqualTo(302);
        assertThat(requested).containsExactly("/old");
    }

    @Test
    void cookies_areNotSentBack() throws Exception {
        List<String> cookies = new CopyOnWriteArrayList<>();
        on("/", exchange -> {
            cookies.addAll(exchange.getRequestHeaders().getOrDefault("Cookie", List.of()));
            exchange.getResponseHeaders().set("Set-Cookie", "id=1");
            send(exchange, 200, new byte[0]);
        });

        web.get(request("/", PATIENT));
        web.get(request("/", PATIENT));

        assertThat(requested).hasSize(2);
        assertThat(cookies).isEmpty();
    }

    @Test
    void aRefusedConnection_isUnreachable() throws Exception {
        int free;
        try (ServerSocket socket = new ServerSocket(0)) {
            free = socket.getLocalPort();
        }

        assertFails(web, new WebCall(URI.create("http://127.0.0.1:" + free + "/" + SECRET), Map.of(),
                NetworkScope.PUBLIC, PATIENT, MAX_BYTES), LookupFailure.UNREACHABLE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///etc/passwd", "ftp://example.org/x", "/only/a/path", "http:///nohost",
        "http://127.0.0.1:0/", "http://127.0.0.1:65536/", "http://127.0.0.1:99999/"})
    void otherAddressesThanHttp_areRefused(String address) {
        assertFails(web, new WebCall(URI.create(address), Map.of(), NetworkScope.HOME_NETWORK, PATIENT,
                MAX_BYTES), LookupFailure.ADDRESS_REFUSED);
    }

    @Test
    void theSchemeInCapitals_isTheSame() throws Exception {
        on("/", exchange -> send(exchange, 200, new byte[0]));

        assertThat(web.get(new WebCall(URI.create("HTTP://127.0.0.1:" + server.getAddress().getPort() + "/"),
                Map.of(), NetworkScope.PUBLIC, PATIENT, MAX_BYTES)).status()).isEqualTo(200);
    }

    @ParameterizedTest // with the rules of the application: this machine, whatever it is called
    @ValueSource(strings = {"127.0.0.1", "localhost", "[::1]", "[::ffff:127.0.0.1]", "0.0.0.0", "2130706433"})
    void thisMachine_isNeverAsked(String host) throws Exception {
        on("/", exchange -> send(exchange, 200, new byte[0]));

        try (HttpWebRequests strict = new HttpWebRequests()) {
            for (NetworkScope scope : NetworkScope.values()) {
                assertThatThrownBy(() -> strict.get(new WebCall(URI.create("http://" + host + ":"
                        + server.getAddress().getPort() + "/"), Map.of(), scope, PATIENT, MAX_BYTES)))
                        .isInstanceOf(WebFailure.class);
            }
        }
        assertThat(requested).isEmpty();
    }

    @Test
    void anAddressTheRulesForbid_isRefusedWithItsReason() throws Exception {
        try (HttpWebRequests strict = new HttpWebRequests()) {
            assertFails(strict, request("/", PATIENT), LookupFailure.ADDRESS_REFUSED);
        }
    }

    @Test // Q-SEC-9
    void aRequest_namesOnlyItsHost() {
        assertThat(request("/" + SECRET, PATIENT)).asString().isEqualTo("WebCall[127.0.0.1]");
    }
}
