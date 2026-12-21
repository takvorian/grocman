package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/** A product group as entered (W10.2). */
public record ProductGroupDraft(String name, @Nullable String description, boolean active) {
}
