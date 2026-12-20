package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.delivery.domain.WebDelivery;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * E3: history-mode fallback of the single-page application. A path is answered with its file; a path without file
 * that is a route of the application gets {@code index.html}, so that a deep link or a reload works. Never for the
 * excluded paths ({@link WebDelivery#isExcluded}) and never for a path that looks like a file
 * ({@link WebDelivery#looksLikeFile}): both stay 404. {@link PathResourceResolver} keeps every file inside the
 * directory.
 */
class WebUiResourceResolver extends PathResourceResolver {

    private static final String ROOT = "/";

    @Override
    protected @Nullable Resource getResource(String resourcePath, Resource location) throws IOException {
        if (WebDelivery.isExcluded(ROOT + resourcePath)) {
            return null;
        }
        Resource resource = super.getResource(resourcePath, location);
        if (resource != null || WebDelivery.looksLikeFile(resourcePath)) {
            return resource;
        }
        return super.getResource(WebDelivery.INDEX_FILE, location);
    }
}
