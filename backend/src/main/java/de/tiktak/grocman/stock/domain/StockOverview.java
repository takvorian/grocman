package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.data.domain.Page;

/**
 * The stock overview (FM-S-5): one page of rows, and what is said about everything the filter leaves.
 *
 * @param products different products, those without stock included
 * @param value of all entries (FM-S-7), rounded once
 * @param entriesAtLastPrice of {@code entries}: without a price of their own, counted with the last known one
 * @param entriesWithoutPrice of {@code entries}: no price is known, counted with 0
 * @param counts by status for the other filters, whatever statuses the filter names (W03.1): products for a status of
 *     products, entries for the others
 */
public record StockOverview(Page<StockOverviewRow> rows, long products, long entries, BigDecimal value,
        long entriesAtLastPrice, long entriesWithoutPrice, Map<StockStatus, Long> counts) {
}
