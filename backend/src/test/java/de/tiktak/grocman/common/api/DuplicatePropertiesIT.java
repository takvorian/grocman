package de.tiktak.grocman.common.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.json.ExternalJson;
import de.tiktak.grocman.files.domain.SampleFiles;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/** API-C-1: a property name twice in one JSON object of a request body is 400 MALFORMED_REQUEST. */
@IntegrationTest
@Import(TestItemController.class)
class DuplicatePropertiesIT {

    private static final String ITEMS = "/api/v1/test-items";
    private static final RequestPostProcessor USER = TestUsers.withPermissions();

    @Autowired
    private MockMvc mvc;
    @Autowired
    private TestUsers users;
    @Autowired
    private JsonMapper json;

    @Test // API-C-1: at the top level
    void duplicateAtTopLevel_isMalformed() throws Exception {
        expectMalformed(mvc.perform(post(ITEMS).with(USER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + UUID.randomUUID() + "\",\"name\":\"" + UUID.randomUUID() + "\"}")));
    }

    @Test // API-C-1: in a nested object, also in free JSON content (view state, FM-SET)
    void duplicateInNestedObject_isMalformed() throws Exception {
        expectMalformed(mvc.perform(put("/api/v1/me/settings").with(USER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"settings\":[{\"key\":\"user.colorScheme\",\"key\":\"test.userNumber\","
                        + "\"value\":\"DARK\",\"version\":null}]}")));
        expectMalformed(mvc.perform(put("/api/v1/me/views/duplicate").with(USER)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":{\"a\":1,\"a\":2},\"version\":null}")));
    }

    @Test // API-C-1, API-C-3: in a PATCH request; nothing is changed
    void duplicateInPatch_isMalformed() throws Exception {
        TestSession session = users.loginWithPermissions();
        String before = me(session);
        long version = json.readTree(before).get("version").asLong();

        expectMalformed(mvc.perform(patch("/api/v1/me").with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"First\",\"displayName\":null,\"version\":" + version + "}")));

        assertThat(me(session)).isEqualTo(before);
    }

    @Test // E6: multipart uploads are not JSON and stay unaffected
    void multipartUpload_isUnaffected() throws Exception {
        mvc.perform(MockMvcRequestBuilders.multipart("/api/v1/files").file(new MockMultipartFile("file",
                        "{\"a\":1,\"a\":2}.png", MediaType.IMAGE_PNG_VALUE, SampleFiles.PNG))
                        .with(TestUsers.withPermissions(Permission.MASTERDATA_WRITE)))
                .andExpect(status().isCreated());
    }

    @Test // API-C-1: external JSON keeps Jackson's default, the last value wins
    void externalJson_isUnaffected() {
        assertThat(new ExternalJson().mapper().readTree("{\"a\":1,\"a\":2}").get("a").asInt()).isEqualTo(2);
    }

    private static void expectMalformed(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.MALFORMED_REQUEST))
                .andExpect(absent("$", "errors"));
    }

    private String me(TestSession session) throws Exception {
        return mvc.perform(get("/api/v1/me").with(session)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
    }
}
