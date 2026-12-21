package de.tiktak.grocman.delivery.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** W01.1, E3: the APK is found only when the configured file exists. */
class AppPackageServiceTest {

    @TempDir
    private Path directory;

    @Test // E3: an existing file is the APK
    void existingFile_isFound() throws IOException {
        Path apk = Files.writeString(directory.resolve("grocman.apk"), "apk");

        assertThat(service(apk.toString()).find()).hasValue(apk);
    }

    @Test // E3: an image built without APK, or a backend without configuration, has none
    void missingOrUnconfiguredFile_isNone() {
        assertThat(service(null).find()).isEmpty();
        assertThat(service(" ").find()).isEmpty();
        assertThat(service(directory.resolve("missing.apk").toString()).find()).isEmpty();
        assertThat(service(directory.toString()).find()).isEmpty();
    }

    private static AppPackageService service(String apkFile) {
        return new AppPackageService(new DeliverySettings(null, apkFile));
    }
}
