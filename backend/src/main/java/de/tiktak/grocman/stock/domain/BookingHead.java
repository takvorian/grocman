package de.tiktak.grocman.stock.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What a request says about its transaction, the same for every booking type.
 *
 * @param keyId the key (FM-BK-4)
 * @param occurredAt {@code null}: now (FM-BK-5)
 * @param source from the way the caller is signed in, never from the request body
 */
public record BookingHead(@Nullable Long keyId, @Nullable Instant occurredAt, @Nullable String note,
        BookingSource source) {
}
