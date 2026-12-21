package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.StartupAttempts;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * First start (runs at every start, changes only what is missing):
 * <ul>
 *   <li>Q-SEC-6, Q-I18N-7: creates the shipped roles that do not exist yet, named in the installation language.</li>
 *   <li>Q-SEC-8: when no user exists, creates the administrator from {@code GROCMAN_ADMIN_USERNAME} (default
 *       {@code admin}) and {@code GROCMAN_ADMIN_PASSWORD}, who must change the password at the first sign-in. Without
 *       a valid password the start fails; a password is never generated or logged. Once a user exists, both
 *       variables are ignored.</li>
 * </ul>
 * Instances starting at once on an empty database are separated by the unique constraints of roles and user names;
 * a loser repeats its attempt ({@link StartupAttempts}) and then finds what the winner created.
 */
@Service
public class SecurityBootstrap {

    static final String USERNAME_VARIABLE = "GROCMAN_ADMIN_USERNAME";
    static final String PASSWORD_VARIABLE = "GROCMAN_ADMIN_PASSWORD";
    private static final Logger LOG = LoggerFactory.getLogger(SecurityBootstrap.class);

    private final RoleRepository roles;
    private final UserAccountRepository users;
    private final UserAccountService accounts;
    private final InstallationLanguage installationLanguage;
    private final String adminUsername;
    private final String adminPassword;
    private final StartupAttempts attempts;

    SecurityBootstrap(RoleRepository roles, UserAccountRepository users, UserAccountService accounts,
            InstallationLanguage installationLanguage, @Value("${grocman.admin.username}") String adminUsername,
            @Value("${grocman.admin.password}") String adminPassword, PlatformTransactionManager transactionManager) {
        this.roles = roles;
        this.users = users;
        this.accounts = accounts;
        this.installationLanguage = installationLanguage;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
        this.attempts = new StartupAttempts(transactionManager);
    }

    /**
     * @throws IllegalStateException when the administrator must be created but cannot be, or when roles and
     *     administrator are neither there nor could be created (see {@link StartupAttempts})
     */
    public void initialize() {
        attempts.run("the shipped roles and the first administrator", this::createMissing);
    }

    private void createMissing() {
        createMissingShippedRoles();
        if (users.count() == 0) {
            createAdministrator();
        }
    }

    private void createMissingShippedRoles() {
        for (SystemRole key : SystemRole.values()) {
            if (roles.findBySystemKey(key).isEmpty()) {
                roles.save(Role.shipped(key, installationLanguage.text(key.textKey())));
                LOG.info("Created the shipped role {}", key);
            }
        }
    }

    private void createAdministrator() {
        if (!Usernames.isValid(adminUsername)) {
            throw startFailure(USERNAME_VARIABLE + " '" + adminUsername + "' is not a valid user name: "
                    + Usernames.MIN_LENGTH + " to " + Usernames.MAX_LENGTH
                    + " characters, letters that reduce to a-z (ä, é: yes; ø, Cyrillic: no), digits and . _ - @ (default admin).");
        }
        if (adminPassword.isEmpty()) {
            throw startFailure("No user exists and " + PASSWORD_VARIABLE + " is not set: set it to the initial "
                    + "password of the administrator '" + adminUsername + "', who must change it at the first sign-in.");
        }
        long administratorRole = roles.findBySystemKey(SystemRole.ADMINISTRATOR).orElseThrow().getId();
        try {
            accounts.createUser(new NewUserAccount(adminUsername, adminUsername, null,
                    installationLanguage.locale().toLanguageTag(), Set.of(administratorRole), adminPassword, true));
        } catch (ValidationException invalid) {
            throw startFailure(PASSWORD_VARIABLE + " breaks the password rules (" + codes(invalid) + "): at least "
                    + PasswordPolicy.MIN_LENGTH + " characters, at most " + PasswordPolicy.MAX_BYTES
                    + " bytes in UTF-8, not equal to the user name.");
        }
        LOG.info("Created the administrator '{}' from {}; the password must be changed at the first sign-in",
                adminUsername, PASSWORD_VARIABLE);
    }

    private static String codes(ValidationException invalid) {
        return invalid.getViolations().stream().map(FieldViolation::code).collect(Collectors.joining(", "));
    }

    private static IllegalStateException startFailure(String message) {
        LOG.error("Cannot create the first administrator: {}", message);
        return new IllegalStateException(message);
    }
}
