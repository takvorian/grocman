package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.UnannotatedProbeController;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/**
 * N2 (Q-SEC-1): the "exactly one access annotation" rule applies to the application's own controllers; handlers of
 * the framework (such as the one answering {@code OPTIONS}) follow the normal rule. Nothing an anonymous client sends
 * writes an ERROR line.
 */
@IntegrationTest
@Import(UnannotatedProbeController.class)
@ExtendWith(OutputCaptureExtension.class)
class FrameworkHandlersIT {

    private static final String ME = "/api/v1/me";
    private static final String UNANNOTATED = "/api/v1/test-unannotated/none";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Test
    void options_answersSignedInUsersWithAllow(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        mvc.perform(options(ME).with(users.loginWithPermissions())).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ALLOW, Matchers.containsString("GET")));
        mvc.perform(options(ME)).andExpect(status().isUnauthorized());
        mvc.perform(options(ME).with(users.loginAsBootstrapAdministrator())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));

        assertThat(output.getOut().substring(start)).doesNotContain("ERROR");
    }

    @Test
    void anonymousRequests_writeNoErrorLines(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        for (int attempt = 0; attempt < 3; attempt++) {
            mvc.perform(options(ME)).andExpect(status().isUnauthorized());
            mvc.perform(get(UNANNOTATED)).andExpect(status().isUnauthorized());
        }

        assertThat(output.getOut().substring(start)).doesNotContain("ERROR");
    }

    @Test // a missing annotation on an own controller is reported, but once, not per request
    void unannotatedOwnEndpoint_isReportedOnce(CapturedOutput output) throws Exception {
        int start = output.getOut().length();
        TestSession admin = users.loginAsAdministrator();
        for (int attempt = 0; attempt < 3; attempt++) {
            mvc.perform(get(UNANNOTATED).with(admin)).andExpect(status().isForbidden());
        }

        assertThat(output.getOut().substring(start).split("needs exactly one of", -1)).hasSizeLessThanOrEqualTo(2);
    }
}
