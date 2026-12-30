package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The transaction a booking type hands to {@link StockLedger}, usually made by {@link BookingHeads#check}.
 *
 * @param reverses the transaction this one undoes; only for {@link BookingType#REVERSAL}
 */
record TransactionDraft(BookingType type, @Nullable Long keyId, Instant occurredAt, BookingSource source,
        @Nullable String note, @Nullable BookingReference reference, @Nullable StockTransaction reverses) {

    TransactionDraft belongingTo(@Nullable BookingReference record) {
        return new TransactionDraft(type, keyId, occurredAt, source, note, record, reverses);
    }

    TransactionDraft reversing(StockTransaction original) {
        return new TransactionDraft(type, keyId, occurredAt, source, note, reference, original);
    }
}
