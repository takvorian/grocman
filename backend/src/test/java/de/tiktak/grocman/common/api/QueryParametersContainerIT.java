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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/** API-C-5: query parameters as a real Tomcat hands them over; sent as bytes, because no client writes such a query. */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class QueryParametersContainerIT {

    private static final int TIMEOUT_MILLIS = 60_000;
    /** Tomcat's default of {@code maxParameterCount}. */
    private static final int MOST_PARAMETERS = 1000;

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    private TestToken token;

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

    private String answer(String query, String headers) throws IOException {
        return send("GET /api/v1/stores?" + query, headers, "");
    }

    private String send(String target, String headers, String body) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(TIMEOUT_MILLIS);
            socket.getOutputStream().write((target + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Authorization: Bearer " + token.token() + "\r\n" + headers + "Connection: close\r\n\r\n" + body)
                    .getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
