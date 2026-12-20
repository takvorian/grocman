package de.tiktak.grocman.delivery.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** E3: which paths the web UI answers and which look like files. */
class WebDeliveryTest {

    @ParameterizedTest // E3: every excluded prefix, with and without anything below it
    @ValueSource(strings = {"/api", "/api/", "/api/v1/made-up", "/actuator", "/actuator/env", "/v3/api-docs",
        "/v3/api-docs/swagger-config", "/swagger-ui/index.html", "/swagger-ui.html", "/download/grocman.apk",
        "/download/other", "/error", "/error/x"})
    void excludedPaths_areRecognised(String path) {
        assertThat(WebDelivery.isExcluded(path)).isTrue();
    }

    @ParameterizedTest // E3 (review 6): in any case, so that a wrongly spelt API path never gets the HTML page
    @ValueSource(strings = {"/API/v1/me", "/Api/v1/x", "/ACTUATOR/env", "/Actuator", "/V3/API-DOCS",
        "/Swagger-UI.html", "/DOWNLOAD/grocman.apk", "/Error"})
    void excludedPaths_areRecognisedInAnyCase(String path) {
        assertThat(WebDelivery.isExcluded(path)).isTrue();
    }

    @ParameterizedTest // E3: routes and files of the web UI, also names that merely start like an excluded prefix
    @ValueSource(strings = {"/", "/index.html", "/assets/index-a1b2.js", "/settings/users/5", "/apis", "/errors",
        "/downloads", "/swagger-uix"})
    void webUiPaths_areNotExcluded(String path) {
        assertThat(WebDelivery.isExcluded(path)).isFalse();
    }

    @ParameterizedTest // E3: a last segment with an extension is a file
    @ValueSource(strings = {"assets/app.js", "favicon.svg", "settings/logo.svg", ".hidden", "a.b/c.d"})
    void pathsWithExtension_lookLikeFiles(String path) {
        assertThat(WebDelivery.looksLikeFile(path)).isTrue();
    }

    @ParameterizedTest // E3: routes have no extension in their last segment
    @ValueSource(strings = {"", "settings", "settings/users/5", "v1.2/settings", "assets/"})
    void routes_doNotLookLikeFiles(String path) {
        assertThat(WebDelivery.looksLikeFile(path)).isFalse();
    }
}
