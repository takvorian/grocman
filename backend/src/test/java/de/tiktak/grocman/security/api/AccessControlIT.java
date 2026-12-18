package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.AccessProbeController;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestItem;
import de.tiktak.grocman.testsupport.TestItemController;
import de.tiktak.grocman.testsupport.TestItemRepository;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Authorisation (Q-SEC-1, Q-SEC-5, API-C-5, API-C-11, W01.3, Q-SEC-10) through the real filter chain. */
@IntegrationTest
@Import({AccessProbeController.class, TestItemController.class})
class AccessControlIT {

    private static final String STOCK = "/api/v1/test-access/stock";
    private static final String PUBLIC = "/api/v1/test-access/public";
    private static final String SYSTEM_INFO = "/api/v1/system/info";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Autowired
    private UserAccountRepository userRepository;

    @Autowired
    private LoginStateRepository loginStates;

    @Autowired
    private TestItemRepository items;

    @Test // Q-SEC-5, API-C-11: the permission annotation is enforced
    void permission_isEnforced() throws Exception {
        TestSession reader = users.loginWithPermissions(Permission.STOCK_READ);

        mvc.perform(get(STOCK).with(reader)).andExpect(status().isOk())
                .andExpect(content().string(AccessProbeController.OK));
        mvc.perform(post(STOCK).with(reader).header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "de"))
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN))
                .andExpect(jsonPath("$.detail").value("Dazu fehlt Ihnen die Berechtigung."))
                .andExpect(jsonPath("$.instance").value(STOCK));
        mvc.perform(post(STOCK).with(users.loginWithPermissions(Permission.STOCK_BOOK))).andExpect(status().isOk());
    }

    @Test // API-C-5: without a session every protected endpoint is 401, whatever its permission
    void withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(STOCK)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
        mvc.perform(post(STOCK).with(users.anonymous())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
    }

    @Test // Q-SEC-5: the cheap test variant runs through the same checks
    void cheapVariant_isCheckedLikeARealUser() throws Exception {
        mvc.perform(get(STOCK).with(TestUsers.withPermissions(Permission.STOCK_READ))).andExpect(status().isOk());
        mvc.perform(post(STOCK).with(TestUsers.withPermissions(Permission.STOCK_READ)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        mvc.perform(post(STOCK).with(TestUsers.withPermissions(Permission.STOCK_BOOK))).andExpect(status().isOk());
    }

    @Test // Q-SEC-1: the public marker really opens an endpoint; state-changing calls still need the CSRF token
    void publicEndpoint_isOpen() throws Exception {
        mvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(content().string(AccessProbeController.OK));
        mvc.perform(post(PUBLIC).with(users.anonymous())).andExpect(status().isOk());
        mvc.perform(post(PUBLIC)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CSRF_TOKEN_INVALID));
    }

    @Test // Q-SEC-1: health is open, API documentation needs a signed-in user, other paths are closed
    void pathsOutsideTheApi() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs").with(users.loginWithPermissions())).andExpect(status().isOk());
        mvc.perform(get("/actuator/info").with(users.loginAsAdministrator())).andExpect(status().isForbidden());
        mvc.perform(get("/index.html")).andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html").with(users.loginAsAdministrator())).andExpect(status().isForbidden());
    }

    @Test // W01.3, Q-SEC-8: while the password change is pending only /me, the password change and sign-out work
    void pendingPasswordChange_blocksEverythingElse() throws Exception {
        TestSession admin = users.loginAsBootstrapAdministrator();

        mvc.perform(get("/api/v1/me").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        for (String path : new String[] {SYSTEM_INFO, STOCK, "/v3/api-docs"}) {
            mvc.perform(get(path).with(admin))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value(ErrorCodes.PASSWORD_CHANGE_REQUIRED));
        }
        mvc.perform(put("/api/v1/me/password").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"y\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PUBLIC).with(admin)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/logout").with(admin)).andExpect(status().isNoContent());
    }

    @Test // Q-SEC-6: deactivating a user or removing a permission takes effect with the next request
    void changesToTheUser_takeEffectImmediately() throws Exception {
        CreatedUser user = users.createUser(false, Permission.STOCK_READ);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);
        mvc.perform(get(STOCK).with(session)).andExpect(status().isOk());

        userRepository.findById(user.id()).ifPresent(account -> {
            account.setActive(false);
            userRepository.save(account);
        });

        mvc.perform(get(STOCK).with(session)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
        userRepository.findById(user.id()).ifPresent(account -> {
            account.setActive(true);
            userRepository.save(account);
        });
        mvc.perform(get(STOCK).with(session)).andExpect(status().isUnauthorized()); // the session was ended
    }

    @Test // Q-SEC-6: a deleted user's session is rejected
    void deletedUser_isUnauthenticated() throws Exception {
        CreatedUser user = users.createUser(false);
        TestSession session = users.login(user.username(), TestUsers.PASSWORD, false);

        loginStates.findByUserAccountId(user.id()).ifPresent(loginStates::delete);
        userRepository.deleteById(user.id());

        mvc.perform(get("/api/v1/me").with(session)).andExpect(status().isUnauthorized());
    }

    @Test // Q-SEC-10: the audit columns name the signed-in user
    void auditColumns_nameTheSignedInUser() throws Exception {
        TestSession session = users.loginWithPermissions();
        String name = "audit-" + UUID.randomUUID();

        mvc.perform(post("/api/v1/test-items").with(session).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\"}")).andExpect(status().isCreated());

        TestItem item = items.findAll().stream().filter(candidate -> name.equals(candidate.getName())).findFirst()
                .orElseThrow();
        assertThat(item.getCreatedBy()).isEqualTo(session.userId());
        assertThat(item.getUpdatedBy()).isEqualTo(session.userId());
    }
}
