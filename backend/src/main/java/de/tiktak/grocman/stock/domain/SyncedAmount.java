package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;

/** The amount an import has last given an entry, in the stock unit of then (FM-IMP-3). */
public record SyncedAmount(long stockEntryId, BigDecimal amount, long unitId) {
}
