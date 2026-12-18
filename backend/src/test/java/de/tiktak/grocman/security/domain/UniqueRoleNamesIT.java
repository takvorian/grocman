package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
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

    @Test
    void blankName_isRefused() {
        assertThatThrownBy(() -> roleService.createRole("  ", Set.of())).isInstanceOf(ValidationException.class);
    }
}
