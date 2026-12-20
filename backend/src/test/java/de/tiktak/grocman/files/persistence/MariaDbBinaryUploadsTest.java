package de.tiktak.grocman.files.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;

/** E6 (review F1): only a MariaDB URL gets the binary protocol for statement parameters. */
@ExtendWith(OutputCaptureExtension.class)
class MariaDbBinaryUploadsTest {

    /** Start of the warning, which names the option but never the URL. */
    private static final String WARNING = "switches useServerPrepStmts off";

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

    @ParameterizedTest // E6: every spelling the driver reads as false is kept and warned about, without the URL
    @ValueSource(strings = {"useServerPrepStmts=false", "useServerPrepStmts=FALSE", "useServerPrepStmts=False",
        "useServerPrepStmts=0", "USESERVERPREPSTMTS=false"})
    void optionSwitchedOff_isKeptAndWarnedAboutWithoutTheUrl(String option, CapturedOutput output) {
        String url = "jdbc:mariadb://db/grocman?user=operator&password=example-password&sslMode=trust&" + option;

        assertThat(urlAfter(url)).isEqualTo(url);

        assertThat(output.getAll()).containsOnlyOnce(WARNING).doesNotContain("example-password", "db/grocman");
    }

    @ParameterizedTest // E6: spellings the driver reads as true, or cannot read, are kept without a warning
    @ValueSource(strings = {"useServerPrepStmts=true", "useServerPrepStmts=1", "useServerPrepStmts",
        "useserverprepstmts=TRUE", "useServerPrepStmts=yes"})
    void optionNotSwitchedOff_isKeptWithoutWarning(String option, CapturedOutput output) {
        String url = "jdbc:mariadb://db/grocman?" + option;

        assertThat(urlAfter(url)).isEqualTo(url);

        assertThat(output.getAll()).doesNotContain(WARNING);
    }

    @Test // E6: an option whose name only ends with the same text is another option: the real one is appended
    void similarOptionName_doesNotCount(CapturedOutput output) {
        assertThat(urlAfter("jdbc:mariadb://db/grocman?xuseServerPrepStmts=false"))
                .isEqualTo("jdbc:mariadb://db/grocman?xuseServerPrepStmts=false&useServerPrepStmts=true");
        assertThat(urlAfter("jdbc:postgresql://db/g?useServerPrepStmts=false"))
                .isEqualTo("jdbc:postgresql://db/g?useServerPrepStmts=false");

        assertThat(output.getAll()).doesNotContain(WARNING);
    }

    @Test // E6: a URL whose parsing fails with a runtime exception is left to the driver: no warning, nothing logged
    void urlTheParserCannotRead_isLeftToTheDriver(CapturedOutput output) {
        String url = "jdbc:mariadb://[bad/db?x";

        assertThat(urlAfter(url)).isEqualTo(url);

        assertThat(output.getAll()).doesNotContain(WARNING, "[bad");
    }

    private String urlAfter(String url) {
        DataSourceProperties properties = new DataSourceProperties();
        properties.setUrl(url);
        assertThat(postProcessor.postProcessAfterInitialization(properties, "dataSourceProperties"))
                .isSameAs(properties);
        return properties.getUrl();
    }
}
