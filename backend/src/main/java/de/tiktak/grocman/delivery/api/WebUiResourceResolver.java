package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.delivery.domain.WebUiDirectory;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * E3: files of the web UI and the history-mode fallback of the single-page application. A path is answered with its
 * file; with the fallback, a path without file that is a route of the application gets {@code index.html}, so that a
 * deep link or a reload works. Never for the excluded paths ({@link WebDelivery#isExcluded}) and never for a path that
 * looks like a file ({@link WebDelivery#looksLikeFile}): both stay 404. {@link PathResourceResolver} keeps every path
 * inside the directory; in addition a file is delivered only when its real path lies inside the real directory
 * ({@link WebUiDirectory#contains}): a link that points elsewhere is 404.
 */
class WebUiResourceResolver extends PathResourceResolver {

    private static final String ROOT = "/";

    private final WebUiDirectory directory;
    private final boolean everyPath;

    /**
     * @param everyPath {@code true} for the handler of every path (excluded paths, fallback to {@code index.html}),
     *     {@code false} for the assets directory (only its files)
     */
    WebUiResourceResolver(WebUiDirectory directory, boolean everyPath) {
        this.directory = directory;
        this.everyPath = everyPath;
    }

    @Override
    protected @Nullable Resource getResource(String resourcePath, Resource location) throws IOException {
        if (everyPath && WebDelivery.isExcluded(ROOT + resourcePath)) {
            return null;
        }
        Resource resource = super.getResource(resourcePath, location);
        if (resource != null) {
            return insideTheDirectory(resource);
        }
        if (!everyPath || WebDelivery.looksLikeFile(resourcePath)) {
            return null;
        }
        Resource index = super.getResource(WebDelivery.INDEX_FILE, location);
        return index == null ? null : insideTheDirectory(index);
    }

    private @Nullable Resource insideTheDirectory(Resource resource) throws IOException {
        return directory.contains(resource.getFile().toPath()) ? resource : null;
    }
}
