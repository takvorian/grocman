package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.sql.Connection;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * W24.4: the last administrator who can sign in ({@link UserAccount#isSignInAdministrator()}) can neither be deleted,
 * deactivated, demoted nor lose the password. Also under concurrency:
 * <ol>
 *   <li>before changing a user who is such an administrator, {@link #lockIfAdministrator} locks the administrator
 *       role, so that all changes that could remove an administrator run one after the other;</li>
 *   <li>after the change {@link #requireAdministratorLeft} flushes it and counts the remaining administrators; with
 *       none left the transaction fails with 422 {@code LAST_ADMINISTRATOR} and is rolled back.</li>
 * </ol>
 * The count must see what concurrent transactions committed while this one waited for the lock: callers run with
 * isolation {@code READ_COMMITTED}. MariaDB defaults to {@code REPEATABLE READ}, which counts from the snapshot taken
 * before the lock, so two administrators removing each other would both succeed and leave none. Spring ignores the
 * isolation of a {@code @Transactional} method that joins a transaction the caller already holds, so the guard
 * refuses to run in any transaction that was not started as {@code READ_COMMITTED} ({@link IllegalStateException}).
 */
@Component
class AdministratorGuard {

    private final RoleRepository roles;
    private final UserAccountRepository users;

    AdministratorGuard(RoleRepository roles, UserAccountRepository users) {
        this.roles = roles;
        this.users = users;
    }

    /**
     * Locks the administrator role when {@code user} is an administrator who can sign in.
     *
     * @return whether {@code user} is such an administrator
     */
    boolean lockIfAdministrator(UserAccount user) {
        requireReadCommitted();
        if (!user.isSignInAdministrator()) {
            return false;
        }
        roles.findForUpdateBySystemKey(SystemRole.ADMINISTRATOR)
                .orElseThrow(() -> new IllegalStateException("Missing shipped role " + SystemRole.ADMINISTRATOR));
        return true;
    }

    /** @throws IllegalStateException when the current transaction was not started with {@code READ_COMMITTED} */
    static void requireReadCommitted() {
        Integer isolation = TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        if (!TransactionSynchronizationManager.isActualTransactionActive() || isolation == null
                || isolation != Connection.TRANSACTION_READ_COMMITTED) {
            throw new IllegalStateException("The last-administrator check (W24.4) needs a transaction of its own with "
                    + "isolation READ_COMMITTED; it was called inside a transaction with another isolation");
        }
    }

    /** @throws BusinessRuleException 422 {@code LAST_ADMINISTRATOR} when no administrator who can sign in is left */
    void requireAdministratorLeft() {
        users.flush();
        if (users.countSignInCapableHolders(SystemRole.ADMINISTRATOR) == 0) {
            throw new BusinessRuleException(ErrorCodes.LAST_ADMINISTRATOR);
        }
    }
}
