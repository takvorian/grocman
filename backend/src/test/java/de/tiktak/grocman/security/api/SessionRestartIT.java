package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;

/**
 * Q-SEC-2: sessions live in the database and survive a restart. Signs in through this test's context, then starts a
 * second, independent application (real web server) on the same database and uses the session cookie there.
 */
@IntegrationTest
class SessionRestartIT {

    @Autowired
    private TestUsers users;

    @Test // Q-SEC-2
    void session_survivesARestart() throws Exception {
        TestSession session = users.loginWithPermissions();

        try (ConfigurableApplicationContext restarted = new SpringApplicationBuilder(GrocmanApplication.class)
                .profiles("test")
                .initializers(new TestDatabaseInitializer())
                .properties("server.port=0")
                .run()) {
            String base = "http://localhost:" + restarted.getEnvironment().getProperty("local.server.port");
            HttpClient client = HttpClient.newHttpClient();

            HttpResponse<String> me = client.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/me"))
                    .header(HttpHeaders.COOKIE, TestSession.SESSION_COOKIE + "=" + session.sessionId())
                    .build(), HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> anonymous = client.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/me"))
                    .build(), HttpResponse.BodyHandlers.ofString());

            assertThat(me.statusCode()).isEqualTo(200);
            assertThat(me.body()).contains("\"id\":" + session.userId());
            assertThat(anonymous.statusCode()).isEqualTo(401);
            List<String> cookies = anonymous.headers().allValues(HttpHeaders.SET_COOKIE);
            // The real servlet container writes the attributes of the CSRF cookie (Q-SEC-2).
            assertThat(cookies).anySatisfy(cookie -> assertThat(cookie).startsWith(TestSession.CSRF_COOKIE + "=")
                    .contains("Path=/", "SameSite=Strict").doesNotContain("HttpOnly"));
        }
    }
}
