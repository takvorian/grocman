package de.tiktak.grocman.files.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;

/** E6 (review F1): only a MariaDB URL gets the binary protocol for statement parameters. */
class MariaDbBinaryUploadsTest {

    private final MariaDbBinaryUploads postProcessor = new MariaDbBinaryUploads();

    @Test
    void mariaDbUrl_getsServerPreparedStatements() {
        assertThat(urlAfter("jdbc:mariadb://db:3306/grocman"))
                .isEqualTo("jdbc:mariadb://db:3306/grocman?useServerPrepStmts=true");
        assertThat(urlAfter("jdbc:mariadb://db:3306/grocman?sslMode=verify-full"))
                .isEqualTo("jdbc:mariadb://db:3306/grocman?sslMode=verify-full&useServerPrepStmts=true");
    }

    @Test
    void otherUrlsAndAnExplicitOption_stayAsTheyAre() {
        for (String url : new String[] {"jdbc:h2:mem:x", "jdbc:postgresql://db/grocman",
                "jdbc:mariadb://db/grocman?useServerPrepStmts=false"}) {
            assertThat(urlAfter(url)).isEqualTo(url);
        }
        DataSourceProperties withoutUrl = new DataSourceProperties();
        postProcessor.postProcessAfterInitialization(withoutUrl, "dataSourceProperties");
        assertThat(withoutUrl.getUrl()).isNull();
        Object other = new Object();
        assertThat(postProcessor.postProcessAfterInitialization(other, "other")).isSameAs(other);
    }

    private String urlAfter(String url) {
        DataSourceProperties properties = new DataSourceProperties();
        properties.setUrl(url);
        assertThat(postProcessor.postProcessAfterInitialization(properties, "dataSourceProperties"))
                .isSameAs(properties);
        return properties.getUrl();
    }
}
