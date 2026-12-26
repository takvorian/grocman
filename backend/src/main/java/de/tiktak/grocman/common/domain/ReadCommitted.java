package de.tiktak.grocman.common.domain;

import java.sql.Connection;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Checks that the current transaction was started with isolation {@code READ_COMMITTED}. Spring ignores the isolation
 * of a {@code @Transactional} method that joins a transaction its caller already holds, so a rule that needs to see
 * what concurrent transactions committed (MariaDB defaults to {@code REPEATABLE READ}, which reads from an older
 * snapshot) checks it at run time instead of trusting the annotation.
 */
public final class ReadCommitted {

    private ReadCommitted() {
    }

    /** @throws IllegalStateException when no transaction is active or it was not started as {@code READ_COMMITTED} */
    public static void require(String purpose) {
        Integer isolation = TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        if (!TransactionSynchronizationManager.isActualTransactionActive() || isolation == null
                || isolation != Connection.TRANSACTION_READ_COMMITTED) {
            throw new IllegalStateException(purpose + " needs a transaction of its own with isolation READ_COMMITTED; "
                    + "it was called inside a transaction with another isolation");
        }
    }
}
