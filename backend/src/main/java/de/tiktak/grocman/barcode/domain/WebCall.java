package de.tiktak.grocman.barcode.domain;

import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * A request to another server.
 *
 * @param address complete {@code http} or {@code https} address, percent-encoded
 * @param headers headers besides those the client sets itself; upper and lower case of their names is ignored
 * @param timeout for everything together: name resolution, connection, answer
 * @param maxBytes largest answer that is read, counted after decompression
 */
public record WebCall(URI address, Map<String, String> headers, NetworkScope scope, Duration timeout,
        int maxBytes) {

    public WebCall {
        Map<String, String> anyCase = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        anyCase.putAll(headers);
        headers = Collections.unmodifiableMap(anyCase);
    }

    /** Only the host: path, parameters and headers can hold a key (D34, Q-SEC-9). */
    @Override
    public String toString() {
        return "WebCall[" + address.getHost() + "]";
    }
}
