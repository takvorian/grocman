package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.JournalRow;
import de.tiktak.grocman.stock.domain.JournalTotals;
import de.tiktak.grocman.stock.domain.JournalUser;
import de.tiktak.grocman.stock.domain.StockTransactionView;
import org.springframework.stereotype.Component;

/** Maps the journal and its sums. */
@Component
public class JournalMapper {

    public JournalRowResponse toResponse(JournalRow line) {
        StockTransactionView transaction = line.transaction();
        StockTransactionView.Row row = transaction.rows().getFirst();
        return new JournalRowResponse(row.id(), transaction.id(), line.transactionRows(), transaction.type(),
                StockMapper.toRef(transaction.key()), transaction.occurredAt(), transaction.createdAt(),
                transaction.userId(), transaction.userName(), transaction.source(), transaction.note(),
                transaction.referenceType(), transaction.referenceId(), transaction.reversesTransactionId(),
                transaction.reversedByTransactionId(), line.reversedAt(), line.reversible(),
                StockMapper.toResponse(row));
    }

    public JournalTotalsResponse toResponse(JournalTotals totals) {
        return new JournalTotalsResponse(toResponse(totals.receipts()), toResponse(totals.consumption()),
                toResponse(totals.spoilage()), new JournalTotalsResponse.JournalCorrectionsResponse(
                        toResponse(totals.corrections().increase()), toResponse(totals.corrections().decrease())));
    }

    public JournalUserResponse toResponse(JournalUser user) {
        return new JournalUserResponse(user.id(), user.name());
    }

    private static JournalTotalsResponse.JournalTotalResponse toResponse(JournalTotals.Total total) {
        return new JournalTotalsResponse.JournalTotalResponse(total.amounts().stream()
                .map(sum -> new JournalTotalsResponse.JournalAmountResponse(sum.amount(),
                        StockMapper.toRef(sum.unit()))).toList(), total.value(), total.rowsWithoutPrice());
    }
}
