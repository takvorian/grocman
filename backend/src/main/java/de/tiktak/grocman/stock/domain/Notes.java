package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/** Notes of entries and transactions: without white space at either end, and none instead of an empty one. */
final class Notes {

    private Notes() {
    }

    static @Nullable String stored(@Nullable String text) {
        String trimmed = text == null ? "" : text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
