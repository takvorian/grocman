package de.tiktak.grocman.stock.domain;

/** The record of another module a transaction belongs to; only stored and returned. */
public record BookingReference(BookingReferenceType type, long id) {
}
