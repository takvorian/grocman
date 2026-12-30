package de.tiktak.grocman.testsupport;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Points the data source at the test database selected by {@value #DATABASE_PROPERTY} (Q-QA-4). Each container is
 * started once per JVM on first use and shared by all contexts; Testcontainers removes it when the JVM ends.
 *
 * <p>Subclasses name a database of their own in the same container (see {@link OwnDatabaseIntegrationTest}): it is
 * created on first use, and its first start creates the bootstrap administrator there as well.
 */
public class TestDatabaseInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final String DATABASE_PROPERTY = "grocman.test.database";
    private static final String SHARED_DATABASE = "grocman-test";

    private final @Nullable String ownDatabase;

    public TestDatabaseInitializer() {
        this(null);
    }

    /** @param ownDatabase name of a database of its own (lower case letters and underscores), {@code null} for the shared one */
    protected TestDatabaseInitializer(@Nullable String ownDatabase) {
        this.ownDatabase = ownDatabase;
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String database = System.getProperty(DATABASE_PROPERTY, "h2");
        Map<String, Object> properties = switch (database) {
            case "h2" -> dataSource("jdbc:h2:mem:" + (ownDatabase == null ? SHARED_DATABASE : ownDatabase)
                    + ";DB_CLOSE_DELAY=-1", "sa", "");
            case "mariadb" -> dataSource(MariaDb.CONTAINER, ownDatabase == null ? null
                    : new String[] {"mariadb", "-uroot", "-p" + MariaDb.CONTAINER.getPassword(), "-e",
                        "CREATE DATABASE IF NOT EXISTS " + ownDatabase + "; GRANT ALL ON " + ownDatabase + ".* TO '"
                                + MariaDb.CONTAINER.getUsername() + "'@'%';"});
            case "postgres" -> dataSource(Postgres.CONTAINER, ownDatabase == null ? null
                    : new String[] {"sh", "-c", "psql -U " + Postgres.CONTAINER.getUsername() + " -d "
                        + Postgres.CONTAINER.getDatabaseName() + " -tAc \"SELECT 1 FROM pg_database WHERE datname = '"
                        + ownDatabase + "'\" | grep -q 1 || createdb -U " + Postgres.CONTAINER.getUsername() + " "
                        + ownDatabase});
            default -> throw new IllegalArgumentException("Unknown test database: " + database);
        };
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("testDatabase", properties));
    }

    /**
     * A connection that may see the locks of every session, also of those in a database of its own: H2 shows only the
     * sessions of one database, so there it is that of {@code observed}. The caller closes it. On
     * MariaDB this takes a right that the application's user does not have: root has the same password.
     */
    static Connection observe(Connection observed) throws SQLException {
        return switch (System.getProperty(DATABASE_PROPERTY, "h2")) {
            case "mariadb" -> DriverManager.getConnection(MariaDb.CONTAINER.getJdbcUrl(), "root",
                    MariaDb.CONTAINER.getPassword());
            case "postgres" -> DriverManager.getConnection(Postgres.CONTAINER.getJdbcUrl(),
                    Postgres.CONTAINER.getUsername(), Postgres.CONTAINER.getPassword());
            default -> DriverManager.getConnection(observed.getMetaData().getURL(), "sa", "");
        };
    }

    /** The container's database, or the own database after creating it with {@code createCommand}. */
    private Map<String, Object> dataSource(JdbcDatabaseContainer<?> container, String @Nullable [] createCommand) {
        String url = container.getJdbcUrl();
        if (createCommand != null) {
            createOwnDatabase(container, createCommand);
            url = url.replaceFirst("/" + container.getDatabaseName() + "(?=$|\\?)", "/" + ownDatabase);
        }
        return dataSource(url, container.getUsername(), container.getPassword());
    }

    private static synchronized void createOwnDatabase(JdbcDatabaseContainer<?> container, String[] command) {
        try {
            var result = container.execInContainer(command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("Cannot create the test database: " + result.getStderr());
            }
        } catch (java.io.IOException failed) {
            throw new java.io.UncheckedIOException(failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static Map<String, Object> dataSource(String url, String user, String password) {
        return Map.of("spring.datasource.url", url, "spring.datasource.username", user,
                "spring.datasource.password", password);
    }

    private static <T extends JdbcDatabaseContainer<?>> T started(T container) {
        container.start();
        return container;
    }

    /** Holder idiom: the container starts only when the MariaDB variant runs. */
    private static final class MariaDb {
        static final MariaDBContainer CONTAINER = started(new MariaDBContainer("mariadb:12.3"));
    }

    private static final class Postgres {
        static final PostgreSQLContainer CONTAINER = started(new PostgreSQLContainer("postgres:18"));
    }
}
