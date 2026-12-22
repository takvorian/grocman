package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.security.persistence.PairingCodeRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Signing the app in from a QR code of the web profile (A01.1, D5, Q-SEC-3).
 *
 * <ul>
 *   <li>A user signed in on the web creates a code for the own account: {@value AccessTokenSecrets#PAIRING_PREFIX} plus
 *       256 random bits, valid for {@link #VALIDITY}, stored only as SHA-256 hash and returned once. A new code
 *       replaces the user's earlier ones; expired codes of all users are removed at the same time.</li>
 *   <li>The app redeems the code once for a personal access token without expiry, exactly like the token sign-in
 *       ({@code POST /auth/tokens}); of concurrent redeems of one code exactly one succeeds. Malformed, unknown, used and expired codes and codes of inactive users all end in
 *       the same {@link PairingCodeInvalidException}. A code is never logged.</li>
 * </ul>
 */
@Service
public class PairingService {

    /** How long a pairing code can be redeemed. */
    public static final Duration VALIDITY = Duration.ofMinutes(5);

    private final PairingCodeRepository codes;
    private final UserAccountRepository users;
    private final AccessTokenService accessTokens;
    private final UserAccountService accounts;
    private final Clock clock;

    PairingService(PairingCodeRepository codes, UserAccountRepository users, AccessTokenService accessTokens,
            UserAccountService accounts, Clock clock) {
        this.codes = codes;
        this.users = users;
        this.accessTokens = accessTokens;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * A new pairing code for the user; the caller makes sure that this happens in a web session, never with a token.
     * The user row is locked first, like every change that ends the user's sessions and deletes the codes: a code is
     * created either before such a change (which then deletes it) or after it, when the generation of the session no
     * longer matches.
     *
     * @param sessionGeneration the generation of the web session the request came with
     * @throws SessionEndedException 401 when the session was ended while the request ran
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public IssuedPairingCode create(long userId, int sessionGeneration) {
        users.findForUpdateById(userId).filter(UserAccountService::canUseWebSessions)
                .filter(user -> user.getSessionGeneration() == sessionGeneration)
                .orElseThrow(SessionEndedException::new);
        Instant now = clock.instant();
        codes.deleteExpired(now);
        codes.deleteByUserAccountId(userId);
        String code = AccessTokenSecrets.generatePairingCode();
        Instant expiresAt = TimePrecision.toStored(now.plus(VALIDITY));
        codes.save(new PairingCode(userId, AccessTokenSecrets.hash(code), expiresAt));
        return new IssuedPairingCode(code, expiresAt);
    }

    /**
     * Redeems a pairing code for a token named after the device. A user who must change the password gets a token
     * too; it opens only what a session in that state opens (W01.3).
     *
     * @throws ValidationException 400 when the device name is not a valid name (checked before the code is consumed)
     * @throws PairingCodeInvalidException 401 for any code that cannot be redeemed
     */
    // Exactly once does not depend on the isolation: the delete takes the row lock, and only one transaction deletes
    // the row. The isolation decides the loser's answer: under READ_COMMITTED its delete finds the row gone (0 rows)
    // and it answers 401, as the specification wants. Under MariaDB's REPEATABLE READ it would fail with a snapshot
    // conflict, which is no ConcurrencyFailureException and would end as 409; hence the check that the method runs in
    // a READ_COMMITTED transaction of its own. Deadlocks and lock timeouts (ConcurrencyFailureException) count as
    // "not consumed" in consume and answer 401 too.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public IssuedAccessToken redeem(String code, String deviceName) {
        ReadCommitted.require("Redeeming a pairing code (A01.1)");
        String name = AccessTokenService.validDeviceName(deviceName);
        Instant now = clock.instant();
        Optional<PairingCode> found = AccessTokenSecrets.isWellFormedPairingCode(code)
                ? codes.findByCodeHash(AccessTokenSecrets.hash(code)).filter(pairing -> !pairing.isExpired(now))
                : Optional.empty();
        if (found.isEmpty() || !consume(found.get())) {
            throw new PairingCodeInvalidException();
        }
        long userId = found.get().getUserAccountId();
        if (accounts.findActiveUser(userId).isEmpty()) {
            throw new PairingCodeInvalidException();
        }
        return accessTokens.issueDeviceToken(userId, name);
    }

    /** Removes every code of the user (user administration: deleting a user). Joins the caller's transaction. */
    @Transactional
    public void deleteAllOf(long userId) {
        codes.deleteByUserAccountId(userId);
    }

    /** Whether this call consumed the code; a concurrent redeem that got there first makes it false. */
    private boolean consume(PairingCode pairing) {
        try {
            return codes.consume(pairing.getId()) == 1;
        } catch (ConcurrencyFailureException redeemedConcurrently) {
            return false;
        }
    }
}
