package de.tiktak.grocman.stock.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A line of the journal (FM-BK-18): one row with the data of its transaction.
 *
 * @param transaction with this row only
 * @param transactionRows how many rows the whole transaction has (W21.3)
 * @param reversedAt when the transaction was reversed; {@code null}: it was not
 * @param reversible whether {@link ReversalService} would reverse the transaction now (FM-BK-3)
 */
public record JournalRow(StockTransactionView transaction, long transactionRows, @Nullable Instant reversedAt,
        boolean reversible) {
}
