package de.tiktak.grocman.keys.domain;

/**
 * The state of a key as entered (W22.2), for creating and replacing it.
 *
 * @param color {@code #RRGGBB} ({@link BookingKey#COLOR_PATTERN}), any case
 * @param defaultKey the key is the default of its key type (FM-K-3, FM-BK-4); only an active key can be
 */
public record KeyDraft(String name, String color, boolean defaultKey, boolean active) {
}
