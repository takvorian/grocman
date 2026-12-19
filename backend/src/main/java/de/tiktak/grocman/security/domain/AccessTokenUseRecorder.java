package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.AccessTokenRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records "last used" of an access token (Q-SEC-3) in a short transaction of its own, by loading and saving the entity
 * (no bulk update, so the audit columns and the version stay right). Only {@link AccessTokenService} calls it, outside
 * any transaction, and handles its failures.
 */
@Service
class AccessTokenUseRecorder {

    private final AccessTokenRepository tokens;

    AccessTokenUseRecorder(AccessTokenRepository tokens) {
        this.tokens = tokens;
    }

    /**
     * Records the use unless another request recorded one within {@link AccessToken#LAST_USE_INTERVAL} meanwhile or
     * the token is gone.
     *
     * @throws org.springframework.dao.OptimisticLockingFailureException at commit, when a concurrent request recorded
     *     the use of the same token first
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordUse(long tokenId, Instant now) {
        tokens.findById(tokenId).filter(token -> token.isLastUseDue(now)).ifPresent(token -> token.recordUse(now));
    }
}
