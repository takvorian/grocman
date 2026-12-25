package de.tiktak.grocman.barcode.domain;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.tiktak.grocman.barcode.persistence.BarcodeLookupCacheRepository;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The internet of the integration tests: every request goes through the real HTTP client to a server on this machine,
 * whatever host it names. A host without a prepared answer gives HTTP 500, so no test ever reaches a real service.
 * Whether an address may be reached at all is tested in {@code HttpWebRequestsTest}.
 */
@TestComponent
@Primary
public class FakeWeb implements WebRequests, AutoCloseable {

    public static final String FOOD = "world.openfoodfacts.org";
    public static final String BEAUTY = "world.openbeautyfacts.org";
    private static final String ORIGINAL_HOST = "X-Original-Host";

    private final BarcodeProviderRepository providers;
    private final BarcodeLookupCacheRepository cache;
    private final RequestBudget budget;
    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpWebRequests client = new HttpWebRequests((address, scope) -> address.isLoopbackAddress());
    private final Map<String, Answer> answers = new ConcurrentHashMap<>();
    private final List<WebCall> requests = new CopyOnWriteArrayList<>();
    private final List<Headers> received = new CopyOnWriteArrayList<>();
    private volatile BooleanSupplier released = () -> true;

    private record Answer(int status, byte[] body, Map<String, String> headers) {
    }

    FakeWeb(BarcodeProviderRepository providers, BarcodeLookupCacheRepository cache, RequestBudget budget)
            throws IOException {
        this.providers = providers;
        this.cache = cache;
        this.budget = budget;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    /** No answers, no requests, no cache, no pauses; only the shipped services, active, in their first order. */
    public void reset() {
        answers.clear();
        requests.clear();
        received.clear();
        released = () -> true;
        ((Map<?, ?>) ReflectionTestUtils.getField(budget, "families")).clear();
        cache.deleteAll();
        providers.findAll().stream().filter(provider -> !provider.isShipped()).forEach(providers::delete);
        List<String> shipped = List.of("openFoodFacts", "openBeautyFacts", "openProductsFacts", "openPetFoodFacts");
        providers.findAll().forEach(provider -> {
            provider.change(true, BarcodeProvider.DEFAULT_TIMEOUT_SECONDS, null);
            provider.setSortOrder(shipped.indexOf(provider.getService()) + 1);
            providers.save(provider);
        });
    }

    public void answer(String host, int status, String body) {
        answer(host, status, body, Map.of());
    }

    public void answer(String host, int status, String body, Map<String, String> headers) {
        answers.put(host, new Answer(status, body.getBytes(StandardCharsets.UTF_8), headers));
    }

    public void answer(String host, byte[] body) {
        answers.put(host, new Answer(200, body, Map.of()));
    }

    /**
     * Holds every request from now on until the condition is true: the application has sent it and waits. The hold is
     * outside the time limit of the request.
     */
    public void holdRequestsUntil(BooleanSupplier condition) {
        released = condition;
    }

    /** How many callers wait for a search that another one runs. */
    public static int waitingFor(ProviderSearch search) {
        Map<?, ?> running = (Map<?, ?>) ReflectionTestUtils.getField(search, "running");
        return running.values().stream().mapToInt(result -> ((CompletableFuture<?>) result).getNumberOfDependents())
                .sum();
    }

    /** All requests since {@link #reset}, as the application sent them. */
    public List<WebCall> requests() {
        return List.copyOf(requests);
    }

    /** The headers of each request as they arrived at the server. */
    public List<Headers> received() {
        return List.copyOf(received);
    }

    public List<String> hosts() {
        return requests.stream().map(request -> request.address().getHost()).toList();
    }

    @Override
    public WebAnswer get(WebCall request) throws WebFailure {
        requests.add(request);
        while (!released.getAsBoolean()) {
            LockSupport.parkNanos(1_000_000);
            if (Thread.interrupted()) {
                throw new IllegalStateException("The test ended before the request was released");
            }
        }
        URI original = request.address();
        Map<String, String> headers = new HashMap<>(request.headers());
        headers.put(ORIGINAL_HOST, original.getHost());
        URI local = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + original.getRawPath()
                + (original.getRawQuery() == null ? "" : "?" + original.getRawQuery()));
        return client.get(new WebCall(local, headers, request.scope(), request.timeout(), request.maxBytes()));
    }

    private void handle(HttpExchange exchange) throws IOException {
        received.add(exchange.getRequestHeaders());
        Answer answer = answers.getOrDefault(exchange.getRequestHeaders().getFirst(ORIGINAL_HOST),
                new Answer(500, new byte[0], Map.of()));
        answer.headers().forEach(exchange.getResponseHeaders()::set);
        exchange.sendResponseHeaders(answer.status(), answer.body().length == 0 ? -1 : answer.body().length);
        exchange.getResponseBody().write(answer.body());
        exchange.close();
    }

    @Override
    public void close() throws IOException {
        server.stop(0);
        executor.shutdownNow();
        client.close();
    }
}
