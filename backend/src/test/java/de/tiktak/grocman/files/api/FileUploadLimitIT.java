package de.tiktak.grocman.files.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * API-C-10, API-C-5: uploads through a real Tomcat, where the multipart limits and the multipart parser apply before
 * Spring MVC. Above the limit the container refuses the upload (the service never sees it) with 413
 * {@code PAYLOAD_TOO_LARGE}; broken multipart requests are 400 problem details; both are logged without user input.
 */
@IntegrationTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class FileUploadLimitIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final int MUCH_LARGER = 3 * FileService.MAX_SIZE_BYTES;
    private static final String MULTIPART = "multipart/form-data; boundary=";
    private static final String MARKER_NAME = "marker-" + UUID.randomUUID();

    @LocalServerPort
    private int port;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @MockitoSpyBean
    private FileService files;

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private TestSession session;

    @BeforeEach
    void signIn() throws Exception {
        session = users.loginWithPermissions(Permission.RECIPE_WRITE);
        clearInvocations(files);
    }

    @Test // API-C-10: exactly 10 MiB passes the container and is stored
    void fileAtTheLimit_isStored() throws Exception {
        HttpResponse<String> response = upload(SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES));

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(json.readTree(response.body()).get("size").asLong()).isEqualTo(FileService.MAX_SIZE_BYTES);
    }

    @Test // API-C-10 (review L7): one byte above the limit is refused by the container; the service is never called
    void oneByteAboveTheLimit_isRefusedByTheContainer() throws Exception {
        assertTooLarge(upload(SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES + 1)));
        verify(files, never()).store(any(), any());
    }

    @Test // API-C-10: three times the limit still gets the complete 413 problem details (max-swallow-size)
    void muchLargerUpload_isTooLargeAsProblemDetails() throws Exception {
        assertTooLarge(upload(SampleFiles.jpegOfSize(MUCH_LARGER)));
        verify(files, never()).store(any(), any());
    }

    @Test // API-C-5 (review F2): a body that ends before the closing boundary
    void truncatedMultipartBody_isMalformed(CapturedOutput output) throws Exception {
        String boundary = boundary();
        byte[] complete = multipartBody(boundary, "large.jpg", SampleFiles.jpegOfSize(1000));

        assertMalformed(send(MULTIPART + boundary, Arrays.copyOf(complete, complete.length - 40)), output);
    }

    @Test // API-C-5 (review F2): multipart without boundary
    void multipartWithoutBoundary_isMalformed(CapturedOutput output) throws Exception {
        assertMalformed(send("multipart/form-data", multipartBody(boundary(), "a.jpg", SampleFiles.JPEG)), output);
    }

    @Test // API-C-5, Q-NF-4 (review F2): Tomcat's parser refuses a NUL in the file name; logged without the name
    void nulInTheFileName_isMalformed(CapturedOutput output) throws Exception {
        String boundary = boundary();

        assertMalformed(send(MULTIPART + boundary,
                multipartBody(boundary, MARKER_NAME + "\u0000.jpg", SampleFiles.JPEG)), output);
    }

    private void assertMalformed(HttpResponse<String> response, CapturedOutput output) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue(HttpHeaders.CONTENT_TYPE)).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo(ErrorCodes.MALFORMED_REQUEST);
        assertThat(output.getAll()).doesNotContain(MARKER_NAME).doesNotContain("ERROR");
        verify(files, never()).store(any(), any());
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
        String boundary = boundary();
        return send(MULTIPART + boundary, multipartBody(boundary, "large.jpg", content));
    }

    private HttpResponse<String> send(String contentType, byte[] body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/files"))
                .timeout(TIMEOUT)
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .header(HttpHeaders.COOKIE, TestSession.SESSION_COOKIE + "=" + session.sessionId() + "; "
                        + TestSession.CSRF_COOKIE + "=" + session.csrfToken())
                .header(TestSession.CSRF_HEADER, session.csrfToken())
                .header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String boundary() {
        return "boundary-" + UUID.randomUUID();
    }

    private static byte[] multipartBody(String boundary, String fileName, byte[] content) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream(content.length + 512);
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                + "\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return body.toByteArray();
    }
}
