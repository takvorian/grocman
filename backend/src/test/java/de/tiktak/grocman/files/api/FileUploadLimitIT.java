package de.tiktak.grocman.files.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.files.domain.FileService;
import de.tiktak.grocman.files.domain.SampleFiles;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API-C-10: the upload limit of 10 MiB through a real Tomcat, where the multipart limits apply before Spring MVC. The
 * answer above the limit is 413 {@code PAYLOAD_TOO_LARGE} as problem details, also for much larger uploads.
 */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class FileUploadLimitIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final int MUCH_LARGER = 3 * FileService.MAX_SIZE_BYTES;

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private TestSession session;

    @BeforeEach
    void signIn() throws Exception {
        session = users.loginWithPermissions(Permission.RECIPE_WRITE);
    }

    @Test
    void fileAtTheLimit_isStored() throws Exception {
        HttpResponse<String> response = upload(SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES));

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(json.readTree(response.body()).get("size").asLong()).isEqualTo(FileService.MAX_SIZE_BYTES);
    }

    @Test
    void oneByteAboveTheLimit_isTooLargeAsProblemDetails() throws Exception {
        assertTooLarge(upload(SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES + 1)));
    }

    @Test
    void muchLargerUpload_isTooLargeAsProblemDetails() throws Exception {
        assertTooLarge(upload(SampleFiles.jpegOfSize(MUCH_LARGER)));
    }

    private void assertTooLarge(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE)).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        JsonNode problem = json.readTree(response.body());
        assertThat(problem.get("code").asString()).isEqualTo(ErrorCodes.PAYLOAD_TOO_LARGE);
        assertThat(problem.get("detail").asString()).isNotBlank();
    }

    private HttpResponse<String> upload(byte[] content) throws IOException, InterruptedException {
        String boundary = "boundary-" + UUID.randomUUID();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/files"))
                .timeout(TIMEOUT)
                .header(HttpHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + boundary)
                .header(HttpHeaders.COOKIE, TestSession.SESSION_COOKIE + "=" + session.sessionId() + "; "
                        + TestSession.CSRF_COOKIE + "=" + session.csrfToken())
                .header(TestSession.CSRF_HEADER, session.csrfToken())
                .header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody(boundary, content)))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static byte[] multipartBody(String boundary, byte[] content) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream(content.length + 512);
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"large.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        body.write(content);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return body.toByteArray();
    }
}
