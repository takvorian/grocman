package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;

/** The latest day with a price that counts of a product at a store, per unit it was recorded in (query result). */
public record StorePriceDay(long productId, long storeId, long unitId, LocalDate date) {
}
