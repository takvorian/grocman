package de.tiktak.grocman.security.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleService;
import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The access tokens of a user in the user administration (API-AUTH {@code /users/{id}/tokens}, W24.2, Q-SEC-3). */
@IntegrationTest
class UserTokensIT {

    private static final String USERS = "/api/v1/users";
    private static final String ME = "/api/v1/me";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private JsonMapper json;

    @Autowired
    private Clock clock;

    @Autowired
    private RoleService roles;

    private TestSession admin;

    @BeforeEach
    void signInAsUserAdministrator() throws Exception {
        admin = users.loginWithPermissions(Permission.USER_ADMIN);
    }

    @Test // W24.2, Q-SEC-3: a technical user works only with the tokens an administrator creates for it
    void create_forATechnicalUser_isShownOnceAndWorks() throws Exception {
        long technical = technicalUser();
        String expiry = clock.instant().plus(Duration.ofDays(7)).toString();

        MockHttpServletResponse response = create(admin, technical,
                "{\"name\":\" Backup \",\"expiresAt\":\"" + expiry + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.startsWith("gms_")))
                .andExpect(jsonPath("$.accessToken.name").value("Backup"))
                .andExpect(jsonPath("$.accessToken.expiresAt").exists())
                .andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        long tokenId = body.get("accessToken").get("id").asLong();
        assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo(USERS + "/" + technical + "/tokens/" + tokenId);

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + body.get("token").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(technical));
        mvc.perform(get(USERS + "/" + technical + "/tokens").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(tokenId))
                .andExpect(jsonPath("$.content[0].current").value(false))
                .andExpect(absent("$.content[0]", "token"));
    }

    @Test // W24.2, Q-SEC-3: a token created for an inactive user works only once the user is active
    void create_forAnInactiveUser_worksAfterActivation() throws Exception {
        CreatedUser user = users.createUser(false);
        patchUser(user.id(), "{\"active\":false,\"version\":" + version(user.id()) + "}").andExpect(status().isOk());
        String token = json.readTree(create(admin, user.id(), "{\"name\":\"Sync\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asString();

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isUnauthorized());
        patchUser(user.id(), "{\"active\":true,\"version\":" + version(user.id()) + "}").andExpect(status().isOk());
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk());
    }

    @Test // W24.2, D15: tokens are created only from a web session, never with a token
    void create_withAToken_isForbidden() throws Exception {
        TestToken adminToken = users.tokenWithPermissions(Permission.USER_ADMIN);
        long technical = technicalUser();

        create(adminToken, technical, "{\"name\":\"Minted\"}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.SESSION_REQUIRED));
        mvc.perform(get(USERS + "/" + technical + "/tokens").with(adminToken)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test // W24.2: name and expiry are checked; an unknown user is 404
    void create_withInvalidInput_isRejected() throws Exception {
        long technical = technicalUser();

        create(admin, technical, "{\"name\":\" \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        create(admin, technical, "{\"name\":\"Old\",\"expiresAt\":\"" + clock.instant().minusSeconds(1) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NOT_IN_FUTURE));
        create(admin, Long.MAX_VALUE, "{\"name\":\"Nobody\"}").andExpect(status().isNotFound());
        mvc.perform(get(USERS + "/" + Long.MAX_VALUE + "/tokens").with(admin)).andExpect(status().isNotFound());
    }

    @Test // W24.2, D14: a token is revoked without version; a token of another user is 404
    void revoke_removesTheToken() throws Exception {
        CreatedUser user = users.createUser(false);
        TestToken phone = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        TestToken tablet = users.signInWithToken(user.username(), TestUsers.PASSWORD);
        CreatedUser other = users.createUser(false);

        mvc.perform(delete(USERS + "/" + other.id() + "/tokens/" + phone.tokenId()).with(admin))
                .andExpect(status().isNotFound());
        mvc.perform(delete(USERS + "/" + user.id() + "/tokens/" + phone.tokenId()).with(admin))
                .andExpect(status().isNoContent());

        mvc.perform(get(ME).with(phone)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(tablet)).andExpect(status().isOk());
        mvc.perform(get(USERS + "/" + user.id() + "/tokens").with(admin).param("sort", "name"))
                .andExpect(jsonPath("$.content[*].id", contains((int) tablet.tokenId())));
    }

    private long technicalUser() throws Exception {
        return json.readTree(mvc.perform(post(USERS).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "script-" + UUID.randomUUID(),
                                "displayName", "Script", "roleIds", List.of(roles.systemRoleId(SystemRole.API_CLIENT))))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions create(RequestPostProcessor client, long userId, String body) throws Exception {
        return mvc.perform(post(USERS + "/" + userId + "/tokens").with(client).header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions patchUser(long userId, String body) throws Exception {
        return mvc.perform(patch(USERS + "/" + userId).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private long version(long userId) throws Exception {
        return json.readTree(mvc.perform(get(USERS + "/" + userId).with(admin)).andReturn().getResponse()
                .getContentAsString()).get("version").asLong();
    }
}
