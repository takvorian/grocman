package de.tiktak.grocman.testsupport;

import java.util.Map;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Points the data source at the test database selected by {@value #DATABASE_PROPERTY} (Q-QA-4). Each container is
 * started once per JVM on first use and shared by all contexts; Testcontainers removes it when the JVM ends.
 */
public class TestDatabaseInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final String DATABASE_PROPERTY = "grocman.test.database";
    private static final String H2_URL = "jdbc:h2:mem:grocman-test;DB_CLOSE_DELAY=-1";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String database = System.getProperty(DATABASE_PROPERTY, "h2");
        Map<String, Object> properties = switch (database) {
            case "h2" -> dataSource(H2_URL, "sa", "");
            case "mariadb" -> dataSource(MariaDb.CONTAINER);
            case "postgres" -> dataSource(Postgres.CONTAINER);
            default -> throw new IllegalArgumentException("Unknown test database: " + database);
        };
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("testDatabase", properties));
    }

    private static Map<String, Object> dataSource(JdbcDatabaseContainer<?> container) {
        return dataSource(container.getJdbcUrl(), container.getUsername(), container.getPassword());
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
