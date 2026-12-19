package de.tiktak.grocman.security.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.AnyPermissionProbeController;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Q-SEC-5, API-C-11: {@code @RequiresPermission} with several permissions means "any of", for real users too. */
@IntegrationTest
@Import(AnyPermissionProbeController.class)
class AnyPermissionIT {

    private static final String ANY_OF = "/api/v1/test-access/any-of";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Test
    void eachListedPermission_isEnough() throws Exception {
        for (Permission permission : new Permission[] {Permission.RECIPE_WRITE, Permission.MASTERDATA_WRITE}) {
            mvc.perform(post(ANY_OF).with(TestUsers.withPermissions(permission)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(AnyPermissionProbeController.OK));
        }
    }

    @Test
    void otherPermissions_areForbidden() throws Exception {
        mvc.perform(post(ANY_OF).with(TestUsers.withPermissions(Permission.RECIPE_READ, Permission.STOCK_BOOK)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
    }

    @Test
    void anonymous_isUnauthenticated() throws Exception {
        mvc.perform(post(ANY_OF).with(users.anonymous()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNAUTHENTICATED));
    }

    @Test // real sign-in: permissions from the role in the database
    void signedInUserWithOneOfThePermissions_isAllowed() throws Exception {
        TestSession session = users.loginWithPermissions(Permission.MASTERDATA_WRITE);

        mvc.perform(post(ANY_OF).with(session)).andExpect(status().isOk());
    }
}
