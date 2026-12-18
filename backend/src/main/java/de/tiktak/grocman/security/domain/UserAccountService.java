package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Users: loading the signed-in user, own profile and password (API-AUTH), creating users (Q-SEC-8, W24.1). */
@Service
public class UserAccountService {

    /** Field of the current password in a password change. */
    public static final String CURRENT_PASSWORD_FIELD = "currentPassword";
    /** Field of the new password in a password change. */
    public static final String NEW_PASSWORD_FIELD = "newPassword";
    /** Fields of {@link NewUserAccount}. */
    public static final String USERNAME_FIELD = "username";
    public static final String PASSWORD_FIELD = "password";
    public static final String ROLE_IDS_FIELD = "roleIds";

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final LoginStateRepository loginStates;
    private final CredentialService credentials;
    private final PasswordEncoder encoder;

    UserAccountService(UserAccountRepository users, RoleRepository roles, LoginStateRepository loginStates,
            CredentialService credentials, PasswordEncoder encoder) {
        this.users = users;
        this.roles = roles;
        this.loginStates = loginStates;
        this.credentials = credentials;
        this.encoder = encoder;
    }

    /**
     * The user for the current request with fresh permissions; empty when the user no longer exists or is inactive
     * (their session is then rejected).
     */
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> findActiveUser(long userId) {
        return users.findWithPermissionsById(userId).filter(UserAccount::isActive)
                .map(user -> new AuthenticatedUser(user.getId(), user.getUsername(), user.effectivePermissions(),
                        user.isMustChangePassword()));
    }

    /** @throws NotFoundException when the user does not exist */
    @Transactional(readOnly = true)
    public UserProfile profile(long userId) {
        return UserProfile.of(users.findById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND)));
    }

    /**
     * Creates a user with its login state.
     *
     * @return the id of the new user
     * @throws ValidationException when the user name breaks the rules of {@link Usernames}, no or an unknown role is
     *     given or the password breaks {@link PasswordPolicy}
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} when the user name is taken (ignoring case)
     */
    @Transactional
    public long createUser(NewUserAccount data) {
        List<FieldViolation> violations = new ArrayList<>();
        if (!Usernames.isValid(data.username())) {
            violations.add(new FieldViolation(USERNAME_FIELD, ErrorCodes.FIELD_USERNAME_INVALID, Usernames.MIN_LENGTH,
                    Usernames.MAX_LENGTH));
        }
        Set<Role> userRoles = new HashSet<>(roles.findAllById(data.roleIds()));
        if (data.roleIds().isEmpty() || userRoles.size() != data.roleIds().size()) {
            violations.add(new FieldViolation(ROLE_IDS_FIELD, data.roleIds().isEmpty() ? ErrorCodes.FIELD_REQUIRED
                    : ErrorCodes.FIELD_INVALID));
        }
        if (data.password() != null) {
            violations.addAll(PasswordPolicy.check(PASSWORD_FIELD, data.password(), data.username()));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        if (users.findByNormalizedUsername(Usernames.normalize(data.username())).isPresent()) {
            throw new ConflictException(ErrorCodes.NAME_NOT_UNIQUE);
        }
        UserAccount user = new UserAccount(data.username(), data.displayName(), userRoles);
        user.setEmail(data.email());
        user.setLanguage(data.language());
        if (data.password() != null) {
            user.setPassword(encoder.encode(data.password()), data.mustChangePassword());
        }
        long id = users.saveAndFlush(user).getId();
        loginStates.save(new LoginState(id));
        return id;
    }

    /**
     * Changes the own password (API-AUTH {@code PUT /me/password}, W01.3) and clears the forced change. A wrong
     * current password counts as failed sign-in (Q-SEC-4).
     *
     * @throws ValidationException 400: current password wrong ({@code WRONG_PASSWORD}), new password breaks
     *     {@link PasswordPolicy} or equals the current one
     * @throws LoginLockedException 429 while the sign-in is locked
     * @throws org.springframework.dao.OptimisticLockingFailureException 409 when the user changed since it was read
     */
    // No transaction around the check: CredentialService records the attempt in a transaction of its own (Q-SEC-4).
    // The user is read once; the password is checked against that state and the change saved with its version, so of
    // parallel changes exactly one wins and the others fail with an optimistic lock (409 CONCURRENT_MODIFICATION).
    public void changeOwnPassword(long userId, String currentPassword, String newPassword) {
        UserAccount user = users.findById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        try {
            credentials.verifyPassword(user, currentPassword);
        } catch (InvalidCredentialsException wrongPassword) {
            throw new ValidationException(new FieldViolation(CURRENT_PASSWORD_FIELD, ErrorCodes.FIELD_WRONG_PASSWORD));
        }
        List<FieldViolation> violations = new ArrayList<>(
                PasswordPolicy.check(NEW_PASSWORD_FIELD, newPassword, user.getUsername()));
        if (newPassword.equals(currentPassword)) {
            violations.add(new FieldViolation(NEW_PASSWORD_FIELD, ErrorCodes.FIELD_PASSWORD_UNCHANGED));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        user.setPassword(encoder.encode(newPassword), false);
        users.save(user);
    }
}
