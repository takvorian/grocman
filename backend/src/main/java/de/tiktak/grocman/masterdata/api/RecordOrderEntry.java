package de.tiktak.grocman.masterdata.api;

import jakarta.validation.constraints.NotNull;

/** A record in a new order and the version the client read (API-C-6). */
public record RecordOrderEntry(@NotNull Long id, @NotNull Long version) {
}
