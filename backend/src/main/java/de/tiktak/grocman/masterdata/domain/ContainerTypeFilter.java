package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/** Filters of the container type list (W08.4); {@code null} means "any". */
public record ContainerTypeFilter(@Nullable Boolean active) {
}
