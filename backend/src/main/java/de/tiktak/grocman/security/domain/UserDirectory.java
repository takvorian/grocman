package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Users for other modules: their display names (Q-SEC-10), and a lock for changes of the data that is theirs. */
@Service
public class UserDirectory {

    private final UserAccountRepository users;

    UserDirectory(UserAccountRepository users) {
        this.users = users;
    }

    /** The display names by user id; users that no longer exist are missing. */
    @Transactional(readOnly = true)
    public Map<Long, String> find(Collection<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : users.findAllById(Set.copyOf(userIds)).stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getDisplayName));
    }

    /**
     * Locks the user until the end of the caller's transaction. Deleting a user takes the same lock first, so whoever
     * holds it changes records that go with the user without ever running into a deadlock with that deletion. Take it
     * before any other lock.
     *
     * @return whether the user still exists
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lock(long userId) {
        return users.findForUpdateById(userId).isPresent();
    }
}
