package de.tiktak.grocman.delivery.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** E3: the configured directory becomes a resource location. */
class WebUiResourcesTest {

    @TempDir
    private Path directory;

    @Test // E3: existing and not (yet) existing directories both end with a slash, as resource locations must
    void directoryLocation_isAFileUrlEndingWithASlash() {
        assertThat(WebUiResources.directoryLocation(directory.toString()))
                .startsWith("file:").endsWith("/").isEqualTo(directory.toUri().toString());
        assertThat(WebUiResources.directoryLocation(directory.resolve("missing").toString()))
                .startsWith("file:").endsWith("/missing/");
    }
}
