package de.tiktak.grocman.stock.api;

/** The key of a transaction (FM-BK-4) as a coloured badge (FM-K-1). */
public record BookingKeyRef(Long id, String name, String color) {
}
