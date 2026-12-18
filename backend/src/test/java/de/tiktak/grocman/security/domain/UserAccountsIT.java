package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import de.tiktak.grocman.testsupport.TestUsers.CreatedUser;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** User names (ASCII rule, case-insensitive uniqueness), login state on demand, administrator permissions. */
@IntegrationTest
class UserAccountsIT {

    @Autowired
    private UserAccountService accounts;

    @Autowired
    private RoleService roles;

    @Autowired
    private CredentialService credentials;

    @Autowired
    private LoginStateRepository loginStates;

    @Autowired
    private TestUsers users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test // user names: letters must reduce to a-z, so that every database compares them alike
    void invalidUsername_isFieldError() {
        for (String name : new String[] {"Bjørn", "Иван", "ab", "with space", "Jö rg", "x".repeat(51),
                "\uD835\uDC1A".repeat(44) + "abcdef", "q\u0301\u0301", "z\u200Bw193135"}) { // N1, N3
            assertThatThrownBy(() -> create(name))
                    .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                            .containsExactly(new FieldViolation(UserAccountService.USERNAME_FIELD,
                                    ErrorCodes.FIELD_USERNAME_INVALID, Usernames.MIN_LENGTH, Usernames.MAX_LENGTH)));
        }
    }

    @Test // N3: the longest name in composed form fits the column on every database and is stored composed
    void longestComposedName_isStoredComposed() {
        String suffix = Long.toString(Math.abs(UUID.randomUUID().getMostSignificantBits()) % 1_000_000L);
        String name = "e\u0323\u0302".repeat(Usernames.MAX_LENGTH - suffix.length()) + suffix;

        long id = create(name);

        assertThat(accounts.profile(id).username())
                .isEqualTo("\u1EC7".repeat(Usernames.MAX_LENGTH - suffix.length()) + suffix);
        assertThat(credentials.authenticate(name, TestUsers.PASSWORD)).isEqualTo(id);
    }

    @Test // user names are unique ignoring case and accents; any spelling signs in to the same user
    void usernameSpellings_areTheSameUser() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String name = "Jörg." + suffix;
        long id = create(name);

        for (String other : new String[] {"jorg." + suffix, "JÖRG." + suffix, "Jo\u0308rg." + suffix}) {
            assertThatThrownBy(() -> create(other))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE));
            assertThat(credentials.authenticate(other, TestUsers.PASSWORD)).isEqualTo(id);
        }
        assertThat(accounts.profile(id).username()).isEqualTo(name);
    }

    @Test // ß is compared as ss
    void sharpS_equalsDoubleS() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        long id = create("Strauß." + suffix);

        assertThat(credentials.authenticate("strauss." + suffix, TestUsers.PASSWORD)).isEqualTo(id);
        assertThatThrownBy(() -> create("STRAUSS." + suffix)).isInstanceOf(ConflictException.class);
    }

    @Test // Q-SEC-4: wrong attempts with different spellings count towards the same lock
    void spellings_shareTheLock() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        create("Jörg." + suffix);
        String[] spellings = {"jorg." + suffix, "JÖRG." + suffix, "Jo\u0308rg." + suffix, "jörg." + suffix};
        for (String spelling : spellings) {
            assertThatThrownBy(() -> credentials.authenticate(spelling, "wrong-password"))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        assertThatThrownBy(() -> credentials.authenticate("Jorg." + suffix, "wrong-password"))
                .isInstanceOf(LoginLockedException.class);
        assertThatThrownBy(() -> credentials.authenticate("Jörg." + suffix, TestUsers.PASSWORD))
                .isInstanceOf(LoginLockedException.class);
    }

    @Test // H5: a user without login state (created by another path) can still sign in; the state is created
    void missingLoginState_isCreatedOnDemand() {
        CreatedUser user = users.createUser(false);
        loginStates.findByUserAccountId(user.id()).ifPresent(loginStates::delete);

        assertThat(credentials.authenticate(user.username(), TestUsers.PASSWORD)).isEqualTo(user.id());
        assertThat(loginStates.findByUserAccountId(user.id())).hasValueSatisfying(
                state -> assertThat(state.getLastLoginAt()).isPresent());
    }

    @Test // Q-SEC-6: the administrator role grants every permission, whatever its stored rows say
    void administrator_hasEveryPermissionWithoutStoredRows() {
        long administratorRole = roles.systemRoleId(SystemRole.ADMINISTRATOR);
        CreatedUser admin = users.createUser(SystemRole.ADMINISTRATOR);
        jdbc.update("DELETE FROM role_permission WHERE role_id = ?", administratorRole);
        try {
            assertThat(accounts.findActiveUser(admin.id()).orElseThrow().permissions())
                    .containsExactlyInAnyOrder(Permission.values());
        } finally {
            for (Permission permission : SystemRole.ADMINISTRATOR.defaultPermissions()) {
                jdbc.update("INSERT INTO role_permission (role_id, permission) VALUES (?, ?)", administratorRole,
                        permission.name());
            }
        }
    }

    private long create(String username) {
        return accounts.createUser(new NewUserAccount(username, "Display", null, null,
                Set.of(roles.systemRoleId(SystemRole.READ_ONLY)), TestUsers.PASSWORD, false));
    }
}
