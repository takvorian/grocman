package de.tiktak.grocman.delivery.api;

import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.delivery.domain.WebUiDirectory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.CacheControl;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

/**
 * E3: the built web UI from {@code GROCMAN_WEB_DIR} ({@link WebUiDirectory}), after every controller (resource
 * handlers come last):
 * <ul>
 *   <li>{@code /assets/**}: Vite's content-hashed files, cached privately for a year as immutable; a missing one is
 *       404;</li>
 *   <li>every other path: the file of that name, else {@code index.html} for a route of the single-page application
 *       (history mode), never for {@link WebDelivery#EXCLUDED_PATTERNS} and never for a path that looks like a file
 *       ({@link WebUiResourceResolver}); always revalidated ({@code no-cache}), so a new image is seen at once;</li>
 *   <li>{@code /}: {@code index.html} through the same handler, without a forward, so that it has the same headers
 *       as every other page ({@link RootIsIndexPage}).</li>
 * </ul>
 * Content types come from the file extension; Spring's resource handling answers conditional requests
 * ({@code Last-Modified}) and byte ranges. Without a usable directory nothing is registered and every such path is 404
 * through the normal error handling. Who may fetch these paths is decided in the security filter chain.
 */
@Component
public class WebUiResources implements WebMvcConfigurer {

    /**
     * Private: a response may carry a renewed session cookie (security.api.RememberedCookieRenewal) or the CSRF cookie,
     * which a shared cache must never hand to someone else.
     */
    static final CacheControl ASSET_CACHE = CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable();
    static final CacheControl REVALIDATED = CacheControl.noCache().cachePrivate();
    private static final String ALL_BELOW = "/**";
    private static final String ROOT = "/";
    private static final String DIRECTORY_SEPARATOR = "/";

    private final WebUiDirectory directory;

    public WebUiResources(WebUiDirectory directory) {
        this.directory = directory;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Optional<Path> realPath = directory.realPath();
        if (realPath.isEmpty()) {
            return;
        }
        String location = directoryLocation(realPath.get());
        registry.addResourceHandler(ROOT + WebDelivery.ASSETS_DIRECTORY + ALL_BELOW)
                .addResourceLocations(location + WebDelivery.ASSETS_DIRECTORY + DIRECTORY_SEPARATOR)
                .setCacheControl(ASSET_CACHE)
                .resourceChain(false)
                .addResolver(new WebUiResourceResolver(directory, false));
        // No caching resolver: the fallback answers any route, a cache keyed by path would grow without bound.
        registry.addResourceHandler(ALL_BELOW)
                .addResourceLocations(location)
                .setCacheControl(REVALIDATED)
                .resourceChain(false)
                .addResolver(new WebUiResourceResolver(directory, true));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (directory.realPath().isPresent()) {
            registry.addInterceptor(new RootIsIndexPage()).addPathPatterns(ROOT);
        }
    }

    /** {@code file:} URL of the directory, ending with a slash as resource locations must. */
    static String directoryLocation(Path directory) {
        String location = directory.toUri().toString();
        return location.endsWith(DIRECTORY_SEPARATOR) ? location : location + DIRECTORY_SEPARATOR;
    }

    /**
     * E3: {@code /} is the index page. A resource handler refuses an empty path within its mapping, so the root is
     * handed to it as {@code index.html}; unlike a forward, the response then passes the filter chain once, with
     * every header (also for {@code HEAD} and 304).
     */
    static final class RootIsIndexPage implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (handler instanceof ResourceHttpRequestHandler) {
                request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, WebDelivery.INDEX_FILE);
            }
            return true;
        }
    }
}
