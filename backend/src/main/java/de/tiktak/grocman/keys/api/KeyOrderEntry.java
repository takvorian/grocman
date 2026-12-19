package de.tiktak.grocman.keys.api;

import jakarta.validation.constraints.NotNull;

/** A key in {@link KeyOrderRequest} and the version the client read. */
public record KeyOrderEntry(@NotNull Long id, @NotNull Long version) {
}
