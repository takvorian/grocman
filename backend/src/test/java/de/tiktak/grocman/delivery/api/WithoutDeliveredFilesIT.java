package de.tiktak.grocman.delivery.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.delivery.domain.WebDelivery;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * E3: a backend started without web UI and without APK (plain {@code bootRun}, the tests, an image built without
 * them) starts normally and answers their paths with 404 problem details; the API is unaffected.
 */
@IntegrationTest
class WithoutDeliveredFilesIT {

    @Autowired
    private MockMvc mvc;

    @Test // E3: no web UI: "/", routes and assets are 404 through the normal error handling
    void webUiPaths_areNotFound() throws Exception {
        for (String path : List.of("/", "/index.html", "/settings/users", "/assets/index-Fixture1.js")) {
            mvc.perform(get(path))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
        }
    }

    @Test // W01.1, Q-SEC-1: no APK: the public download is a 404 problem detail
    void apkDownload_isNotFound() throws Exception {
        mvc.perform(get(WebDelivery.APP_DOWNLOAD_PATH))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
    }

    @Test // Q-SEC-1: the API stays closed for anonymous callers
    void api_staysClosed() throws Exception {
        mvc.perform(get("/api/v1/made-up")).andExpect(status().isUnauthorized());
    }
}
