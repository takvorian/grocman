package de.tiktak.grocman.testsupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Asks the database whether a transaction makes another one wait, so that a race goes on when the other transaction
 * has reached the lock and not after a guessed time. Reads the lock tables of the database system on a connection of
 * its own ({@link TestDatabaseInitializer#observe}). Only tests may do this: main code has no native SQL.
 */
final class LockWaits implements AutoCloseable {

    /** What to ask, by the product name of the driver. */
    private enum Dialect {
        /**
         * H2 names the blocker of a row lock, but not of a duplicate key that is not yet committed: it repeats that
         * statement until the other transaction ends or the lock timeout is over. See {@link #isRepeating}.
         */
        H2("select session_id()",
                "select count(*) from information_schema.sessions where blocker_id = ?",
                "select session_id || ' ' || executing_statement_start || ' ' || executing_statement "
                        + "from information_schema.sessions where session_id <> ? "
                        + "and regexp_like(executing_statement, '^\\s*(insert|update|delete|merge)\\s', 'i')"),
        MARIADB("select connection_id()",
                "select count(*) from information_schema.innodb_lock_waits w join information_schema.innodb_trx t "
                        + "on t.trx_id = w.blocking_trx_id where t.trx_mysql_thread_id = ?", null),
        POSTGRESQL("select pg_backend_pid()",
                "select count(*) from pg_locks where not granted and ? = any(pg_blocking_pids(pid))", null);

        private final String ownSession;
        private final String waitingFor;
        private final String runningWrites;

        Dialect(String ownSession, String waitingFor, String runningWrites) {
            this.ownSession = ownSession;
            this.waitingFor = waitingFor;
            this.runningWrites = runningWrites;
        }

        static Dialect of(Connection connection) throws SQLException {
            return valueOf(connection.getMetaData().getDatabaseProductName().toUpperCase(Locale.ROOT));
        }
    }

    private final Dialect dialect;
    private final int blocker;
    private final Connection observer;
    private Set<String> runningBefore = Set.of();

    /** @param blocker the connection of the transaction that others may have to wait for */
    LockWaits(Connection blocker) throws SQLException {
        dialect = Dialect.of(blocker);
        try (Statement statement = blocker.createStatement();
                ResultSet session = statement.executeQuery(dialect.ownSession)) {
            session.next();
            this.blocker = session.getInt(1);
        }
        observer = TestDatabaseInitializer.observe(blocker);
    }

    /** Whether a transaction waits for a lock that the blocker holds; asked again and again with a pause between. */
    boolean exist() throws SQLException {
        try (PreparedStatement query = observer.prepareStatement(dialect.waitingFor)) {
            query.setInt(1, blocker);
            try (ResultSet count = query.executeQuery()) {
                count.next();
                return count.getInt(1) > 0 || isRepeating();
            }
        }
    }

    /** Whether one and the same execution of a write was already running when this was asked before. */
    private boolean isRepeating() throws SQLException {
        if (dialect.runningWrites == null) {
            return false;
        }
        Set<String> running = new HashSet<>();
        try (PreparedStatement query = observer.prepareStatement(dialect.runningWrites)) {
            query.setInt(1, blocker);
            try (ResultSet writes = query.executeQuery()) {
                while (writes.next()) {
                    running.add(writes.getString(1));
                }
            }
        }
        boolean repeating = running.stream().anyMatch(runningBefore::contains);
        runningBefore = running;
        return repeating;
    }

    @Override
    public void close() throws SQLException {
        observer.close();
    }
}
