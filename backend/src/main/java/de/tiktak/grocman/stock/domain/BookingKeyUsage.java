package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyUsageCounter;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Reports the keys of transactions to the key module (FM-K-3): a key of a booking is only deactivated. */
@Component
class BookingKeyUsage implements KeyUsageCounter {

    private final StockTransactionRepository transactions;

    BookingKeyUsage(StockTransactionRepository transactions) {
        this.transactions = transactions;
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> keyIds) {
        return transactions.countByKeys(keyIds).stream()
                .collect(Collectors.toMap(UsageCount::id, UsageCount::count));
    }

    @Override
    public Set<String> foreignKeys() {
        return Set.of("fk_stock_transaction_key");
    }
}
