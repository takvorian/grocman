package de.tiktak.grocman.security.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.i18n.domain.Language;
import de.tiktak.grocman.key.domain.BookingKey;
import de.tiktak.grocman.key.domain.KeyType;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.security.domain.AccessToken;
import de.tiktak.grocman.security.domain.PasswordPolicy;
import de.tiktak.grocman.security.domain.Role;
import de.tiktak.grocman.security.domain.UserAccount;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * M1-B0 (2), API-C-12: the contract states the length limits of names and new passwords, so that clients need not copy
 * the numbers. The server's checks stay where they are ({@code UniqueNames}, {@code PasswordPolicy}).
 */
@IntegrationTest
class RequestLimitsOpenApiIT {

    private static final String SCHEMAS = "$.components.schemas.";

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource({
        "UserCreateRequest, displayName, DISPLAY_NAME",
        "UserUpdateRequest, displayName, DISPLAY_NAME",
        "ProfileUpdateRequest, displayName, DISPLAY_NAME",
        "RoleRequest, name, ROLE",
        "RoleUpdateRequest, name, ROLE",
        "AccessTokenRequest, name, TOKEN",
        "TokenSignInRequest, deviceName, TOKEN",
        "PairingRedeemRequest, deviceName, TOKEN",
        "LanguageCreateRequest, name, LANGUAGE",
        "LanguageUpdateRequest, name, LANGUAGE",
        "KeyTypeCreateRequest, name, KEY_TYPE",
        "KeyTypeUpdateRequest, name, KEY_TYPE",
        "KeyCreateRequest, name, KEY",
        "KeyUpdateRequest, name, KEY",
        "UnitCreateRequest, name, UNIT",
        "UnitCreateRequest, namePlural, UNIT",
        "UnitCreateRequest, abbreviation, ABBREVIATION",
        "UnitUpdateRequest, name, UNIT",
        "UnitUpdateRequest, namePlural, UNIT",
        "UnitUpdateRequest, abbreviation, ABBREVIATION",
        "ContainerTypeCreateRequest, name, CONTAINER_TYPE",
        "ContainerTypeUpdateRequest, name, CONTAINER_TYPE"})
    void names_haveTheirMaximumLength(String schema, String property, String kind) throws Exception {
        mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(SCHEMAS + schema + ".properties." + property + ".maxLength")
                        .value(maxLength(kind)))
                .andExpect(jsonPath(SCHEMAS + schema + ".properties." + property + ".description")
                        .value(NameLength.RULE));
    }

    @ParameterizedTest // the maximum is 72 bytes in UTF-8: maxLength is its bound in characters, the text says so
    @CsvSource({"UserCreateRequest, password", "UserPasswordRequest, password", "PasswordChangeRequest, newPassword"})
    void newPasswords_haveTheLimitsOfThePasswordPolicy(String schema, String property) throws Exception {
        String path = SCHEMAS + schema + ".properties." + property;
        mvc.perform(get("/v3/api-docs").with(TestUsers.withPermissions()))
                .andExpect(jsonPath(path + ".minLength").value(PasswordPolicy.MIN_LENGTH))
                .andExpect(jsonPath(path + ".maxLength").value(PasswordPolicy.MAX_BYTES))
                .andExpect(jsonPath(path + ".description").value(PasswordChangeRequest.NEW_PASSWORD_RULES));
    }

    private static int maxLength(String kind) {
        return switch (kind) {
            case "DISPLAY_NAME" -> UserAccount.DISPLAY_NAME_MAX_LENGTH;
            case "ROLE" -> Role.NAME_MAX_LENGTH;
            case "TOKEN" -> AccessToken.NAME_MAX_LENGTH;
            case "LANGUAGE" -> Language.NAME_MAX_LENGTH;
            case "UNIT" -> Unit.NAME_MAX_LENGTH;
            case "ABBREVIATION" -> Unit.ABBREVIATION_MAX_LENGTH;
            case "CONTAINER_TYPE" -> ContainerType.NAME_MAX_LENGTH;
            case "KEY_TYPE" -> KeyType.NAME_MAX_LENGTH;
            default -> BookingKey.NAME_MAX_LENGTH;
        };
    }
}
