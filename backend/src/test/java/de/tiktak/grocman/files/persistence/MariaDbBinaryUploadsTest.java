package de.tiktak.grocman.files.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;

/** E6 (review F1): only a MariaDB URL gets the binary protocol for statement parameters. */
@ExtendWith(OutputCaptureExtension.class)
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

    @Test // E6: an operator who switches the option off is warned once, without the URL (it may hold credentials)
    void explicitlyDisabledOption_isWarnedAboutWithoutTheUrl(CapturedOutput output) {
        String url = "jdbc:mariadb://operator:example-password@db/grocman?sslMode=trust&useServerPrepStmts=false";

        assertThat(urlAfter(url)).isEqualTo(url);

        assertThat(output.getAll()).containsOnlyOnce("useServerPrepStmts=false")
                .doesNotContain("example-password", "db/grocman");
    }

    @Test // E6: no warning for the default, an enabled option, other options or other databases
    void otherUrls_areNotWarnedAbout(CapturedOutput output) {
        for (String url : new String[] {"jdbc:mariadb://db/grocman",
                "jdbc:mariadb://db/grocman?useServerPrepStmts=true",
                "jdbc:mariadb://db/grocman?xuseServerPrepStmts=false",
                "jdbc:postgresql://db/g?useServerPrepStmts=false"}) {
            urlAfter(url);
        }

        assertThat(output.getAll()).doesNotContain("useServerPrepStmts=false");
    }

    private String urlAfter(String url) {
        DataSourceProperties properties = new DataSourceProperties();
        properties.setUrl(url);
        assertThat(postProcessor.postProcessAfterInitialization(properties, "dataSourceProperties"))
                .isSameAs(properties);
        return properties.getUrl();
    }
}
