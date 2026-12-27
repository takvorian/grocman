package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/**
 * Somebody who has booked (W21.1).
 *
 * @param name {@code null}: the user was deleted
 */
public record JournalUser(long id, @Nullable String name) {
}
