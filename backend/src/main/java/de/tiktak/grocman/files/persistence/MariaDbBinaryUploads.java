package de.tiktak.grocman.files.persistence;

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
 */
public class MariaDbBinaryUploads implements BeanPostProcessor {

    static final String MARIADB_URL_PREFIX = "jdbc:mariadb:";
    static final String SERVER_PREPARED_STATEMENTS = "useServerPrepStmts";
    private static final String ENABLED = SERVER_PREPARED_STATEMENTS + "=true";
    private static final char FIRST_OPTION = '?';
    private static final char NEXT_OPTION = '&';

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof DataSourceProperties properties && properties.getUrl() != null) {
            properties.setUrl(withBinaryParameters(properties.getUrl()));
        }
        return bean;
    }

    static String withBinaryParameters(String url) {
        if (!url.startsWith(MARIADB_URL_PREFIX) || url.contains(SERVER_PREPARED_STATEMENTS + "=")) {
            return url;
        }
        return url + (url.indexOf(FIRST_OPTION) < 0 ? FIRST_OPTION : NEXT_OPTION) + ENABLED;
    }
}
