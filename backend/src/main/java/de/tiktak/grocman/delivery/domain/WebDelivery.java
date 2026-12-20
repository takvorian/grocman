package de.tiktak.grocman.delivery.domain;

import java.util.List;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Paths and response policy of what the backend delivers besides the API (E3, Q-SEC-1): the web UI at {@code /} with
 * the history-mode fallback of the single-page application, and the app's APK. The security filter chain and the
 * resource handlers read their rules from here, so that both agree.
 */
public final class WebDelivery {

    /** W01.1, Q-SEC-1: the APK download, public; the sign-in page links it. */
    public static final String APP_DOWNLOAD_PATH = "/download/grocman.apk";
    /** File name the browser saves the APK under. */
    public static final String APP_FILE_NAME = "grocman.apk";
    /** Entry page of the single-page application, also the answer for each of its routes. */
    public static final String INDEX_FILE = "index.html";
    /** Vite's directory of content-hashed files: a changed file gets a new name. */
    public static final String ASSETS_DIRECTORY = "assets";

    /**
     * Paths the web UI never answers, whether or not a file of that name exists: the API (its unknown paths stay 404
     * problem details), Actuator, the API documentation, downloads and the error page. A request for them never gets
     * {@code index.html}.
     */
    public static final List<String> EXCLUDED_PATTERNS = List.of("/api/**", "/actuator/**", "/v3/api-docs/**",
            "/swagger-ui/**", "/swagger-ui.html", "/download/**", "/error/**");

    /**
     * Content security policy of the web UI: only its own origin, no plug-ins, no framing, no base element, forms only
     * to the own origin. {@code style-src 'unsafe-inline'}: the UI kit (OpenVue) inserts {@code <style>} elements
     * for its themes at run time; scripts stay restricted to the bundled files.
     */
    public static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; connect-src 'self'; "
            + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";
    /** The web UI links nowhere else: no address of a page leaves the browser. */
    public static final String REFERRER_POLICY = "no-referrer";

    private static final List<PathPattern> EXCLUDED = EXCLUDED_PATTERNS.stream()
            .map(PathPatternParser.defaultInstance::parse).toList();
    private static final char PATH_SEPARATOR = '/';
    private static final char EXTENSION_SEPARATOR = '.';

    private WebDelivery() {
    }

    /** Whether the path (absolute, decoded, e.g. {@code /api/v1/x}) is one the web UI never answers. */
    public static boolean isExcluded(String path) {
        PathContainer container = PathContainer.parsePath(path);
        return EXCLUDED.stream().anyMatch(pattern -> pattern.matches(container));
    }

    /**
     * Whether the path names a file rather than a route of the application: its last segment has an extension
     * ({@code assets/app.js}, {@code favicon.svg}). A missing file is 404, never {@code index.html}.
     */
    public static boolean looksLikeFile(String path) {
        String lastSegment = path.substring(path.lastIndexOf(PATH_SEPARATOR) + 1);
        return lastSegment.indexOf(EXTENSION_SEPARATOR) >= 0;
    }
}
