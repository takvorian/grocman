package de.tiktak.grocman.masterdata.api;

import jakarta.validation.constraints.NotNull;

/** A container type in {@link ContainerTypeOrderRequest} and the version the client read. */
public record ContainerTypeOrderEntry(@NotNull Long id, @NotNull Long version) {
}
