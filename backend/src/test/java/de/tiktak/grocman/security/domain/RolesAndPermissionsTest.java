package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Q-SEC-5 (fixed permissions), Q-SEC-6 and D4 (shipped roles). */
class RolesAndPermissionsTest {

    @Test // Q-SEC-5: exactly the 17 permissions of the specification
    void permissions_areTheSeventeenOfTheSpecification() {
        assertThat(Permission.values()).extracting(Permission::name).containsExactly(
                "STOCK_READ", "STOCK_BOOK", "STOCK_REVERSE", "SHOPPING_READ", "SHOPPING_WRITE", "INVENTORY_READ",
                "INVENTORY_WRITE", "RECIPE_READ", "RECIPE_WRITE", "MEALPLAN_READ", "MEALPLAN_WRITE",
                "MASTERDATA_READ", "MASTERDATA_WRITE", "KEYS_WRITE", "JOURNAL_READ", "SETTINGS_ADMIN", "USER_ADMIN");
        assertThat(Permission.readPermissions()).allSatisfy(permission -> assertThat(permission.name())
                .endsWith("_READ")).hasSize(7);
    }

    @Test // Q-SEC-6, D4
    void shippedRoles_haveTheirPermissions() {
        assertThat(SystemRole.ADMINISTRATOR.defaultPermissions()).isEqualTo(EnumSet.allOf(Permission.class));
        assertThat(SystemRole.HOUSEHOLD.defaultPermissions()).doesNotContain(Permission.MASTERDATA_WRITE,
                Permission.SETTINGS_ADMIN, Permission.USER_ADMIN).hasSize(14);
        assertThat(SystemRole.READ_ONLY.defaultPermissions()).isEqualTo(Permission.readPermissions());
        assertThat(SystemRole.API_CLIENT.defaultPermissions()).containsAll(Permission.readPermissions())
                .contains(Permission.STOCK_BOOK, Permission.SHOPPING_WRITE, Permission.RECIPE_WRITE,
                        Permission.MEALPLAN_WRITE)
                .hasSize(11);
    }

    @Test // Q-SEC-6: only the administrator role is fixed; it always has every permission
    void administratorRole_isFixedAndComplete() {
        assertThat(SystemRole.ADMINISTRATOR.isEditable()).isFalse();
        assertThat(SystemRole.HOUSEHOLD.isEditable()).isTrue();
        assertThat(SystemRole.HOUSEHOLD.textKey()).isEqualTo("common.role.HOUSEHOLD");

        Role administrator = new Role("Admins", Set.of());
        Role shippedAdministrator = Role.shipped(SystemRole.ADMINISTRATOR, "Administrator");
        assertThat(administrator.effectivePermissions()).isEmpty();
        assertThat(administrator.getSystemKey()).isEmpty();
        assertThat(shippedAdministrator.effectivePermissions()).isEqualTo(EnumSet.allOf(Permission.class));
        assertThat(shippedAdministrator.getSystemKey()).contains(SystemRole.ADMINISTRATOR);
        assertThat(shippedAdministrator.getName()).isEqualTo("Administrator");
    }

    @Test // Q-SEC-5: a user's permissions are those of all roles; a pending password change replaces them
    void userPermissions_unionOfRoles() {
        UserAccount user = new UserAccount("anna", "Anna", Set.of(new Role("a", Set.of(Permission.STOCK_READ)),
                new Role("b", Set.of(Permission.RECIPE_READ))));
        assertThat(user.effectivePermissions()).containsExactlyInAnyOrder(Permission.STOCK_READ,
                Permission.RECIPE_READ);

        AuthenticatedUser ready = new AuthenticatedUser(1L, "anna", user.effectivePermissions(), false);
        AuthenticatedUser pending = new AuthenticatedUser(1L, "anna", user.effectivePermissions(), true);
        assertThat(ready.authorities()).extracting(Object::toString)
                .containsExactlyInAnyOrder("STOCK_READ", "RECIPE_READ");
        assertThat(pending.authorities()).extracting(Object::toString)
                .containsExactly(AuthenticatedUser.PASSWORD_CHANGE_PENDING);
        assertThat(ready.getName()).isEqualTo("anna");
    }

    @Test // user names: letters reducing to a-z, digits and . _ - @, 3 to 50 characters; compared by the name key
    void usernames_reduceToAsciiKeys() {
        assertThat(Usernames.normalize("  Jörg ")).isEqualTo("jorg");
        assertThat(Usernames.normalize("Strauß")).isEqualTo("strauss");
        assertThat(Usernames.normalize("Jo\u0308rg")).isEqualTo(Usernames.normalize("JÖRG"));
        assertThat(Usernames.displayForm("  Jörg ")).isEqualTo("Jörg");
        assertThat(List.of("abc", "a_b-c.d@e", "X".repeat(50), "007", "Jörg", "René", "Strauß", "Jo\u0308rg",
                " anna ", "Ölçü")).allMatch(Usernames::isValid);
        assertThat(List.of("ab", "X".repeat(51), "Bjørn", "Иван", "Ωmega", "名前名", "an na", "Jö rg", "anna!",
                "smile\uD83D\uDE00", "")).noneMatch(Usernames::isValid);
    }

    @Test // N1, N3: invisible characters, letters without ASCII base and too short keys are invalid
    void usernames_needAnAsciiKeyOfThreeCharacters() {
        assertThat(List.of("z\u200Bw193135", "z\u00ADw193135", "j\u00F8rg", "\u0142ukasz", "\u0111ura",
                "q\u0301\u0301", "ab\u0301")).noneMatch(Usernames::isValid);
        assertThat(Usernames.isValidKey("jorg")).isTrue();
        assertThat(Usernames.isValidKey("j{f8}rg")).isFalse();
        assertThat(Usernames.isValidKey("jo")).isFalse();
    }

    @Test // N3: the length is counted in UTF-16 characters of the stored NFC form, as VARCHAR(50) holds it everywhere
    void usernameLength_isTheStoredLength() {
        String composable = "e\u0323\u0302".repeat(44) + "abcdef";
        assertThat(Usernames.isValid(composable)).isTrue();
        assertThat(Usernames.displayForm(composable)).hasSize(Usernames.MAX_LENGTH)
                .isEqualTo("\u1EC7".repeat(44) + "abcdef");
        assertThat(Usernames.isValid("\uD835\uDC1A".repeat(44) + "abcdef")).isFalse();
        assertThat(Usernames.isValid("\uD835\uDC1A".repeat(22) + "abcdef")).isTrue();
    }

    @Test // Q-SEC-4: Retry-After in whole seconds, rounded up, at least one
    void retryAfter_isRoundedUp() {
        assertThat(new LoginLockedException(java.time.Duration.ofMillis(300_001)).getRetryAfterSeconds())
                .isEqualTo(301);
        assertThat(new LoginLockedException(java.time.Duration.ofSeconds(300)).getHeaders()
                .getFirst("Retry-After")).isEqualTo("300");
        assertThat(new LoginLockedException(java.time.Duration.ZERO).getRetryAfterSeconds()).isEqualTo(1);
    }
}
