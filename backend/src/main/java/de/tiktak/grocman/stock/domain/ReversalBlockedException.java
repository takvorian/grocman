package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BlockingRecord;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import java.util.List;

/** 422 {@code REVERSAL_BLOCKED} with the later transactions that have to be reversed first (FM-BK-3). */
class ReversalBlockedException extends BusinessRuleException {

    private static final long serialVersionUID = 1L;

    private final transient List<BlockingRecord> blockedBy;

    ReversalBlockedException(List<StockTransaction> later) {
        super(ErrorCodes.REVERSAL_BLOCKED);
        blockedBy = later.stream().map(transaction -> new BlockingRecord(transaction.getId(),
                transaction.getBookingType().name(), transaction.getOccurredAt())).toList();
    }

    @Override
    public List<BlockingRecord> getBlockedBy() {
        return blockedBy;
    }
}
