package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Personal access tokens (Q-SEC-3, API-AUTH): issue at the app's sign-in, the user's own tokens, and the
 * authentication of bearer requests (API-C-2).
 *
 * <ul>
 *   <li>A token is {@value AccessTokenSecrets#PREFIX} plus 256 random bits; only its SHA-256 hash is stored, the clear
 *       text is returned once ({@link IssuedAccessToken}) and never logged.</li>
 *   <li>A token authenticates as long as it exists, has not expired and its user is active; the user and the
 *       permissions are read fresh for every request, as for a web session.</li>
 *   <li>A password change keeps the tokens of the user valid: they are listed and revoked one by one.</li>
 *   <li>The foreign key from {@code access_token} to {@code user_account} has no cascade: deleting a user must revoke
 *       the user's tokens first ({@link #revokeAllOf(long)}), in the same transaction.</li>
 * </ul>
 */
@Service
public class AccessTokenService {

    /** Field of the device name at the token sign-in. */
    public static final String DEVICE_NAME_FIELD = "deviceName";
    /** Fields of a token created by the user. */
    public static final String NAME_FIELD = "name";
    public static final String EXPIRES_AT_FIELD = "expiresAt";
    /** Properties the list of own tokens can be sorted by. */
    public static final Set<String> SORTABLE_FIELDS = Set.of("name", "createdAt", "lastUsedAt", "expiresAt", "id");

    private static final Logger LOG = LoggerFactory.getLogger(AccessTokenService.class);

    private final AccessTokenRepository tokens;
    private final AccessTokenUseRecorder useRecorder;
    private final CredentialService credentials;
    private final UserAccountService accounts;
    private final Clock clock;

    AccessTokenService(AccessTokenRepository tokens, AccessTokenUseRecorder useRecorder,
            CredentialService credentials, UserAccountService accounts, Clock clock) {
        this.tokens = tokens;
        this.useRecorder = useRecorder;
        this.credentials = credentials;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * The app's sign-in (A01.1): checks user name and password exactly like the web sign-in (lock-out, Q-SEC-4) and
     * issues a token without expiry named after the device. A user who must change the password gets a token too; it
     * opens only what a session in that state opens (W01.3).
     *
     * @throws ValidationException 400 when the device name is not a valid name (checked before the password, so that
     *     it does not count as a failed attempt)
     * @throws InvalidCredentialsException 401 for any wrong input, also for an inactive user
     * @throws LoginLockedException 429 while the sign-in is locked
     */
    // No transaction: CredentialService records the attempt in transactions of its own; saving the token is one more.
    public IssuedAccessToken signIn(String username, String password, String deviceName) {
        String name = validDeviceName(deviceName);
        long userId = credentials.authenticate(username, password);
        return issue(userId, name, null);
    }

    /**
     * A token the user creates for a script (W23.5); the caller makes sure that this happens in a web session, never
     * with a token.
     *
     * @param expiresAt end of validity, {@code null} for none; truncated to the stored precision
     * @throws ValidationException 400 for an invalid name or an expiry that is not in the future
     */
    @Transactional
    public IssuedAccessToken createOwn(long userId, String name, @Nullable Instant expiresAt) {
        String validName = validName(NAME_FIELD, name);
        Instant expiry = TimePrecision.toStored(EXPIRES_AT_FIELD, expiresAt);
        if (expiry != null && !expiry.isAfter(clock.instant())) {
            throw new ValidationException(new FieldViolation(EXPIRES_AT_FIELD, ErrorCodes.FIELD_NOT_IN_FUTURE));
        }
        return issue(userId, validName, expiry);
    }

    /** The user's tokens, expired ones included, never with token or hash. */
    @Transactional(readOnly = true)
    public Page<AccessTokenInfo> listOwn(long userId, @Nullable Long currentTokenId, Pageable pageable) {
        return tokens.findByUserAccountId(userId, pageable).map(token -> AccessTokenInfo.of(token, currentTokenId));
    }

    /**
     * Revokes one of the user's tokens, the one of the current request included (the app's sign-out).
     *
     * @throws NotFoundException 404 when the user has no token with this id
     */
    @Transactional
    public void revokeOwn(long userId, long tokenId) {
        if (tokens.deleteByIdAndUserAccountId(tokenId, userId) == 0) {
            throw new NotFoundException(ErrorCodes.NOT_FOUND);
        }
    }

    /**
     * Revokes every token of the user, for the user administration (deleting a user, signing a user out everywhere).
     * Joins the caller's transaction.
     *
     * @return the number of revoked tokens
     */
    @Transactional
    public int revokeAllOf(long userId) {
        return tokens.deleteByUserAccountId(userId);
    }

    /**
     * Authenticates a bearer request (API-C-2). Unknown, malformed, expired and revoked tokens and tokens of inactive
     * users all end in the same empty result. Records "last used" at most every {@link AccessToken#LAST_USE_INTERVAL};
     * call it outside any transaction.
     *
     * <p>Recording never fails the request: when a concurrent request with the same token recorded the use first, the
     * conflict is expected and ignored; when the database refuses the write (for example while it is briefly read-only
     * or overloaded), the failure is logged at WARN and the request is served, because a missing "last used" is
     * harmless compared with an app that stops working.
     *
     * @param presented the token as sent by the client
     */
    public Optional<AccessTokenAuthentication> authenticate(String presented) {
        if (!AccessTokenSecrets.isWellFormed(presented)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Optional<AccessToken> token = tokens.findByTokenHash(AccessTokenSecrets.hash(presented))
                .filter(found -> !found.isExpired(now));
        Optional<AuthenticatedUser> user = token.flatMap(found -> accounts.findActiveUser(found.getUserAccountId()));
        if (token.isEmpty() || user.isEmpty()) {
            return Optional.empty();
        }
        if (token.get().isLastUseDue(now)) {
            recordUse(token.get().getId(), now);
        }
        return Optional.of(new AccessTokenAuthentication(user.get(), token.get().getId()));
    }

    /** A token without expiry for the app (A01.1), named after the device; the name is already valid. */
    IssuedAccessToken issueDeviceToken(long userId, String validDeviceName) {
        return issue(userId, validDeviceName, null);
    }

    /**
     * The device name of an app sign-in in its stored form.
     *
     * @throws ValidationException 400 on field {@value #DEVICE_NAME_FIELD} when it is not a valid name
     */
    static String validDeviceName(String deviceName) {
        return validName(DEVICE_NAME_FIELD, deviceName);
    }

    private IssuedAccessToken issue(long userId, String name, @Nullable Instant expiresAt) {
        String secret = AccessTokenSecrets.generate();
        AccessToken token = tokens.save(new AccessToken(userId, name, AccessTokenSecrets.hash(secret), expiresAt));
        return new IssuedAccessToken(secret, AccessTokenInfo.of(token, null), userId);
    }

    private static String validName(String field, String name) {
        UniqueNames.requireValidName(field, name, AccessToken.NAME_MAX_LENGTH);
        return UniqueNames.displayName(name);
    }

    private void recordUse(long tokenId, Instant now) {
        try {
            useRecorder.recordUse(tokenId, now);
        } catch (ConcurrencyFailureException recordedConcurrently) {
            LOG.debug("Last use of access token {} was recorded by a concurrent request", tokenId);
        } catch (DataAccessException | TransactionException writeFailed) {
            LOG.warn("Could not record the last use of access token {} ({}); the request is served anyway", tokenId,
                    writeFailed.getClass().getName());
        }
    }
}
