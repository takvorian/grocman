package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.security.persistence.UserAccountRow;
import de.tiktak.grocman.security.persistence.UserAccountSearch;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The user administration (W24.1, W24.2, W24.4, API-AUTH {@code /users}): users, their passwords and their access
 * tokens. The web sessions of a user are ended by the caller after the change (they live in Spring Session, which
 * writes in transactions of its own); until then a session of a deleted or deactivated user is rejected anyway.
 *
 * <ul>
 *   <li>The user name cannot be changed: it is the sign-in identity, also of the app and of the lock-out.</li>
 *   <li>A password set by an administrator must be changed at the next sign-in; the administrator never needs the
 *       old one. Without password the user is a technical user: no sign-in with a password anywhere, only access
 *       tokens an administrator created.</li>
 *   <li>W24.4 ({@link AdministratorGuard}): no change leaves the installation without an active administrator who can
 *       sign in with a password.</li>
 * </ul>
 */
@Service
public class UserAdministrationService {

    /** Field of the roles. */
    public static final String ROLE_IDS_FIELD = UserAccountService.ROLE_IDS_FIELD;
    /** Field of the password set by an administrator. */
    public static final String PASSWORD_FIELD = UserAccountService.PASSWORD_FIELD;
    /** Sort property of the user name, by its comparison key (case does not matter). */
    public static final String SORT_USERNAME = UserAccountSearch.USERNAME;
    /** Sort property of the last sign-in; users who never signed in count as the earliest. */
    public static final String SORT_LAST_LOGIN_AT = UserAccountSearch.LAST_LOGIN_AT;

    private static final Logger LOG = LoggerFactory.getLogger(UserAdministrationService.class);

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final LoginStateRepository loginStates;
    private final UserAccountService accounts;
    private final AccessTokenService accessTokens;
    private final PairingService pairing;
    private final AdministratorGuard administrators;
    private final PasswordEncoder encoder;

    UserAdministrationService(UserAccountRepository users, RoleRepository roles, LoginStateRepository loginStates,
            UserAccountService accounts, AccessTokenService accessTokens, PairingService pairing,
            AdministratorGuard administrators, PasswordEncoder encoder) {
        this.users = users;
        this.roles = roles;
        this.loginStates = loginStates;
        this.accounts = accounts;
        this.accessTokens = accessTokens;
        this.pairing = pairing;
        this.administrators = administrators;
        this.encoder = encoder;
    }

    /**
     * One page of users.
     *
     * @param text part of the user name, display name or e-mail address (see {@link UserAccountSearch#search})
     * @param active only active or only inactive users; {@code null} for all
     * @param roleIds only users holding at least one of these roles (W24.1); empty for all
     */
    @Transactional(readOnly = true)
    public Page<ManagedUser> list(@Nullable String text, @Nullable Boolean active, Collection<Long> roleIds,
            Pageable pageable) {
        Page<UserAccountRow> rows = users.search(text, active, roleIds, pageable);
        List<Long> ids = rows.map(row -> row.user().getId()).toList();
        if (!ids.isEmpty()) {
            users.findWithRolesByIdIn(ids); // initialises the roles of the page's users in one query
        }
        return rows.map(row -> ManagedUser.of(row.user(), row.lastLoginAt()));
    }

    /** @throws NotFoundException 404 when the user does not exist */
    @Transactional(readOnly = true)
    public ManagedUser get(long userId) {
        return managed(find(userId));
    }

    /**
     * Creates a user (W24.1), active, with a login state.
     *
     * @throws ValidationException 400: user name, display name, e-mail address, language, roles or password break
     *     their rules
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE} when the user name is taken (ignoring case and accents)
     */
    @Transactional
    public ManagedUser create(NewManagedUser data) {
        List<FieldViolation> violations = accounts.profileViolations(new ProfileChanges(Patch.of(data.displayName()),
                Patch.ofNullable(data.email()), Patch.ofNullable(data.language())));
        long id = accounts.createUser(new NewUserAccount(data.username(), data.displayName(), data.email(),
                data.language(), data.roleIds(), data.password(), true), violations);
        UserAccount user = find(id);
        accounts.applyProfile(user, new ProfileChanges(Patch.of(data.displayName()), Patch.ofNullable(data.email()),
                Patch.ofNullable(data.language())));
        return managed(users.saveAndFlush(user));
    }

    /**
     * Changes a user (W24.1, W24.4). Deactivating deletes the user's open pairing codes; the caller ends the web
     * sessions.
     *
     * @param requestedVersion the version the client read (API-C-6)
     * @throws ValidationException 400: profile rules as for the own profile, no or an unknown role
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user changed since the client read it
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code LAST_ADMINISTRATOR}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagedUser update(long userId, long requestedVersion, UserChanges changes) {
        UserAccount user = findForUpdate(userId);
        OptimisticLocking.verify(requestedVersion, user);
        List<FieldViolation> violations = new ArrayList<>(accounts.profileViolations(changes.profile()));
        Optional<Set<Role>> newRoles = resolveRoles(changes.roleIds(), violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        boolean administrator = administrators.lockIfAdministrator(user);
        accounts.applyProfile(user, changes.profile());
        newRoles.ifPresent(user::setRoles);
        boolean wasActive = user.isActive();
        changes.active().ifPresent(active -> user.setActive(Boolean.TRUE.equals(active)));
        if (wasActive && !user.isActive()) {
            endSessionsAndPairing(user);
        }
        if (administrator && !user.isSignInAdministrator()) {
            administrators.requireAdministratorLeft();
        }
        return managed(users.saveAndFlush(user));
    }

    /**
     * Sets the password of a user (W24.1): {@link PasswordPolicy} applies, the user must change it at the next sign-in.
     * The user's open pairing codes are deleted; the caller ends the user's web sessions; access tokens stay valid (as
     * after an own password change, D15).
     *
     * @throws ValidationException 400 when the password breaks {@link PasswordPolicy}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user changed since the client read it
     */
    @Transactional
    public ManagedUser setPassword(long userId, long requestedVersion, String password) {
        UserAccount user = findForUpdate(userId);
        OptimisticLocking.verify(requestedVersion, user);
        List<FieldViolation> violations = PasswordPolicy.check(PASSWORD_FIELD, password, user.getUsername());
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        user.setPassword(encoder.encode(password), true);
        endSessionsAndPairing(user);
        ManagedUser changed = managed(users.saveAndFlush(user));
        LOG.info("Password of user {} set by the user administration", userId);
        return changed;
    }

    /**
     * Removes the password (W24.1): the user becomes a technical user who works only with access tokens. The user's
     * open pairing codes are deleted; the caller ends the user's web sessions (a session of a user without password
     * is rejected anyway, {@link UserAccountService#findSessionUser}).
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user changed since the client read it
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code LAST_ADMINISTRATOR}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ManagedUser removePassword(long userId, long requestedVersion) {
        UserAccount user = findForUpdate(userId);
        OptimisticLocking.verify(requestedVersion, user);
        boolean administrator = administrators.lockIfAdministrator(user);
        user.setPassword(null, false);
        endSessionsAndPairing(user);
        if (administrator) {
            administrators.requireAdministratorLeft();
        }
        ManagedUser changed = managed(users.saveAndFlush(user));
        LOG.info("Password of user {} removed by the user administration", userId);
        return changed;
    }

    /**
     * Deletes a user with the user's access tokens, pairing codes and login state, in one transaction. Audit columns
     * of other records keep the id of the deleted user. The caller ends the user's web sessions.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when the user changed since the client read it
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code LAST_ADMINISTRATOR}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long userId, long requestedVersion) {
        UserAccount user = findForUpdate(userId);
        OptimisticLocking.verify(requestedVersion, user);
        boolean administrator = administrators.lockIfAdministrator(user);
        accessTokens.revokeAllOf(userId);
        pairing.deleteAllOf(userId);
        loginStates.findByUserAccountId(userId).ifPresent(loginStates::delete);
        users.delete(user);
        if (administrator) {
            administrators.requireAdministratorLeft();
        }
        users.flush();
        LOG.info("User {} deleted by the user administration", userId);
    }

    /** The access tokens of a user (W24.2), expired ones included. */
    @Transactional(readOnly = true)
    public Page<AccessTokenInfo> listTokens(long userId, Pageable pageable) {
        find(userId);
        return accessTokens.listOwn(userId, null, pageable);
    }

    /**
     * Creates an access token for a user (W24.2), also for an inactive or a technical user; it authenticates only while
     * the user is active. The caller makes sure that this happens in a web session, never with a token.
     *
     * @throws ValidationException 400 for an invalid name or an expiry that is not in the future
     */
    @Transactional
    public IssuedAccessToken createToken(long userId, String name, @Nullable Instant expiresAt) {
        find(userId);
        return accessTokens.createOwn(userId, name, expiresAt);
    }

    /**
     * Revokes an access token of a user (W24.2); needs no version (D14).
     *
     * @throws NotFoundException 404 when the user has no token with this id
     */
    @Transactional
    public void revokeToken(long userId, long tokenId) {
        accessTokens.revokeOwn(userId, tokenId);
    }

    private Optional<Set<Role>> resolveRoles(Patch<Set<Long>> roleIds, List<FieldViolation> violations) {
        if (!roleIds.isPresent()) {
            return Optional.empty();
        }
        Set<Long> ids = roleIds.value();
        if (ids == null || ids.isEmpty()) {
            violations.add(new FieldViolation(ROLE_IDS_FIELD, ErrorCodes.FIELD_REQUIRED));
            return Optional.empty();
        }
        Map<Long, Role> found = roles.findAllById(ids).stream()
                .collect(Collectors.toMap(Role::getId, Function.identity()));
        if (found.size() != ids.size()) {
            violations.add(new FieldViolation(ROLE_IDS_FIELD, ErrorCodes.FIELD_INVALID));
            return Optional.empty();
        }
        return Optional.of(new HashSet<>(found.values()));
    }

    /** Locks the user row first (lock order: user row, then the administrator role; see {@link PairingService}). */
    private UserAccount findForUpdate(long userId) {
        return users.findForUpdateById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    /** Ends the user's web sessions at their next request and deletes the open pairing codes (A01.1). */
    private void endSessionsAndPairing(UserAccount user) {
        user.endSessions();
        pairing.deleteAllOf(user.getId());
    }

    private UserAccount find(long userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private ManagedUser managed(UserAccount user) {
        Instant lastLoginAt = loginStates.findByUserAccountId(user.getId()).flatMap(LoginState::getLastLoginAt)
                .orElse(null);
        return ManagedUser.of(user, lastLoginAt);
    }
}
