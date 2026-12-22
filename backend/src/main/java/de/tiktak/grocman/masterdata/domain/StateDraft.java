package de.tiktak.grocman.masterdata.domain;

/**
 * A state as entered (W09.1).
 *
 * @param color {@code #RRGGBB} ({@code common.validation.Colors}), any case
 */
public record StateDraft(String name, String color, boolean active) {
}
