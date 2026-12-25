package de.tiktak.grocman.barcode.domain;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

/** What a service said about a barcode. */
public sealed interface LookupOutcome {

    /** The service knows the product. */
    record Found(ServiceProduct product) implements LookupOutcome {
    }

    /** Neither the service nor its family knows the barcode, or it knows no name for it (D34 (f)). */
    record NotFound() implements LookupOutcome {
    }

    /** Another service of the family has the product (D34 (c)). */
    record Elsewhere(String providerIdentifier) implements LookupOutcome {
    }

    /**
     * No usable answer.
     *
     * @param pause how long to leave the service alone; {@code null}: ask again next time
     */
    record Failed(LookupFailure reason, @Nullable Duration pause) implements LookupOutcome {

        public Failed(LookupFailure reason) {
            this(reason, null);
        }
    }
}
