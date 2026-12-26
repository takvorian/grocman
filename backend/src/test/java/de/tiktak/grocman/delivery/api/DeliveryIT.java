package de.tiktak.grocman.delivery.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * E3, Q-SEC-1, W01.1, Pflichtenheft 3.4: the web UI and the APK as the image delivers them, through a real Tomcat
 * (no forward of {@code /}, compression) with the fixture files in {@code src/test/resources/delivery}. The rules of the
 * single-page application's fallback, the cache and security headers, and that nothing else is opened.
 */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class DeliveryIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String ASSET = "/assets/index-Fixture1.js";
    private static final String TEXTS = "/api/v1/i18n/en?scope=web";
    /** Spring Boot's default of {@code server.compression.min-response-size}. */
    private static final int COMPRESSION_THRESHOLD = 2048;
    private static final String HTML = "text/html";
    private static final String NO_CACHE = "no-cache, private";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String NO_SNIFF = "nosniff";
    private static final String CONTENT_SECURITY_POLICY = "Content-Security-Policy";
    private static final String REFERRER_POLICY = "Referrer-Policy";
    private static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String CROSS_ORIGIN_OPENER_POLICY = "Cross-Origin-Opener-Policy";
    private static final String HEAD = "HEAD";
    private static final String APK_FIXTURE = "delivery/grocman.apk";
    private static final String APK_CONTENT_TYPE = "application/vnd.android.package-archive";

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @TestConfiguration
    static class TestClock {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));
        }
    }

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    @DynamicPropertySource
    static void deliveredFiles(DynamicPropertyRegistry registry) {
        registry.add("grocman.delivery.web-directory", () -> fixture("delivery/web").toString());
        registry.add("grocman.delivery.apk-file", () -> fixture(APK_FIXTURE).toString());
    }

    // --- Web UI ------------------------------------------------------------------------------------------------

    @Test // E3, Q-SEC-1: the sign-in page loads without session: "/" is index.html, never cached, with the headers
    void root_isTheIndexPageForAnonymousCallers() throws Exception {
        HttpResponse<String> response = send(get("/"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("<div id=\"app\"></div>");
        assertThat(contentType(response)).startsWith(HTML);
        assertThat(header(response, HttpHeaders.CACHE_CONTROL)).isEqualTo(NO_CACHE);
        assertWebUiHeaders(response);
    }

    @Test // E3 (review 5): "/" has exactly the headers of every other page: GET, HEAD and 304 alike
    void root_hasTheHeadersOfTheFallbackForGetHeadAndNotModified() throws Exception {
        HttpResponse<String> root = send(get("/"));
        HttpResponse<String> route = send(get("/settings"));
        HttpResponse<String> head = send(HttpRequest.newBuilder(uri("/")).method(HEAD,
                HttpRequest.BodyPublishers.noBody()));
        HttpResponse<String> notModified = send(get("/").header(HttpHeaders.IF_MODIFIED_SINCE,
                header(root, HttpHeaders.LAST_MODIFIED)));

        assertThat(contentType(root)).isEqualTo(contentType(route));
        assertThat(header(root, HttpHeaders.CONTENT_LANGUAGE)).isEqualTo(header(route, HttpHeaders.CONTENT_LANGUAGE));
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        assertThat(notModified.statusCode()).isEqualTo(304);
        for (HttpResponse<String> response : List.of(head, notModified)) {
            assertWebUiHeaders(response);
            assertThat(header(response, HttpHeaders.CACHE_CONTROL)).isEqualTo(NO_CACHE);
        }
    }

    @Test // E3, Q-SEC-2: the page receives the CSRF cookie it needs for the sign-in (same origin)
    void indexPage_issuesTheCsrfCookie() throws Exception {
        HttpResponse<String> response = send(get("/"));

        assertThat(response.headers().allValues(HttpHeaders.SET_COOKIE)).anyMatch(cookie -> cookie.startsWith(
                "XSRF-TOKEN="));
    }

    @Test // E3: history mode: a route of the single-page application is answered with index.html (deep link, reload)
    void routeOfTheApplication_isAnsweredWithTheIndexPage() throws Exception {
        for (String route : List.of("/settings/users/5", "/login", "/index.html", "/stock?view=all")) {
            HttpResponse<String> response = send(get(route));

            assertThat(response.statusCode()).as(route).isEqualTo(200);
            assertThat(response.body()).as(route).contains("<div id=\"app\"></div>");
            assertThat(header(response, HttpHeaders.CACHE_CONTROL)).as(route).isEqualTo(NO_CACHE);
            assertWebUiHeaders(response);
        }
    }

    @Test // E3: hashed assets are cached for a year as immutable, with their content type
    void asset_isCachedAsImmutable() throws Exception {
        HttpResponse<String> response = send(get(ASSET));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(Files.readString(fixture("delivery/web" + ASSET)));
        assertThat(contentType(response)).startsWith("text/javascript");
        assertThat(header(response, HttpHeaders.CACHE_CONTROL)).isEqualTo("max-age=31536000, private, immutable");
        assertThat(header(response, HttpHeaders.LAST_MODIFIED)).isNotNull();
        assertWebUiHeaders(response);
    }

    @Test // E3: content types of the other files of the build, revalidated on every use
    void otherFiles_haveTheirContentTypes() throws Exception {
        assertContentType("/assets/index-Fixture1.css", "text/css");
        assertContentType("/favicon.svg", "image/svg+xml");
        assertContentType("/manifest.webmanifest", "application/manifest+json");
        assertThat(header(send(get("/favicon.svg")), HttpHeaders.CACHE_CONTROL)).isEqualTo(NO_CACHE);
    }

    @Test // E3: text files are compressed for browsers that accept it
    void textFiles_areCompressed() throws Exception {
        HttpResponse<String> response = send(get(ASSET).header(HttpHeaders.ACCEPT_ENCODING, "gzip"));

        assertThat(header(response, HttpHeaders.CONTENT_ENCODING)).isEqualTo("gzip");
    }

    @Test // M1-B0 (9): API answers and the APK are not compressed (application.yaml: BREACH), so the strong ETag of the
    // texts and the ranges of the APK stay exact
    void apiAnswersAndApk_areNotCompressed() throws Exception {
        String bearer = "Bearer " + users.tokenWithPermissions().token();
        HttpResponse<String> texts = send(get(TEXTS).header(HttpHeaders.AUTHORIZATION, bearer)
                .header(HttpHeaders.ACCEPT_ENCODING, "gzip"));
        HttpResponse<String> apk = send(get("/download/grocman.apk").header(HttpHeaders.ACCEPT_ENCODING, "gzip"));

        assertThat(texts.statusCode()).isEqualTo(200);
        assertThat(texts.body().length()).isGreaterThan(COMPRESSION_THRESHOLD);
        assertThat(header(texts, HttpHeaders.CONTENT_ENCODING)).isNull();
        assertThat(header(texts, HttpHeaders.ETAG)).startsWith("\"");
        assertThat(apk.statusCode()).isEqualTo(200);
        assertThat(header(apk, HttpHeaders.CONTENT_ENCODING)).isNull();

        HttpResponse<String> unchanged = send(get(TEXTS).header(HttpHeaders.AUTHORIZATION, bearer)
                .header(HttpHeaders.ACCEPT_ENCODING, "gzip").header(HttpHeaders.IF_NONE_MATCH, header(texts, HttpHeaders.ETAG)));
        assertThat(unchanged.statusCode()).isEqualTo(304);
    }

    @Test // E3: an unchanged file is answered with 304
    void unchangedFile_isNotModified() throws Exception {
        String lastModified = header(send(get(ASSET)), HttpHeaders.LAST_MODIFIED);

        HttpResponse<String> response = send(get(ASSET).header(HttpHeaders.IF_MODIFIED_SINCE, lastModified));

        assertThat(response.statusCode()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
    }

    @Test // E3: a path that looks like a file is never answered with index.html: missing is 404
    void missingFile_isNotFound() throws Exception {
        for (String path : List.of("/assets/missing-Fixture2.js", "/assets/no-extension", "/missing.png",
                "/settings/logo.svg")) {
            assertProblem(send(get(path)), 404, ErrorCodes.NOT_FOUND, path);
        }
    }

    @Test // E3: a file outside the web directory is never delivered
    void pathOutsideTheDirectory_isRejected() throws Exception {
        for (String path : List.of("/..%2Fgrocman.apk", "/%2e%2e/grocman.apk", "/assets/../../grocman.apk")) {
            HttpResponse<String> response = send(get(path));

            assertThat(response.statusCode()).as(path).isBetween(400, 499);
            assertThat(response.body()).as(path).doesNotContain("Fixture standing in for the APK");
        }
    }

    @Test // Q-SEC-1: the web UI opens nothing else: every excluded path stays closed for anonymous callers
    void excludedPaths_stayClosedForAnonymousCallers() throws Exception {
        for (String path : List.of("/api", "/api/v1/made-up", "/api/v1/me", "/actuator", "/actuator/env",
                "/actuator/info", "/v3/api-docs", "/swagger-ui.html", "/swagger-ui/index.html", "/download/other.apk",
                "/download/")) {
            HttpResponse<String> response = send(get(path));

            assertThat(response.statusCode()).as(path).isEqualTo(401);
            assertThat(contentType(response)).as(path).isEqualTo(PROBLEM_JSON);
        }
    }

    @Test // E3: an excluded path is never answered with index.html, also for signed-in callers
    void excludedPaths_neverFallBackToTheIndexPage() throws Exception {
        TestToken token = users.tokenWithPermissions();

        assertProblem(send(get("/api/v1/made-up").header(HttpHeaders.AUTHORIZATION, bearer(token))), 404,
                ErrorCodes.NOT_FOUND, "/api/v1/made-up");
        for (String path : List.of("/actuator/env", "/download/other.apk")) {
            assertProblem(send(get(path).header(HttpHeaders.AUTHORIZATION, bearer(token))), 403,
                    ErrorCodes.FORBIDDEN, path);
        }
        assertProblem(send(get("/error")), 404, ErrorCodes.NOT_FOUND, "/error");
    }

    @Test // E3 (review 6): a wrongly spelt API, Actuator or download path is a 404 problem detail, never the page
    void excludedPathsInAnotherCase_areNotFound() throws Exception {
        for (String path : List.of("/API/v1/me", "/Api/v1/i18n/en", "/ACTUATOR/env", "/Actuator/health",
                "/DOWNLOAD/grocman.apk", "/V3/api-docs")) {
            HttpResponse<String> response = send(get(path));

            assertProblem(response, 404, ErrorCodes.NOT_FOUND, path);
            assertThat(response.body()).as(path).doesNotContain("<div id=\"app\">");
        }
    }

    @Test // E3 (recheck 1): an encoded spelling of an excluded path is decided on the decoded path: never the page
    void encodedExcludedPaths_neverGetThePage() throws Exception {
        for (String path : List.of("/%41PI/v1/me", "/%41ctuator/health", "/%44ownload/grocman.apk")) {
            HttpResponse<String> response = send(get(path));

            assertProblem(response, 404, ErrorCodes.NOT_FOUND, path);
            assertThat(response.body()).as(path).doesNotContain("<div id=\"app\">");
        }
        HttpResponse<String> api = send(get("/a%70i/v1/me"));

        assertThat(api.statusCode()).isEqualTo(401);
        assertThat(contentType(api)).isEqualTo(PROBLEM_JSON);
    }

    @Test // Q-SEC-1: only reading is open; a state-changing request to the web UI is refused
    void writingToTheWebUi_isRefused() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/settings"))
                .POST(HttpRequest.BodyPublishers.ofString("x")));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).doesNotContain("<div id=\"app\"></div>");
    }

    @Test // Q-SEC: the API keeps its headers; the web UI's policy is not added to it
    void apiResponses_keepTheirHeaders() throws Exception {
        HttpResponse<String> response = send(get("/api/v1/i18n/en?scope=web"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(header(response, X_CONTENT_TYPE_OPTIONS)).isEqualTo(NO_SNIFF);
        assertThat(header(response, CONTENT_SECURITY_POLICY)).isNull();
    }

    @Test // Q-SEC-2, E3: the daily renewal of a remembered session's cookie also reaches a cached asset (304)
    void rememberedSession_getsItsRenewedCookieAlsoWithANotModifiedAsset() throws Exception {
        TestSession session = users.login(users.createUser(false).username(), TestUsers.PASSWORD, true);
        String lastModified = mvc.perform(MockMvcRequestBuilders.get(ASSET).with(session)).andReturn().getResponse()
                .getHeader(HttpHeaders.LAST_MODIFIED);
        clock.advance(Duration.ofDays(2));

        MockHttpServletResponse response = mvc.perform(MockMvcRequestBuilders.get(ASSET).with(session)
                .header(HttpHeaders.IF_MODIFIED_SINCE, lastModified)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(304);
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(cookie -> cookie.startsWith(TestSession.SESSION_COOKIE + "="));
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    // --- APK download ------------------------------------------------------------------------------------------

    @Test // W01.1, Q-SEC-1: the APK is downloaded without sign-in, as attachment with type, length and validators
    void apk_isDownloadedWithoutSignIn() throws Exception {
        byte[] expected = Files.readAllBytes(fixture(APK_FIXTURE));

        HttpResponse<byte[]> response = client.send(get(WebDelivery.APP_DOWNLOAD_PATH).build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(expected);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE)).hasValue(APK_CONTENT_TYPE);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_DISPOSITION))
                .hasValue("attachment; filename=\"grocman.apk\"");
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_LENGTH)).hasValue(
                Integer.toString(expected.length));
        assertThat(response.headers().allValues(X_CONTENT_TYPE_OPTIONS)).containsExactly(NO_SNIFF);
        assertThat(response.headers().firstValue(HttpHeaders.ETAG)).isPresent();
        assertThat(response.headers().firstValue(HttpHeaders.LAST_MODIFIED)).isPresent();
        assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).hasValue(NO_CACHE);
    }

    @Test // W01.1: a repeated download is answered with 304 (ETag and Last-Modified)
    void repeatedDownload_isNotModified() throws Exception {
        HttpResponse<String> first = send(get(WebDelivery.APP_DOWNLOAD_PATH));

        HttpResponse<String> byTag = send(get(WebDelivery.APP_DOWNLOAD_PATH)
                .header(HttpHeaders.IF_NONE_MATCH, header(first, HttpHeaders.ETAG)));
        HttpResponse<String> byDate = send(get(WebDelivery.APP_DOWNLOAD_PATH)
                .header(HttpHeaders.IF_MODIFIED_SINCE, header(first, HttpHeaders.LAST_MODIFIED)));

        assertThat(byTag.statusCode()).isEqualTo(304);
        assertThat(byTag.body()).isEmpty();
        assertThat(byDate.statusCode()).isEqualTo(304);
    }

    @Test // W01.1: HEAD and byte ranges work like for any download
    void headAndRange_areSupported() throws Exception {
        HttpResponse<String> head = send(HttpRequest.newBuilder(uri(WebDelivery.APP_DOWNLOAD_PATH))
                .method(HEAD, HttpRequest.BodyPublishers.noBody()));
        HttpResponse<String> range = send(get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=0-6"));

        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        assertThat(range.statusCode()).isEqualTo(206);
        assertThat(range.body()).isEqualTo("Fixture");
    }

    @Test // W01.1 (review 4, recheck 2): a valid bytes range that cannot be served is 416 with the size, no file
    void unsatisfiableRange_isAnsweredWithoutBody() throws Exception {
        long size = Files.size(fixture(APK_FIXTURE));
        String tooMany = "bytes=" + String.join(",", Collections.nCopies(101, "0-0"));
        for (String range : List.of("bytes=" + size + "-", "bytes=99999-100000", "bytes=0-10,20-30,0-" + size,
                tooMany)) {
            for (HttpResponse<String> response : List.of(send(get(WebDelivery.APP_DOWNLOAD_PATH)
                    .header(HttpHeaders.RANGE, range)), send(head(WebDelivery.APP_DOWNLOAD_PATH)
                    .header(HttpHeaders.RANGE, range)))) {
                assertThat(response.statusCode()).as(range).isEqualTo(416);
                assertThat(header(response, HttpHeaders.CONTENT_RANGE)).as(range).isEqualTo("bytes */" + size);
                assertThat(response.body()).as(range).isEmpty();
                assertThat(header(response, HttpHeaders.CONTENT_LENGTH)).as(range).isIn(null, "0");
            }
        }
    }

    @Test // W01.1 (recheck 2, RFC 9110 14.2): an unknown unit, bad syntax or a mismatching If-Range ignore the range
    void rangeToIgnore_getsTheWholeFile() throws Exception {
        byte[] expected = Files.readAllBytes(fixture(APK_FIXTURE));
        String entityTag = header(send(get(WebDelivery.APP_DOWNLOAD_PATH)), HttpHeaders.ETAG);
        List<HttpRequest.Builder> requests = List.of(
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "items=0-1"),
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=x-y"),
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=5-1"),
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=0-1")
                        .header(HttpHeaders.IF_RANGE, "\"other\""),
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=99999-")
                        .header(HttpHeaders.IF_RANGE, "W/" + entityTag),
                get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "bytes=99999-")
                        .header(HttpHeaders.IF_RANGE, "Thu, 01 Jan 2015 00:00:00 GMT"));
        for (HttpRequest.Builder request : requests) {
            HttpResponse<byte[]> response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());

            assertThat(response.statusCode()).as(request.build().headers().map().toString()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(expected);
            assertThat(response.headers().firstValue(HttpHeaders.CONTENT_RANGE)).isEmpty();
        }
        HttpResponse<String> head = send(head(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.RANGE, "items=0-1"));

        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(header(head, HttpHeaders.CONTENT_LENGTH)).isEqualTo(Integer.toString(expected.length));
        assertThat(head.body()).isEmpty();
    }

    @Test // W01.1 (recheck 2): a matching If-Range (entity tag or date) keeps the range
    void matchingIfRange_keepsTheRange() throws Exception {
        HttpResponse<String> first = send(get(WebDelivery.APP_DOWNLOAD_PATH));
        long size = Files.size(fixture(APK_FIXTURE));

        for (String validator : List.of(header(first, HttpHeaders.ETAG), header(first, HttpHeaders.LAST_MODIFIED))) {
            HttpResponse<String> response = send(get(WebDelivery.APP_DOWNLOAD_PATH)
                    .header(HttpHeaders.RANGE, "bytes=0-6").header(HttpHeaders.IF_RANGE, validator));

            assertThat(response.statusCode()).as(validator).isEqualTo(206);
            assertThat(response.body()).isEqualTo("Fixture");
        }
        HttpResponse<String> unsatisfiable = send(get(WebDelivery.APP_DOWNLOAD_PATH)
                .header(HttpHeaders.RANGE, "bytes=" + size + "-")
                .header(HttpHeaders.IF_RANGE, header(first, HttpHeaders.ETAG)));

        assertThat(unsatisfiable.statusCode()).isEqualTo(416);
    }

    @Test // W01.1 (review 4): preconditions come before the range: an unchanged APK is 304 whatever the range says
    void unchangedApkWithUnsatisfiableRange_isNotModified() throws Exception {
        String entityTag = header(send(get(WebDelivery.APP_DOWNLOAD_PATH)), HttpHeaders.ETAG);

        HttpResponse<String> response = send(get(WebDelivery.APP_DOWNLOAD_PATH)
                .header(HttpHeaders.RANGE, "bytes=99999-").header(HttpHeaders.IF_NONE_MATCH, entityTag));

        assertThat(response.statusCode()).isEqualTo(304);
        assertThat(response.headers().allValues(HttpHeaders.ETAG)).containsExactly(entityTag);
        assertThat(header(response, HttpHeaders.CACHE_CONTROL)).isEqualTo(NO_CACHE);
    }

    @Test // W01.1: the download is public for signed-in callers too, and only by GET or HEAD
    void download_isOpenOnlyForReading() throws Exception {
        TestToken token = users.tokenWithPermissions();

        assertThat(send(get(WebDelivery.APP_DOWNLOAD_PATH).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .statusCode()).isEqualTo(200);
        assertThat(send(HttpRequest.newBuilder(uri(WebDelivery.APP_DOWNLOAD_PATH))
                .POST(HttpRequest.BodyPublishers.noBody())).statusCode()).isEqualTo(403);
    }

    // --- Helpers -----------------------------------------------------------------------------------------------

    private void assertWebUiHeaders(HttpResponse<String> response) {
        assertThat(header(response, CONTENT_SECURITY_POLICY)).isEqualTo(WebDelivery.CONTENT_SECURITY_POLICY);
        assertThat(header(response, REFERRER_POLICY)).isEqualTo(WebDelivery.REFERRER_POLICY);
        assertThat(header(response, X_CONTENT_TYPE_OPTIONS)).isEqualTo(NO_SNIFF);
        assertThat(header(response, "X-Frame-Options")).isEqualTo("DENY");
        assertThat(header(response, CROSS_ORIGIN_OPENER_POLICY)).isEqualTo(WebDelivery.CROSS_ORIGIN_OPENER_POLICY);
    }

    private void assertContentType(String path, String type) throws Exception {
        HttpResponse<String> response = send(get(path));

        assertThat(response.statusCode()).as(path).isEqualTo(200);
        assertThat(contentType(response)).as(path).startsWith(type);
    }

    private void assertProblem(HttpResponse<String> response, int status, String code, String path) {
        assertThat(response.statusCode()).as(path).isEqualTo(status);
        assertThat(contentType(response)).as(path).isEqualTo(PROBLEM_JSON);
        assertThat(json.readTree(response.body()).get("code").asString()).as(path).isEqualTo(code);
    }

    private HttpRequest.Builder head(String path) {
        return HttpRequest.newBuilder(uri(path)).timeout(TIMEOUT).method(HEAD, HttpRequest.BodyPublishers.noBody());
    }

    private HttpRequest.Builder get(String path) {
        return HttpRequest.newBuilder(uri(path)).timeout(TIMEOUT).GET();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String bearer(TestToken token) {
        return "Bearer " + token.token();
    }

    private static String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElse(null);
    }

    private static String contentType(HttpResponse<?> response) {
        return response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse("");
    }

    private static Path fixture(String name) {
        try {
            return Path.of(DeliveryIT.class.getClassLoader().getResource(name).toURI());
        } catch (URISyntaxException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
