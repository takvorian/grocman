package de.tiktak.grocman.barcode.domain;

import java.util.List;
import java.util.Optional;

/**
 * What the services said together.
 *
 * @param hit the first service that knows the barcode
 * @param attempts in the order the services were asked
 */
public record SearchResult(Optional<Hit> hit, List<LookupAttempt> attempts) {

    /** The product and the service it comes from. */
    public record Hit(ReadyProvider source, ServiceProduct product) {
    }

    public SearchResult {
        attempts = List.copyOf(attempts);
    }
}
