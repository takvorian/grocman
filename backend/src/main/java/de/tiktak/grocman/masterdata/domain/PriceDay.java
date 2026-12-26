package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;

/** A day on which a product has prices recorded in a unit. */
public record PriceDay(long productId, long unitId, LocalDate date) {
}
