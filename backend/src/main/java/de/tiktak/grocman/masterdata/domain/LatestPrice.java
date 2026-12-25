package de.tiktak.grocman.masterdata.domain;

import java.time.LocalDate;

/**
 * The price recorded last on a day, per product and unit it was recorded in (FM-PR-5).
 *
 * @param priceId the largest id of that day
 */
public record LatestPrice(long productId, long unitId, LocalDate date, long priceId) {

    /** The day it stands for. */
    PriceDay day() {
        return new PriceDay(productId, unitId, date);
    }
}
