package de.tiktak.grocman.common.error;

import java.sql.SQLException;
import java.util.Set;
import org.hibernate.StaleStateException;
import org.springframework.dao.ConcurrencyFailureException;

/**
 * Recognises failures caused by a concurrent change of the same data (Q-NF-2), so that they are answered with 409
 * {@code CONCURRENT_MODIFICATION} instead of 500, however the persistence layer reports them: Spring's
 * {@link ConcurrencyFailureException} family (optimistic and pessimistic locking, lock acquisition, deadlock loser),
 * the JPA and Hibernate lock exceptions, and SQL exceptions anywhere in the cause chain whose SQLState or vendor code
 * means a serialisation failure, deadlock, lock timeout or a snapshot-isolation conflict.
 */
final class ConcurrencyFailures {

    /** SQLState class "transaction rollback": serialisation failure (40001), deadlock (40P01), … */
    private static final String TRANSACTION_ROLLBACK_CLASS = "40";
    /** PostgreSQL: lock not available. */
    private static final String LOCK_NOT_AVAILABLE = "55P03";
    /** MariaDB/MySQL: 1020 "Record has changed since last read" (snapshot isolation), 1205 lock wait timeout. */
    private static final Set<Integer> MYSQL_FAMILY_CONFLICT_CODES = Set.of(1020, 1205);
    private static final String MYSQL_FAMILY_GENERAL_STATE = "HY000";

    private ConcurrencyFailures() {
    }

    /** Whether {@code failure} or one of its causes reports a concurrent change. */
    static boolean isConcurrencyFailure(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (isConcurrencyType(cause) || cause instanceof SQLException sql && isConcurrencyState(sql)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isConcurrencyType(Throwable cause) {
        return cause instanceof ConcurrencyFailureException
                || cause instanceof jakarta.persistence.OptimisticLockException
                || cause instanceof jakarta.persistence.PessimisticLockException
                || cause instanceof jakarta.persistence.LockTimeoutException
                || cause instanceof StaleStateException;
    }

    private static boolean isConcurrencyState(SQLException sql) {
        String state = sql.getSQLState();
        if (state == null) {
            return false;
        }
        return state.startsWith(TRANSACTION_ROLLBACK_CLASS) || state.equals(LOCK_NOT_AVAILABLE)
                || state.equals(MYSQL_FAMILY_GENERAL_STATE) && MYSQL_FAMILY_CONFLICT_CODES.contains(sql.getErrorCode());
    }
}
