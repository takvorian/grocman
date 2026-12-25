package de.tiktak.grocman.barcode.api;

import jakarta.validation.constraints.NotNull;

/** A service in the new order and the version the client read (API-C-6). */
public record ProviderOrderEntry(@NotNull Long id, @NotNull Long version) {
}
