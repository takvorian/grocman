package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.EnumSet;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** First start of the shared test database: shipped roles and the bootstrap administrator. */
@IntegrationTest
@Transactional
class SecurityBootstrapIT {

    @Autowired
    private RoleRepository roles;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private SecurityBootstrap bootstrap;

    @Test // Q-SEC-6, Q-I18N-7, D4: the four shipped roles in the installation language (en) with their permissions
    void shippedRoles_exist() {
        Map<SystemRole, String> names = Map.of(SystemRole.ADMINISTRATOR, "Administrator", SystemRole.HOUSEHOLD,
                "Household", SystemRole.READ_ONLY, "Read only", SystemRole.API_CLIENT, "API client");

        names.forEach((key, name) -> {
            Role role = roles.findBySystemKey(key).orElseThrow();
            assertThat(role.getName()).isEqualTo(name);
            assertThat(role.effectivePermissions()).isEqualTo(key.defaultPermissions());
            assertThat(role.getCreatedBy()).as("created by the system (Q-SEC-10)").isNull();
        });
        assertThat(roles.findBySystemKey(SystemRole.HOUSEHOLD).orElseThrow().effectivePermissions())
                .doesNotContain(Permission.MASTERDATA_WRITE, Permission.SETTINGS_ADMIN, Permission.USER_ADMIN)
                .hasSize(Permission.values().length - 3);
        assertThat(roles.findBySystemKey(SystemRole.ADMINISTRATOR).orElseThrow().effectivePermissions())
                .isEqualTo(EnumSet.allOf(Permission.class));
    }

    @Test // Q-SEC-8: the administrator from the configuration, with a pending password change
    void bootstrapAdministrator_exists() {
        UserAccount admin = users.findByNormalizedUsername(TestUsers.BOOTSTRAP_ADMIN_USERNAME).orElseThrow();

        assertThat(admin.isMustChangePassword()).isTrue();
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.getLanguage()).contains("en");
        assertThat(admin.getRoles()).extracting(role -> role.getSystemKey().orElseThrow())
                .containsExactly(SystemRole.ADMINISTRATOR);
        assertThat(admin.getPasswordHash()).hasValueSatisfying(hash -> assertThat(hash).startsWith("{bcrypt}")
                .doesNotContain(TestUsers.BOOTSTRAP_ADMIN_PASSWORD));
        assertThat(admin.getCreatedBy()).as("created by the system (Q-SEC-10)").isNull();
    }

    @Test // Q-SEC-8: later starts change nothing once users exist
    @Transactional(propagation = Propagation.NOT_SUPPORTED) // like the start: the bootstrap opens its own transactions
    void secondStart_changesNothing() {
        long userCount = users.count();
        long roleCount = roles.count();

        bootstrap.initialize();

        assertThat(users.count()).isEqualTo(userCount);
        assertThat(roles.count()).isEqualTo(roleCount);
    }
}
