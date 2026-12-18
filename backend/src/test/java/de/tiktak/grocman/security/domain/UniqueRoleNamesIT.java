package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Role names are unique ignoring case and accents, identically on H2, MariaDB and PostgreSQL. */
@IntegrationTest
class UniqueRoleNamesIT {

    @Autowired
    private RoleService roleService;

    @Autowired
    private RoleRepository roles;

    @Test
    void namesDifferingInCaseOrAccents_collide() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        long id = roleService.createRole("Gäste " + suffix, Set.of());

        for (String duplicate : new String[] {"gaste " + suffix, "  GÄSTE  " + suffix.toUpperCase(), "Gaste " + suffix}) {
            assertThatThrownBy(() -> roleService.createRole(duplicate, Set.of()))
                    .isInstanceOfSatisfying(ConflictException.class,
                            conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE));
        }
        assertThat(roleService.createRole("Gast " + suffix, Set.of())).isNotEqualTo(id);
        assertThat(roles.findById(id).orElseThrow().getName()).isEqualTo("Gäste " + suffix);
    }

    @Test // the database constraint holds even when the service check is bypassed
    void constraint_rejectsTheSameKey() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        roles.saveAndFlush(new Role("Küche " + suffix, Set.of()));

        assertThatThrownBy(() -> roles.saveAndFlush(new Role("KUCHE " + suffix, Set.of())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test // N1: names differing by characters a collation may ignore or equate are different names everywhere
    void namesDifferingByIgnorableCharacters_areDifferent() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String[] names = {"lukasz", "\u0142ukasz", "jorg", "j\u00F8rg", "dura", "\u0111ura", "ab", "a\u200Bb",
            "a\u00ADb", "\u304B", "\u304C"};
        for (String name : names) {
            roleService.createRole(name + " " + suffix, Set.of());
        }
        assertThat(roles.findAll()).filteredOn(role -> role.getName().endsWith(suffix)).hasSize(names.length);
    }

    @Test // N1: a name too long for its column or its key is a field error, never a database error
    void tooLongName_isFieldError() {
        for (String name : new String[] {"x".repeat(Role.NAME_MAX_LENGTH + 1), "\uFDFA".repeat(15)}) {
            assertThatThrownBy(() -> roleService.createRole(name, Set.of()))
                    .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                            .containsExactly(new FieldViolation(RoleService.NAME_FIELD,
                                    ErrorCodes.FIELD_NAME_TOO_LONG)));
        }
        String longest = UUID.randomUUID() + "x".repeat(Role.NAME_MAX_LENGTH - UUID.randomUUID().toString().length());
        assertThat(roles.findById(roleService.createRole(longest, Set.of())).orElseThrow().getName())
                .isEqualTo(longest);
    }

    @Test
    void blankName_isRefused() {
        assertThatThrownBy(() -> roleService.createRole("  ", Set.of())).isInstanceOf(ValidationException.class);
    }
}
