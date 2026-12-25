package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Filter of the list of state transitions (W09.2); {@code null} means "any".
 *
 * @param text part of the product name, ignoring case and accents
 * @param stateId transitions from or to this state
 */
public record TransitionFilter(@Nullable String text, @Nullable Long productId, @Nullable Long actionId,
        @Nullable Long stateId) {
}
