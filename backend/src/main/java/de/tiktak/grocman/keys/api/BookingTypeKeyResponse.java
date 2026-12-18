package de.tiktak.grocman.keys.api;

/**
 * An active key offered for a booking type ({@link BookingTypeResponse}).
 *
 * @param isDefault the suggestion of the dialog when the key type is not required (FM-BK-4)
 */
public record BookingTypeKeyResponse(Long id, String name, String color, Boolean isDefault) {
}
