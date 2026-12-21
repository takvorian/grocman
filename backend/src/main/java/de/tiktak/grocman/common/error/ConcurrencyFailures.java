package de.tiktak.grocman.common.error;

import java.sql.SQLException;
import java.util.Optional;
import org.hibernate.StaleStateException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.OptimisticLockingFailureException;

/**
 * Recognises failures caused by a concurrent change of the same data (Q-NF-2), so that they are answered with 409
 * {@code CONCURRENT_MODIFICATION} instead of 500, however the persistence layer reports them. Two kinds:
 * <ul>
 *   <li>conflicts (routine, logged at DEBUG): optimistic locking, serialisation failure (SQLState 40001), MariaDB's
 *       snapshot-isolation conflict (1020);</li>
 *   <li>lock waits (409 too, but logged at WARN so that a hanging transaction becomes visible): pessimistic locking,
 *       lock timeouts and lock acquisition failures (PostgreSQL 55P03, MariaDB 1205), deadlock losers (40P01,
 *       MariaDB 1213).</li>
 * </ul>
 * An SQL exception in the cause chain decides over the exception type wrapped around it. SQLState 40003 (statement
 * completion unknown, e.g. connection lost during commit) and the rest of class 40 are not concurrency failures.
 */
public final class ConcurrencyFailures {

    private static final String SERIALIZATION_FAILURE = "40001";
    private static final String DEADLOCK = "40P01";
    private static final String TRANSACTION_ROLLBACK_CLASS = "40";
    private static final String LOCK_NOT_AVAILABLE = "55P03";
    private static final int MYSQL_SNAPSHOT_CONFLICT = 1020;
    private static final int MYSQL_LOCK_WAIT_TIMEOUT = 1205;
    private static final int MYSQL_DEADLOCK = 1213;

    /** A recognised concurrency failure: {@code kind} and the SQL details are safe to log (no message, no values). */
    public record Failure(String kind, boolean lockWait, @Nullable String sqlState, int vendorCode) {
    }

    private ConcurrencyFailures() {
    }

    /** The concurrency failure that {@code failure} or one of its causes reports, if any. */
    public static Optional<Failure> classify(Throwable failure) {
        Optional<SQLException> sql = sqlCause(failure);
        if (sql.isPresent() && sql.get().getSQLState() != null) {
            Optional<Failure> bySql = bySqlState(sql.get());
            if (bySql.isPresent() || sql.get().getSQLState().startsWith(TRANSACTION_ROLLBACK_CLASS)) {
                return bySql;
            }
        }
        return byType(failure);
    }

    private static Optional<SQLException> sqlCause(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                return Optional.of(sql);
            }
        }
        return Optional.empty();
    }

    private static Optional<Failure> bySqlState(SQLException sql) {
        String state = sql.getSQLState();
        int code = sql.getErrorCode();
        if (code == MYSQL_DEADLOCK || DEADLOCK.equals(state)) {
            return Optional.of(new Failure("deadlock", true, state, code));
        }
        if (code == MYSQL_LOCK_WAIT_TIMEOUT || LOCK_NOT_AVAILABLE.equals(state)) {
            return Optional.of(new Failure("lock wait timeout", true, state, code));
        }
        if (code == MYSQL_SNAPSHOT_CONFLICT) {
            return Optional.of(new Failure("snapshot-isolation conflict", false, state, code));
        }
        if (SERIALIZATION_FAILURE.equals(state)) {
            return Optional.of(new Failure("serialization failure", false, state, code));
        }
        return Optional.empty();
    }

    private static Optional<Failure> byType(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof OptimisticLockingFailureException
                    || cause instanceof jakarta.persistence.OptimisticLockException
                    || cause instanceof StaleStateException) {
                return Optional.of(new Failure("optimistic lock", false, null, 0));
            }
            if (cause instanceof ConcurrencyFailureException
                    || cause instanceof jakarta.persistence.PessimisticLockException
                    || cause instanceof jakarta.persistence.LockTimeoutException) {
                return Optional.of(new Failure(cause.getClass().getSimpleName(), true, null, 0));
            }
        }
        return Optional.empty();
    }
}
