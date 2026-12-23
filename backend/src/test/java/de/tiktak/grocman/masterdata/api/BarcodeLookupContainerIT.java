package de.tiktak.grocman.masterdata.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;

/**
 * FM-P-4: which texts reach {@code GET /barcodes/{code}} through a real Tomcat, as its description says. Every
 * character a barcode may have does; characters it cannot have are partly refused before, without
 * {@code BARCODE_NOT_FOUND}.
 */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class BarcodeLookupContainerIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private TestToken token;

    @BeforeEach
    void signIn() throws Exception {
        token = users.tokenWithPermissions(Permission.MASTERDATA_READ);
    }

    private HttpResponse<String> lookup(String encodedCode) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/barcodes/"
                        + encodedCode)).timeout(TIMEOUT)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.token()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test // FM-P-4: every printable character a barcode may have reaches the lookup, percent-encoded
    void everyCharacterOfABarcode_reachesTheLookup() throws Exception {
        for (char character = '!'; character <= '~'; character++) {
            if ("/\\;%.".indexOf(character) < 0) {
                assertNotFound("1%" + Integer.toHexString(character) + "2");
            }
        }
        assertNotFound("1.2"); // encoders leave a full stop as it is; encoded, the firewall refuses it
        assertThat(lookup("1%2E2").statusCode()).isEqualTo(400);
        assertNotFound("K%C3%A4se"); // no barcode, but it gets here
    }

    private void assertNotFound(String encodedCode) throws Exception {
        HttpResponse<String> answer = lookup(encodedCode);
        assertThat(answer.statusCode()).as(encodedCode).isEqualTo(404);
        assertThat(answer.body()).contains(ErrorCodes.BARCODE_NOT_FOUND);
    }

    @Test // FM-P-4: refused by Tomcat itself (a slash: a page, no problem details) and by the application's firewall
    void charactersNoBarcodeHas_areRefusedBeforeTheLookup() throws Exception {
        HttpResponse<String> slash = lookup("12%2F3");
        HttpResponse<String> percent = lookup("12%253");

        assertThat(slash.statusCode()).isEqualTo(400);
        assertThat(slash.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow()).startsWith("text/html");
        assertThat(percent.statusCode()).isEqualTo(400);
        assertThat(percent.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElseThrow())
                .startsWith("application/problem+json");
        assertThat(percent.body()).doesNotContain(ErrorCodes.BARCODE_NOT_FOUND);
    }
}
