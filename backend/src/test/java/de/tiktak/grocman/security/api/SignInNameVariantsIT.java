package de.tiktak.grocman.security.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * N1: names that differ only by characters some collations ignore or equate (zero-width space, soft hyphen, ø, ł, đ)
 * are different names on every database: no sign-in, no shared lock (role names: {@code UniqueRoleNamesIT}).
 */
@IntegrationTest
class SignInNameVariantsIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TestUsers users;

    @Test // W01.2, F5: variants of an existing name are unknown names, even with the right password
    void variantsOfAName_neverSignIn() throws Exception {
        String digits = Long.toString(Math.abs(UUID.randomUUID().getMostSignificantBits()) % 1_000_000_000L);
        CreatedUser user = users.createUser("old" + digits);
        List<String> variants = List.of("o\u200Bld" + digits, "o\u00ADld" + digits, "\u00F8ld" + digits,
                "o\u0142d" + digits, "ol\u0111" + digits);

        for (String variant : variants) {
            MockHttpServletResponse response = login(variant, TestUsers.PASSWORD);
            assertThat(response.getStatus()).as(variant).isEqualTo(401);
            assertThat(response.getContentAsString()).contains(ErrorCodes.INVALID_CREDENTIALS);
        }
        // A variant is counted on its own, like any unknown name: it locks itself, not the user.
        for (int attempt = 2; attempt < 5; attempt++) { // the first was counted above
            assertThat(login(variants.getFirst(), TestUsers.PASSWORD).getStatus()).isEqualTo(401);
        }
        MockHttpServletResponse locked = login(variants.getFirst(), TestUsers.PASSWORD);
        assertThat(locked.getStatus()).isEqualTo(429);
        assertThat(locked.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("300");
        assertThat(login(user.username(), TestUsers.PASSWORD).getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse login(String username, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                .content(users.loginBody(username, password, false))).andReturn().getResponse();
    }
}
