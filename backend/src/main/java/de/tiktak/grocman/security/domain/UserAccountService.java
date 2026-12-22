package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Users: loading the signed-in user, own profile and password (API-AUTH, W23.5), creating users (Q-SEC-8, W24.1).
 */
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
    /** Fields of {@link ProfileChanges}. */
    public static final String DISPLAY_NAME_FIELD = "displayName";
    public static final String EMAIL_FIELD = "email";
    public static final String LANGUAGE_FIELD = "language";

    /** Unique constraint of {@code user_account.normalized_username} (Liquibase). */
    static final String USERNAME_CONSTRAINT = "uk_user_account_normalized_username";

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final LoginStateRepository loginStates;
    private final CredentialService credentials;
    private final PasswordEncoder encoder;
    private final MessageResolver messages;
    private final PairingCodeRepository pairingCodes;
    private final TransactionOperations transactions;

    UserAccountService(UserAccountRepository users, RoleRepository roles, LoginStateRepository loginStates,
            CredentialService credentials, PasswordEncoder encoder, MessageResolver messages,
            PairingCodeRepository pairingCodes, TransactionOperations transactions) {
        this.users = users;
        this.roles = roles;
        this.loginStates = loginStates;
        this.credentials = credentials;
        this.encoder = encoder;
        this.messages = messages;
        this.pairingCodes = pairingCodes;
        this.transactions = transactions;
    }

    /**
     * The user for the current request with fresh permissions; empty when the user no longer exists or is inactive
     * (their session is then rejected).
     */
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> findActiveUser(long userId) {
        return users.findWithPermissionsById(userId).filter(UserAccount::isActive)
                .map(UserAccountService::authenticated);
    }

    /**
     * The user of a web session with fresh permissions; empty when the user no longer exists, is inactive, has no
     * password (W24.1: a technical user signs in only with tokens) or the session carries an older generation than the
     * user ({@link UserAccount#endSessions()}). This rejects the session at the next request even when deleting the
     * session rows afterwards failed.
     *
     * @param sessionGeneration the generation the session was started with ({@link #sessionGeneration(long)})
     */
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> findSessionUser(long userId, int sessionGeneration) {
        return users.findWithPermissionsById(userId).filter(UserAccountService::canUseWebSessions)
                .filter(user -> user.getSessionGeneration() == sessionGeneration)
                .map(UserAccountService::authenticated);
    }

    /** The generation a new web session of the user starts with; 0 for an unknown user (it is rejected anyway). */
    @Transactional(readOnly = true)
    public int sessionGeneration(long userId) {
        return users.findById(userId).map(UserAccount::getSessionGeneration).orElse(0);
    }

    /** Active and with a password: a web session of this user may be used. */
    static boolean canUseWebSessions(UserAccount user) {
        return user.isActive() && user.hasPassword();
    }

    private static AuthenticatedUser authenticated(UserAccount user) {
        return new AuthenticatedUser(user.getId(), user.getUsername(), user.effectivePermissions(),
                user.isMustChangePassword());
    }

    /** @throws NotFoundException when the user does not exist */
    @Transactional(readOnly = true)
    public UserProfile profile(long userId) {
        return UserProfile.of(users.findById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND)));
    }

    /**
     * Changes the own profile (API-AUTH {@code PATCH /me}, W23.5): what is absent stays unchanged.
     *
     * @param requestedVersion the version the client read (API-C-6)
     * @return the changed profile with its new version
     * @throws ValidationException 400: display name cleared or not a valid name ({@link UniqueNames}), blank e-mail
     *     address ({@code null} clears it), language not among {@link MessageResolver#supportedLocales()}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user changed since the client read it
     */
    @Transactional
    public UserProfile updateOwnProfile(long userId, long requestedVersion, ProfileChanges changes) {
        UserAccount user = users.findById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        OptimisticLocking.verify(requestedVersion, user);
        List<FieldViolation> violations = profileViolations(changes);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        applyProfile(user, changes);
        return UserProfile.of(users.saveAndFlush(user));
    }

    /**
     * The rule violations of profile changes, the same for the own profile and the user administration (W23.5,
     * W24.1): display name cleared or not a valid name, blank e-mail address, language without texts.
     */
    List<FieldViolation> profileViolations(ProfileChanges changes) {
        List<FieldViolation> violations = new ArrayList<>();
        changes.displayName().ifPresent(name -> collect(violations, () -> UniqueNames.requireValidName(
                DISPLAY_NAME_FIELD, name == null ? "" : name, UserAccount.DISPLAY_NAME_MAX_LENGTH)));
        changes.email().ifPresent(email -> {
            if (email != null && email.isBlank()) {
                violations.add(new FieldViolation(EMAIL_FIELD, ErrorCodes.FIELD_INVALID));
            }
        });
        changes.language().ifPresent(language -> {
            if (language != null && supportedLanguage(language).isEmpty()) {
                violations.add(new FieldViolation(LANGUAGE_FIELD, ErrorCodes.FIELD_LANGUAGE_NOT_SUPPORTED));
            }
        });
        return violations;
    }

    /** Applies profile changes that {@link #profileViolations} found valid, in their stored form. */
    void applyProfile(UserAccount user, ProfileChanges changes) {
        changes.displayName().ifPresent(name -> user.setDisplayName(UniqueNames.displayName(name)));
        changes.email().ifPresent(email -> user.setEmail(email == null ? null : email.strip()));
        changes.language().ifPresent(language -> user.setLanguage(
                language == null ? null : supportedLanguage(language).orElseThrow()));
    }

    /** The language tag in its normal form ({@code DE} → {@code de}) when texts exist in that language. */
    private Optional<String> supportedLanguage(String tag) {
        String normalized = Locale.forLanguageTag(tag).toLanguageTag();
        return messages.supportedLocales().stream().map(Locale::toLanguageTag).filter(normalized::equals).findFirst();
    }

    private static void collect(List<FieldViolation> violations, Runnable validation) {
        try {
            validation.run();
        } catch (ValidationException invalid) {
            violations.addAll(invalid.getViolations());
        }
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
        return createUser(data, List.of());
    }

    /** {@link #createUser(NewUserAccount)}, reporting {@code furtherViolations} together with its own. */
    @Transactional
    long createUser(NewUserAccount data, List<FieldViolation> furtherViolations) {
        List<FieldViolation> violations = new ArrayList<>(furtherViolations);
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
            throw usernameNotUnique();
        }
        UserAccount user = new UserAccount(data.username(), data.displayName(), userRoles);
        user.setEmail(data.email());
        user.setLanguage(data.language());
        if (data.password() != null) {
            user.setPassword(encoder.encode(data.password()), data.mustChangePassword());
        }
        // Two requests may pass the check above at once: the database's constraint then gives the same answer.
        long id = UniqueViolations.translate(() -> users.saveAndFlush(user), USERNAME_CONSTRAINT,
                UserAccountService::usernameNotUnique).getId();
        loginStates.save(new LoginState(id));
        return id;
    }

    private static ConflictException usernameNotUnique() {
        return ConflictException.onField(USERNAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    /**
     * Changes the own password (API-AUTH {@code PUT /me/password}, W01.3) and clears the forced change. A wrong
     * current password counts as failed sign-in (Q-SEC-4). The user's access tokens stay valid (Q-SEC-3): they are
     * listed and revoked one by one, so that a password change does not sign out every device. Every web session of
     * the user ends ({@link UserAccount#endSessions()}, D15, D22); open pairing codes (A01.1) are deleted in the same
     * transaction, which locks the user row first (the lock order of the administrator paths and
     * {@link PairingService#create}).
     *
     * @return the new session generation: the session that made the change stores it and stays signed in
     * @throws ValidationException 400: current password wrong ({@code WRONG_PASSWORD}), new password breaks
     *     {@link PasswordPolicy} or equals the current one
     * @throws LoginLockedException 429 while the sign-in is locked
     * @throws org.springframework.dao.OptimisticLockingFailureException 409 when the user changed since it was read
     */
    // No transaction around the check: CredentialService records the attempt in a transaction of its own (Q-SEC-4).
    // The user is read once; the password is checked against that state and the change saved with its version, so of
    // parallel changes exactly one wins and the others fail with an optimistic lock (409 CONCURRENT_MODIFICATION).
    public int changeOwnPassword(long userId, String currentPassword, String newPassword) {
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
        Integer generation = transactions.execute(status -> {
            users.findForUpdateById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
            UserAccount saved = users.save(user); // the version read before the check: a change meanwhile is a 409
            saved.endSessions();
            pairingCodes.deleteByUserAccountId(userId);
            return saved.getSessionGeneration();
        });
        return Objects.requireNonNull(generation);
    }
}
