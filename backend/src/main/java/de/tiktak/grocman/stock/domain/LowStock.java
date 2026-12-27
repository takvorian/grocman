package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;

/**
 * A product below its minimum stock (FM-S-3, FM-SH-8).
 *
 * @param unit the stock unit, in which {@code minimum} is given
 */
public record LowStock(RecordRef product, UnitSummary unit, MinimumStock minimum) {
}
