package de.tiktak.grocman.files.persistence;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;
import org.mariadb.jdbc.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;

/**
 * Lets MariaDB Connector/J send statement parameters in the binary protocol ({@code useServerPrepStmts=true}) for a
 * {@code jdbc:mariadb:} URL, so the operator's URL needs no option (E6, review F1). The option is added to the bound
 * {@code spring.datasource.url} before the connection pool is built; a URL that already names the option keeps it.
 *
 * <p>With the default client-side prepared statements the driver inlines a {@code byte[]} into the SQL text and escapes
 * {@code NUL ' " \} as two bytes each: a file of 10 MiB made of such bytes becomes a packet of up to 20 MiB, beyond the
 * server's default {@code max_allowed_packet} of 16 MiB, and the upload fails. In the binary protocol the content is
 * sent as it is (10 MiB plus a few bytes). Other databases are left alone; H2 refuses unknown connection settings.
 * Only {@code jdbc:mariadb:} URLs are looked at: a {@code jdbc:mysql:} URL (which the MariaDB driver may also accept)
 * is neither changed nor judged.
 * An operator's URL that switches the option off explicitly is kept, with one WARN at start (without the URL, which
 * may carry credentials).
 */
public class MariaDbBinaryUploads implements BeanPostProcessor {

    static final String MARIADB_URL_PREFIX = "jdbc:mariadb:";
    static final String SERVER_PREPARED_STATEMENTS = "useServerPrepStmts";
    private static final String ENABLED = SERVER_PREPARED_STATEMENTS + "=true";
    private static final char FIRST_OPTION = '?';
    private static final char NEXT_OPTION = '&';
    private static final char VALUE_SEPARATOR = '=';
    private static final Logger LOG = LoggerFactory.getLogger(MariaDbBinaryUploads.class);

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof DataSourceProperties properties && properties.getUrl() != null) {
            properties.setUrl(withBinaryParameters(properties.getUrl()));
            if (disablesBinaryParameters(properties.getUrl())) {
                LOG.warn("The MariaDB JDBC URL switches {} off: uploads of files with many NUL, quote or backslash "
                        + "bytes can exceed the server's max_allowed_packet and fail", SERVER_PREPARED_STATEMENTS);
            }
        }
        return bean;
    }

    /**
     * Appends the option to a MariaDB URL that does not name it; the driver matches option names in any case. A URL
     * the driver's parser cannot read stays untouched.
     */
    static String withBinaryParameters(String url) {
        if (!url.startsWith(MARIADB_URL_PREFIX) || namesTheOption(url) || parsed(url).isEmpty()) {
            return url;
        }
        return url + (url.indexOf(FIRST_OPTION) < 0 ? FIRST_OPTION : NEXT_OPTION) + ENABLED;
    }

    /**
     * A MariaDB URL with which the driver uses client-side prepared statements, judged by the driver's own parser
     * ({@code false}, {@code FALSE}, {@code 0}, …). A URL the parser cannot read is not judged: no warning, and the
     * driver reports it when connecting.
     */
    static boolean disablesBinaryParameters(String url) {
        return url.startsWith(MARIADB_URL_PREFIX)
                && parsed(url).map(configuration -> !configuration.useServerPrepStmts()).orElse(false);
    }

    /** The driver's reading of the URL; empty when it fails, whatever it throws (malformed URLs throw anything). */
    private static Optional<Configuration> parsed(String url) {
        try {
            return Optional.of(Configuration.parse(url));
        } catch (SQLException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static boolean namesTheOption(String url) {
        int options = url.indexOf(FIRST_OPTION);
        return options >= 0 && Arrays.stream(url.substring(options + 1).split(String.valueOf(NEXT_OPTION)))
                .map(option -> option.indexOf(VALUE_SEPARATOR) < 0 ? option
                        : option.substring(0, option.indexOf(VALUE_SEPARATOR)))
                .anyMatch(SERVER_PREPARED_STATEMENTS::equalsIgnoreCase);
    }
}
