package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

/**
 * M1-B0 (4), D11: when only the database catches a race for a name (the check before saving passed in both requests),
 * the losing request gets the error of the check. The race itself is exercised in {@code ParallelNamesIT}.
 */
class UniqueNameRaceTest {

    private static final long ROLE_ID = 1L;
    private static final String OTHER_CONSTRAINT = "fk_something_else";

    private final RoleRepository roles = mock(RoleRepository.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final RoleService roleService = new RoleService(roles);
    private final UserAccountService userService = new UserAccountService(users, roles,
            mock(LoginStateRepository.class), mock(CredentialService.class), mock(PasswordEncoder.class),
            mock(MessageResolver.class), mock(PairingCodeRepository.class), mock(TransactionOperations.class));

    @Test // W24.3
    void createdRole_isNameNotUnique() {
        when(roles.saveAndFlush(any())).thenThrow(rejectedBy(RoleService.NAME_CONSTRAINT));

        assertNameNotUnique(RoleService.NAME_FIELD, () -> roleService.createRole("Race", Set.of()));
    }

    @Test // W24.3
    void renamedRole_isNameNotUnique() {
        existingRole();
        when(roles.saveAndFlush(any())).thenThrow(rejectedBy(RoleService.NAME_CONSTRAINT));

        assertNameNotUnique(RoleService.NAME_FIELD, () -> roleService.update(ROLE_ID, 0,
                new RoleChanges(Patch.of("Race"), Patch.absent())));
    }

    @Test // W24.1
    void createdUser_isNameNotUnique() {
        Role role = existingRole();
        when(roles.findAllById(any())).thenReturn(List.of(role));
        when(users.saveAndFlush(any())).thenThrow(rejectedBy(UserAccountService.USERNAME_CONSTRAINT));

        assertNameNotUnique(UserAccountService.USERNAME_FIELD, () -> userService.createUser(newUser()));
    }

    @Test
    void otherRejections_arePassedOn() {
        Role role = existingRole();
        when(roles.findAllById(any())).thenReturn(List.of(role));
        when(roles.saveAndFlush(any())).thenThrow(rejectedBy(OTHER_CONSTRAINT));
        when(users.saveAndFlush(any())).thenThrow(rejectedBy(OTHER_CONSTRAINT));

        assertThatThrownBy(() -> roleService.createRole("Race", Set.of()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> userService.createUser(newUser()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Role existingRole() {
        Role role = new Role("Before", Set.of());
        ReflectionTestUtils.setField(role, "id", ROLE_ID);
        ReflectionTestUtils.setField(role, "version", 0L);
        when(roles.findById(ROLE_ID)).thenReturn(Optional.of(role));
        return role;
    }

    private static NewUserAccount newUser() {
        return new NewUserAccount("race", "Race", null, null, Set.of(ROLE_ID), null, false);
    }

    private static void assertNameNotUnique(String field, ThrowingCallable change) {
        assertThatThrownBy(change).isInstanceOfSatisfying(ConflictException.class, conflict -> {
            assertThat(conflict.getCode()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
            assertThat(conflict.getFieldViolations()).containsExactly(
                    new FieldViolation(field, ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        });
    }

    /** As H2 reports it: upper case, with schema and index suffix. */
    private static DataIntegrityViolationException rejectedBy(String constraint) {
        return new DataIntegrityViolationException("rejected", new ConstraintViolationException("rejected",
                new SQLException("rejected", "23505"), "PUBLIC." + constraint.toUpperCase(Locale.ROOT) + "_INDEX_1"));
    }
}
