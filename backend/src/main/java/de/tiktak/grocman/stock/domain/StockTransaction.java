package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.BookingType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One user action in the stock (FM-BK-1). Written once by {@link StockLedger}, never deleted; only
 * {@code reversedByTransactionId} is set later (FM-BK-2, FM-BK-3).
 */
@Entity
public class StockTransaction extends BaseEntity {

    /** Longest note (column {@code note}). */
    public static final int NOTE_MAX_LENGTH = 500;
    private static final int TYPE_LENGTH = 20;
    private static final int REFERENCE_TYPE_LENGTH = 30;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = TYPE_LENGTH)
    private BookingType bookingType;

    @Column(updatable = false)
    private @Nullable Long keyId;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(updatable = false)
    private @Nullable Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = TYPE_LENGTH)
    private BookingSource source;

    @Column(updatable = false, length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false, length = REFERENCE_TYPE_LENGTH)
    private @Nullable BookingReferenceType referenceType;

    @Column(updatable = false)
    private @Nullable Long referenceId;

    @Column(updatable = false)
    private @Nullable Long reversesTransactionId;

    private @Nullable Long reversedByTransactionId;

    protected StockTransaction() {
    }

    StockTransaction(TransactionDraft draft, @Nullable Long userId) {
        bookingType = draft.type();
        keyId = draft.keyId();
        occurredAt = draft.occurredAt();
        this.userId = userId;
        source = draft.source();
        note = Notes.stored(draft.note());
        BookingReference reference = draft.reference();
        referenceType = reference == null ? null : reference.type();
        referenceId = reference == null ? null : reference.id();
        reversesTransactionId = draft.reverses() == null ? null : draft.reverses().getId();
    }

    /** Only for {@link StockLedger} (FM-BK-3). */
    void markReversedBy(StockTransaction reversal) {
        reversedByTransactionId = reversal.getId();
    }

    public BookingType getBookingType() {
        return bookingType;
    }

    public @Nullable Long getKeyId() {
        return keyId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public @Nullable Long getUserId() {
        return userId;
    }

    public BookingSource getSource() {
        return source;
    }

    public @Nullable String getNote() {
        return note;
    }

    public @Nullable BookingReferenceType getReferenceType() {
        return referenceType;
    }

    public @Nullable Long getReferenceId() {
        return referenceId;
    }

    public @Nullable Long getReversesTransactionId() {
        return reversesTransactionId;
    }

    public @Nullable Long getReversedByTransactionId() {
        return reversedByTransactionId;
    }
}
