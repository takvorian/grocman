package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.delivery.domain.DeliverySettings;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import java.nio.file.Path;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * E3: the built web UI from {@code GROCMAN_WEB_DIR}, after every controller (resource handlers come last):
 * <ul>
 *   <li>{@code /assets/**}: Vite's content-hashed files, cached privately for a year as immutable; a missing one is
 *       404;</li>
 *   <li>every other path: the file of that name, else {@code index.html} for a route of the single-page application
 *       (history mode), never for {@link WebDelivery#EXCLUDED_PATTERNS} and never for a path that looks like a file
 *       ({@link WebUiResourceResolver}); always revalidated ({@code no-cache}), so a new image is seen at once;</li>
 *   <li>{@code /}: forwarded to {@code /index.html} (a resource handler ignores the empty path).</li>
 * </ul>
 * Content types come from the file extension; Spring's resource handling answers conditional requests
 * ({@code Last-Modified}) and byte ranges. Without a configured directory nothing is registered and every such path
 * is 404 through the normal error handling. Who may fetch these paths is decided in the security filter chain.
 */
@Component
public class WebUiResources implements WebMvcConfigurer {

    private static final Logger LOG = LoggerFactory.getLogger(WebUiResources.class);
    /**
     * Private: a response may carry a renewed session cookie (security.api.RememberedCookieRenewal) or the CSRF cookie,
     * which a shared cache must never hand to someone else.
     */
    static final CacheControl ASSET_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable();
    static final CacheControl REVALIDATED = CacheControl.noCache().cachePrivate();
    private static final String ALL_BELOW = "/**";
    private static final String ROOT = "/";
    private static final String DIRECTORY_SEPARATOR = "/";
    private static final String FORWARD = "forward:";

    private final DeliverySettings settings;

    public WebUiResources(DeliverySettings settings) {
        this.settings = settings;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String webDirectory = settings.webDirectory();
        if (!StringUtils.hasText(webDirectory)) {
            LOG.info("No web UI configured (GROCMAN_WEB_DIR): only the API is served");
            return;
        }
        String location = directoryLocation(webDirectory);
        registry.addResourceHandler(ROOT + WebDelivery.ASSETS_DIRECTORY + ALL_BELOW)
                .addResourceLocations(location + WebDelivery.ASSETS_DIRECTORY + DIRECTORY_SEPARATOR)
                .setCacheControl(ASSET_CACHE)
                .resourceChain(false);
        // No caching resolver: the fallback answers any route, a cache keyed by path would grow without bound.
        registry.addResourceHandler(ALL_BELOW)
                .addResourceLocations(location)
                .setCacheControl(REVALIDATED)
                .resourceChain(false)
                .addResolver(new WebUiResourceResolver());
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        if (StringUtils.hasText(settings.webDirectory())) {
            registry.addViewController(ROOT).setViewName(FORWARD + ROOT + WebDelivery.INDEX_FILE);
        }
    }

    /** {@code file:} URL of the directory, ending with a slash as resource locations must. */
    static String directoryLocation(String directory) {
        String location = Path.of(directory).toAbsolutePath().normalize().toUri().toString();
        return location.endsWith(DIRECTORY_SEPARATOR) ? location : location + DIRECTORY_SEPARATOR;
    }
}
