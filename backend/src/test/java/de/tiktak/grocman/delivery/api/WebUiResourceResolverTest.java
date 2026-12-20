package de.tiktak.grocman.delivery.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.delivery.domain.DeliverySettings;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.delivery.domain.WebUiDirectory;
import de.tiktak.grocman.testsupport.DirectoryLinks;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileUrlResource;
import org.springframework.core.io.Resource;

/** E3: which file the web UI answers a path with; links pointing out of the directory are 404 (review 3). */
class WebUiResourceResolverTest {

    private static final String INDEX = "<html>index</html>";

    @TempDir
    private Path temp;

    private Path web;
    private WebUiDirectory directory;
    private Resource location;

    @BeforeEach
    void files() throws Exception {
        web = Files.createDirectory(temp.resolve("web"));
        Files.writeString(web.resolve(WebDelivery.INDEX_FILE), INDEX);
        Files.createDirectory(web.resolve("assets"));
        Files.writeString(web.resolve("assets/app.js"), "app");
        Path outside = Files.createDirectory(temp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "secret");
        Files.createDirectory(outside.resolve("route"));
        DirectoryLinks.create(web.resolve("escape"), outside);
        directory = new WebUiDirectory(new DeliverySettings(web.toString(), null));
        location = locationOf(web);
    }

    @Test // E3: a file, and the index page for a route of the application
    void filesAndRoutes() throws Exception {
        WebUiResourceResolver resolver = new WebUiResourceResolver(directory, true);

        assertThat(content(resolver.getResource("assets/app.js", location))).isEqualTo("app");
        assertThat(content(resolver.getResource("settings/users/5", location))).isEqualTo(INDEX);
        assertThat(resolver.getResource("missing.js", location)).isNull();
        assertThat(resolver.getResource("api/v1/me", location)).isNull();
        assertThat(resolver.getResource("API/v1/me", location)).isNull();
    }

    @Test // E3 (recheck 1): decisions are taken on the path decoded once; undecodable or doubly encoded is not found
    void encodedPaths_areDecidedOnTheDecodedPath() throws Exception {
        WebUiResourceResolver resolver = new WebUiResourceResolver(directory, true);

        for (String path : List.of("%41PI/v1/me", "%41ctuator/health", "%44ownload/grocman.apk", "a%70i/v1/me",
                "%zz", "settings/%2541PI", "%E0%A4%A")) {
            assertThat(resolver.getResource(path, location)).as(path).isNull();
        }
        assertThat(content(resolver.getResource("assets/%61pp.js", location))).isEqualTo("app");
        assertThat(content(resolver.getResource("settings/%75sers", location))).isEqualTo(INDEX);
        assertThat(resolver.getResource("missing%2Ejs", location)).isNull();
    }

    @Test // E3 (review 3): a file reached through a link that points out of the directory is never delivered
    void linkPointingOut_isNotFound() throws Exception {
        WebUiResourceResolver resolver = new WebUiResourceResolver(directory, true);

        assertThat(resolver.getResource("escape/secret.txt", location)).isNull();
        // A directory is no file: the path is a route of the application.
        assertThat(content(resolver.getResource("escape/route", location))).isEqualTo(INDEX);
    }

    @Test // E3: the assets directory answers only its own files: no fallback, no excluded names
    void assets_haveNoFallback() throws Exception {
        WebUiResourceResolver resolver = new WebUiResourceResolver(directory, false);
        Resource assets = locationOf(web.resolve("assets"));
        Files.writeString(web.resolve("assets/api.js"), "named like the API");

        assertThat(content(resolver.getResource("app.js", assets))).isEqualTo("app");
        assertThat(content(resolver.getResource("api.js", assets))).isEqualTo("named like the API");
        assertThat(resolver.getResource("no-extension", assets)).isNull();
    }

    @Test // E3: a route after the index page has disappeared is 404, not an error
    void routeWithoutIndexPage_isNotFound() throws Exception {
        WebUiResourceResolver resolver = new WebUiResourceResolver(directory, true);
        Files.delete(web.resolve(WebDelivery.INDEX_FILE));

        assertThat(resolver.getResource("settings", location)).isNull();
    }

    /** The location as the resource handler registry makes it from {@link WebUiResources#directoryLocation}. */
    private static Resource locationOf(Path directory) throws Exception {
        return new FileUrlResource(URI.create(WebUiResources.directoryLocation(directory.toRealPath())).toURL());
    }

    private static String content(Resource resource) throws Exception {
        assertThat(resource).isNotNull();
        return resource.getContentAsString(StandardCharsets.UTF_8);
    }
}
