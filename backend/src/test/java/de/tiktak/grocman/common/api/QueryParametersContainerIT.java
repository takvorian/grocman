package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

/** API-C-5: query parameters as a real Tomcat hands them over; sent as bytes, because no client writes such a query. */
@ExtendWith(OutputCaptureExtension.class)
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class QueryParametersContainerIT {

    private static final int TIMEOUT_MILLIS = 60_000;
    /** Tomcat's default of {@code maxParameterCount}. */
    private static final int MOST_PARAMETERS = 1000;

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    private @Nullable TestToken token;

    @BeforeEach
    void signIn() throws Exception {
        token = users.tokenWithPermissions(Permission.MASTERDATA_READ, Permission.MASTERDATA_WRITE);
    }

    @ParameterizedTest // API-C-5: a query nobody can decode is refused as a whole, not answered with 500
    @ValueSource(strings = {"q=%zz", "q=%", "%zz=1", "q=a&unknown=%q1"})
    void undecodableQuery_isMalformed(String query) throws Exception {
        assertThat(answer(query, "")).startsWith("HTTP/1.1 400 ").contains(ErrorCodes.MALFORMED_REQUEST);
    }

    @Test
    void tooManyParameters_areMalformed() throws Exception {
        assertThat(answer("a=1&".repeat(MOST_PARAMETERS + 1), "")).startsWith("HTTP/1.1 400 ")
                .contains(ErrorCodes.MALFORMED_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "active=", "active=%20", "active%5B0%5D=true", "active.x=true", "active=yes",
            "active=true&active=true"})
    void malformedParameter_isNamed(String query) throws Exception {
        assertThat(answer(query, "")).startsWith("HTTP/1.1 400 ").contains("\"field\":\"active\"")
                .contains("\"code\":\"INVALID\"");
    }

    @Test
    void headersAndUnknownNames_areNotRead() throws Exception {
        assertThat(answer("_=1735392000&unknown", "Size: x\r\nActive: x\r\n")).startsWith("HTTP/1.1 200 ")
                .contains("\"size\":50");
    }

    @Test // a form in the body of a DELETE is no query, so the version is missing: 400 instead of the 404 of the id
    void formInTheBody_isNotRead() throws Exception {
        String form = "version=0";

        assertThat(send("DELETE /api/v1/stores/" + Long.MAX_VALUE, "Content-Type: application/x-www-form-urlencoded"
                + "\r\nContent-Length: " + form.length() + "\r\n", form)).startsWith("HTTP/1.1 400 ")
                .contains("\"field\":\"version\"");
    }

    @ParameterizedTest // API-C-5: what the firewall rejects and what cannot be decoded, wherever it is read first
    @CsvSource(delimiter = '|', textBlock = """
            GET /api/v1/i18n/en?scope=web&x%00=1
            GET /api/v1/i18n/en?scope%00=1
            GET /api/v1/i18n/languages?x%0A=1
            GET /api/v1/i18n/languages?%00=1
            GET /api/v1/i18n/en?scope=web&=1
            GET /api/v1/i18n/languages?=
            GET /api/v1/i18n/languages?x=%zz
            GET /actuator/health?x=%zz
            GET /actuator/health?x%00=1
            GET /api/v1/i18n/languages;x=1
            POST /api/v1/auth/login?x=%zz
            POST /api/v1/auth/tokens?x=%zz
            POST /api/v1/auth/tokens?x%00=1
            """)
    void unusableRequest_isMalformedWithoutSignIn(String target, CapturedOutput log) throws Exception {
        token = null;
        assertThat(send(target, "Content-Type: application/json\r\nContent-Length: 2\r\n", "{}"))
                .startsWith("HTTP/1.1 400 ").contains(ErrorCodes.MALFORMED_REQUEST)
                .contains("application/problem+json").doesNotContain("%00");
        assertThat(log.getAll()).doesNotContain("Unexpected error", "RequestRejectedException",
                "InvalidParameterException");
    }

    @Test // the CSRF check looks for its parameter only and comes first
    void rejectedNameOfASignInWithoutCsrfToken_isForbidden() throws Exception {
        token = null;
        assertThat(send("POST /api/v1/auth/login?x%00=1", "", "")).startsWith("HTTP/1.1 403 ")
                .contains(ErrorCodes.CSRF_TOKEN_INVALID);
    }

    @ParameterizedTest // API-C-5: 401 comes before everything on a protected endpoint
    @ValueSource(strings = {"x%00=1", "active%0A=1", "=1", "%00=1", "active%00=true"})
    void unusableName_onAProtectedEndpoint(String query) throws Exception {
        assertThat(answer(query, "")).startsWith("HTTP/1.1 400 ").contains(ErrorCodes.MALFORMED_REQUEST);
        token = null;
        assertThat(answer(query, "")).startsWith("HTTP/1.1 401 ").contains(ErrorCodes.UNAUTHENTICATED);
    }

    @Test // API-C-5: refused once, not again by the error page of a request that failed outside Spring MVC
    void unknownNameOfAChange_isNamed() throws Exception {
        assertThat(send("DELETE /api/v1/stores/1?verson=0", "", "")).startsWith("HTTP/1.1 400 ")
                .contains("\"field\":\"verson\"").contains("UNKNOWN_PARAMETER");
    }

    @ParameterizedTest // API-C-5: the filter chain reads these headers; its answer must not depend on reading them again
    @ValueSource(strings = {"Authorization: Bearer a\u0085b", "Accept-Language: a\u0085b"})
    void rejectedHeader_isMalformedWithProblemDetails(String header) throws Exception {
        token = null;
        assertThat(send("GET /api/v1/stores", header + "\r\n", "")).startsWith("HTTP/1.1 400 ")
                .contains("application/problem+json").contains(ErrorCodes.MALFORMED_REQUEST).doesNotContain("\u0085");
    }

    @ParameterizedTest // API-C-5: 401 and the answers about the session come first, except for what the CSRF check reads
    @CsvSource(delimiter = '|', textBlock = """
            POST /api/v1/stock/consumptions?previw=true | 403 | CSRF_TOKEN_INVALID
            POST /api/v1/units?x%00=1                   | 403 | CSRF_TOKEN_INVALID
            POST /api/v1/units?x=%zz                    | 400 | MALFORMED_REQUEST
            POST /api/v1/units?=1                       | 400 | MALFORMED_REQUEST
            GET /api/v1/units?x=%zz                     | 401 | UNAUTHENTICATED
            """)
    void refusals_withoutSignIn_comeInThisOrder(String target, int status, String code) throws Exception {
        token = null;
        assertThat(send(target, "", "")).startsWith("HTTP/1.1 " + status + " ").contains(code);
    }

    @ParameterizedTest // API-C-5, D15
    @ValueSource(strings = {"x=1", "x=%zz", "=1"})
    void sessionOnlyEndpoint_withToken_refusesTheTokenFirst(String query) throws Exception {
        assertThat(send("POST /api/v1/auth/pairing?" + query, "", "")).startsWith("HTTP/1.1 403 ")
                .contains(ErrorCodes.SESSION_REQUIRED);
    }

    @Test // API-C-5: a browser gives every Blob a file name, so such a part is no other than a text
    void undeclaredFilePart_isNamed() throws Exception {
        String form = part("file", "id,name") + part("dryRn", "true") + "--limit--\r\n";

        assertThat(send("POST /api/v1/products/import", "Content-Type: multipart/form-data; boundary=limit\r\n"
                + "Content-Length: " + form.length() + "\r\n", form)).startsWith("HTTP/1.1 400 ")
                .contains("\"field\":\"dryRn\"").contains(ErrorCodes.FIELD_UNKNOWN_PARAMETER);
    }

    private static String part(String name, String content) {
        return "--limit\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"blob\"\r\n\r\n" + content
                + "\r\n";
    }

    private String answer(String query, String headers) throws IOException {
        return send("GET /api/v1/stores?" + query, headers, "");
    }

    private String send(String target, String headers, String body) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(TIMEOUT_MILLIS);
            socket.getOutputStream().write((target + " HTTP/1.1\r\nHost: localhost\r\n"
                    + (token == null ? "" : "Authorization: Bearer " + token.token() + "\r\n") + headers + "Connection: close\r\n\r\n" + body)
                    .getBytes(StandardCharsets.ISO_8859_1));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
