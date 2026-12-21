package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/** A storage location as entered (W08.1, FM-L-1). */
public record LocationDraft(String name, @Nullable String description, LocationType type, boolean active) {
}
