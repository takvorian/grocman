package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.GrocmanApplication;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.UUID;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Start of the application on an empty database (Q-SEC-8, Q-I18N-7): each case gets an H2 database of its own, so the
 * bootstrap really runs. Not an {@code *IT}: H2 only, the database-specific part is covered by the integration tests.
 */
class SecurityBootstrapStartTest {

    @Test // Q-SEC-8: no user and no password: the start fails with a clear message, no password is generated
    void missingPassword_failsTheStart() {
        assertThatThrownBy(() -> start("", "en").close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GROCMAN_ADMIN_PASSWORD is not set");
    }

    @Test // Q-SEC-8: a password that breaks the rules fails the start
    void invalidPassword_failsTheStart() {
        assertThatThrownBy(() -> start("tiny7", "en").close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GROCMAN_ADMIN_PASSWORD breaks the password rules (PASSWORD_TOO_SHORT)")
                .extracting(Throwable::getMessage, InstanceOfAssertFactories.STRING).doesNotContain("tiny7");
    }

    @Test // Q-SEC-8, Q-I18N-7: first start in German: roles named in German, administrator speaks German
    void firstStart_usesTheInstallationLanguage() {
        try (ConfigurableApplicationContext context = start("first-password", "de")) {
            RoleRepository roles = context.getBean(RoleRepository.class);
            UserAccount admin = context.getBean(UserAccountRepository.class).findByNormalizedUsername("chef")
                    .orElseThrow();

            assertThat(roles.findBySystemKey(SystemRole.HOUSEHOLD).orElseThrow().getName()).isEqualTo("Haushalt");
            assertThat(roles.findBySystemKey(SystemRole.READ_ONLY).orElseThrow().getName()).isEqualTo("Nur lesen");
            assertThat(admin.getUsername()).isEqualTo("Chef");
            assertThat(admin.getLanguage()).contains("de");
            assertThat(admin.isMustChangePassword()).isTrue();
        }
    }

    @Test // Q-SEC-8: the administrator name follows the user name rules
    void invalidAdministratorName_failsTheStart() {
        assertThatThrownBy(() -> start("first-password", "en", "Bjørn").close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GROCMAN_ADMIN_USERNAME 'Bjørn' is not a valid user name");
    }

    @Test // Q-I18N-7: an empty installation language is refused
    void emptyLanguage_failsTheStart() {
        assertThatThrownBy(() -> start("first-password", "").close())
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ConfigurableApplicationContext start(String password, String language) {
        return start(password, language, "Chef");
    }

    private static ConfigurableApplicationContext start(String password, String language, String username) {
        // Profile test: its changelog adds the tables of the test entities. Command-line arguments override the yaml.
        return new SpringApplicationBuilder(GrocmanApplication.class).profiles("test").run("--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:bootstrap-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--grocman.admin.username=" + username,
                "--grocman.admin.password=" + password,
                "--grocman.installation.language=" + language);
    }
}
