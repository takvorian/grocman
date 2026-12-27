package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * What every preview says about the transaction it would book.
 *
 * @param key the key asked for, else the default key (FM-BK-4)
 * @param keyRequired the booking is refused without a key
 */
record PreviewHead(Instant occurredAt, @Nullable KeyTag key, boolean keyRequired) {
}
