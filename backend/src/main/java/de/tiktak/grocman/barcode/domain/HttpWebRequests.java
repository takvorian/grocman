package de.tiktak.grocman.barcode.domain;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiPredicate;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.routing.RoutingSupport;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpException;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * {@link WebRequests} over HTTP, with everything a request to a foreign address needs:
 * <ul>
 *   <li>only {@code http} and {@code https}, and only addresses {@link AddressRules} permits, checked on what the name
 *       resolves to when the connection is opened;</li>
 *   <li>redirects are never followed: they would lead to an address nobody checked, and take the key along;</li>
 *   <li>one time limit for the whole request, one size limit for the decompressed answer;</li>
 *   <li>no cookies, no stored credentials, no proxy, no repetition.</li>
 * </ul>
 * Not built from {@code ExternalJson.restClientBuilder()}: Spring's client reads an oversized answer to its end before
 * it lets go of the connection. The answer is bytes here; whoever expects JSON reads it with {@code ExternalJson}.
 */
@Component
public class HttpWebRequests implements WebRequests, AutoCloseable {

    private static final Set<String> SCHEMES = Set.of("http", "https");
    private static final int NO_PORT = -1;
    private static final int MAX_PORT = 65_535;
    /** No single step takes longer than the longest time limit of a request. */
    private static final Timeout LONGEST_STEP = Timeout.ofSeconds(30);

    private final Map<NetworkScope, CloseableHttpClient> clients = new EnumMap<>(NetworkScope.class);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    HttpWebRequests() {
        this(AddressRules::isPermitted);
    }

    /** @param permitted {@link AddressRules}; tests admit their server on this machine */
    HttpWebRequests(BiPredicate<InetAddress, NetworkScope> permitted) {
        for (NetworkScope scope : NetworkScope.values()) {
            clients.put(scope, client(new PermittedAddresses(address -> permitted.test(address, scope))));
        }
    }

    private static CloseableHttpClient client(DnsResolver resolver) {
        return HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create().setDnsResolver(resolver)
                        .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(LONGEST_STEP)
                                .setSocketTimeout(LONGEST_STEP).build())
                        .build())
                .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(LONGEST_STEP).build())
                .disableRedirectHandling().disableCookieManagement().disableAuthCaching().disableAutomaticRetries()
                .build();
    }

    @Override
    public WebAnswer get(WebCall request) throws WebFailure {
        if (!isUsable(request.address())) {
            throw new WebFailure(LookupFailure.ADDRESS_REFUSED);
        }
        HttpGet get = new HttpGet(request.address());
        request.headers().forEach(get::setHeader);
        Future<WebAnswer> running = executor.submit(() -> send(get, request));
        try {
            return running.get(request.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException tooSlow) {
            throw new WebFailure(LookupFailure.TIMEOUT);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new WebFailure(LookupFailure.UNREACHABLE);
        } catch (ExecutionException failed) {
            throw failed.getCause() instanceof WebFailure failure ? failure
                    : new WebFailure(LookupFailure.UNREACHABLE);
        } finally {
            get.abort();
            running.cancel(true);
        }
    }

    /** The client would throw for a port that does not exist, and take 0 for the usual one of the scheme. */
    private static boolean isUsable(URI address) {
        return address.getScheme() != null && SCHEMES.contains(address.getScheme().toLowerCase(Locale.ROOT))
                && address.getHost() != null
                && (address.getPort() == NO_PORT || address.getPort() >= 1 && address.getPort() <= MAX_PORT);
    }

    private WebAnswer send(HttpGet get, WebCall request) throws IOException, HttpException, WebFailure {
        try (ClassicHttpResponse response = clients.get(request.scope())
                .executeOpen(RoutingSupport.determineHost(get), get, null)) {
            Header retryAfter = response.getFirstHeader(HttpHeaders.RETRY_AFTER);
            return new WebAnswer(response.getCode(), body(get, response.getEntity(), request.maxBytes()),
                    retryAfter == null ? null : retryAfter.getValue());
        } catch (RefusedAddressException refused) {
            throw new WebFailure(LookupFailure.ADDRESS_REFUSED);
        }
    }

    private static byte[] body(HttpGet get, HttpEntity entity, int maxBytes) throws IOException, WebFailure {
        if (entity == null) {
            return new byte[0];
        }
        InputStream content = entity.getContent(); // closed with the response
        byte[] body = content.readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            get.abort(); // closing alone would read the answer to its end
            throw new WebFailure(LookupFailure.TOO_LARGE);
        }
        return body;
    }

    @Override
    public void close() throws IOException {
        executor.shutdownNow();
        for (CloseableHttpClient client : clients.values()) {
            client.close();
        }
    }

    /** Resolves names, also those that are addresses already, to the permitted ones of their addresses. */
    private record PermittedAddresses(java.util.function.Predicate<InetAddress> permitted) implements DnsResolver {

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            InetAddress[] found = Arrays.stream(InetAddress.getAllByName(host)).filter(permitted)
                    .toArray(InetAddress[]::new);
            if (found.length == 0) {
                throw new RefusedAddressException();
            }
            return found;
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host;
        }
    }

    private static final class RefusedAddressException extends UnknownHostException {

        private static final long serialVersionUID = 1L;
    }
}
