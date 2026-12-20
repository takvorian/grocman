package de.tiktak.grocman.delivery.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.DirectoryLinks;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.util.StringUtils;

/** E3 (review 3): the configured web directory is checked at start; links never publish anything outside it. */
@ExtendWith(OutputCaptureExtension.class)
class WebUiDirectoryTest {

    private static final String SWITCHED_OFF = "Web UI switched off: " + WebUiDirectory.SETTING;

    @TempDir
    private Path temp;

    private Path web;
    private Path outside;

    @BeforeEach
    void files() throws Exception {
        web = Files.createDirectory(temp.resolve("web"));
        Files.writeString(web.resolve(WebDelivery.INDEX_FILE), "<html></html>");
        Files.createDirectory(web.resolve("assets"));
        Files.writeString(web.resolve("assets/app.js"), "app");
        outside = Files.createDirectory(temp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "secret");
    }

    @Test // E3: a directory with index.html is used by its real path
    void directoryWithIndexPage_isUsed(CapturedOutput output) throws Exception {
        assertThat(directory(web.toString()).realPath()).contains(web.toRealPath());
        assertThat(output).doesNotContain(SWITCHED_OFF);
    }

    @Test // E3: a blank setting is a backend without web UI: no warning
    void blankSetting_switchesTheWebUiOffSilently(CapturedOutput output) {
        assertThat(directory(null).realPath()).isEmpty();
        assertThat(directory(" ").realPath()).isEmpty();
        assertThat(output).doesNotContain("WARN");
    }

    @Test // E3 (review 3): a missing directory is not started silently
    void missingDirectory_switchesTheWebUiOffWithAWarning(CapturedOutput output) {
        assertSwitchedOff(temp.resolve("missing").toString(), "it does not exist", output);
    }

    @Test // E3 (review 3): a file is no web directory
    void file_switchesTheWebUiOffWithAWarning(CapturedOutput output) {
        assertSwitchedOff(web.resolve(WebDelivery.INDEX_FILE).toString(), "it is not a directory", output);
    }

    @Test // E3 (review 3): a directory without index.html is not the web UI
    void directoryWithoutIndexPage_switchesTheWebUiOffWithAWarning(CapturedOutput output) {
        assertSwitchedOff(outside.toString(), "it has no index.html", output);
    }

    @Test // E3 (review 3): the root of a file system would make every file public
    void fileSystemRoot_switchesTheWebUiOffWithAWarning(CapturedOutput output) {
        assertSwitchedOff(temp.getRoot().toString(), "it is the root of a file system", output);
    }

    @Test // E3 (review 3): a path the file system cannot express
    void invalidPath_switchesTheWebUiOffWithAWarning(CapturedOutput output) {
        assertSwitchedOff("web\u0000", "it does not exist", output);
    }

    @Test // E3: a web directory that is itself a link counts by its target
    void linkedDirectory_isUsedByItsRealPath() throws Exception {
        Path link = temp.resolve("current");
        DirectoryLinks.create(link, web);

        WebUiDirectory directory = directory(link.toString());

        assertThat(directory.realPath()).contains(web.toRealPath());
        assertThat(directory.contains(link.resolve("assets/app.js"))).isTrue();
    }

    @Test // E3 (review 3): only files whose real path lies inside the directory
    void contains_onlyFilesWhoseRealPathIsInside() throws Exception {
        DirectoryLinks.create(web.resolve("escape"), outside);
        WebUiDirectory directory = directory(web.toString());

        assertThat(directory.contains(web.resolve("assets/app.js"))).isTrue();
        assertThat(directory.contains(web.resolve("escape/secret.txt"))).isFalse();
        assertThat(directory.contains(outside.resolve("secret.txt"))).isFalse();
        assertThat(directory.contains(web.resolve("assets/../../outside/secret.txt"))).isFalse();
        assertThat(directory.contains(web.resolve("missing.js"))).isFalse();
        assertThat(directory(null).contains(web.resolve("assets/app.js"))).isFalse();
    }

    private void assertSwitchedOff(String configured, String reason, CapturedOutput output) {
        assertThat(directory(configured).realPath()).as(configured).isEmpty();
        assertThat(output).contains(SWITCHED_OFF).contains(reason);
        assertThat(StringUtils.countOccurrencesOf(output.toString(), SWITCHED_OFF)).as("one warning").isOne();
    }

    private static WebUiDirectory directory(String configured) {
        return new WebUiDirectory(new DeliverySettings(configured, null));
    }
}
