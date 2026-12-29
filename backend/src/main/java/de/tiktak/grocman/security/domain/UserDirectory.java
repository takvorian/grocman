package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Users for other modules, whoever is signed in: their display names (Q-SEC-10), how to reach them, and a lock for
 * changes of the data that is theirs. Not for an endpoint without a check of its own.
 */
@Service
public class UserDirectory {

    private final UserAccountRepository users;

    UserDirectory(UserAccountRepository users) {
        this.users = users;
    }

    /** The display names by user id; users that no longer exist are missing. */
    @Transactional(readOnly = true)
    public Map<Long, String> displayNames(Collection<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : users.findAllById(Set.copyOf(userIds)).stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getDisplayName));
    }

    @Transactional(readOnly = true)
    public Optional<UserContact> contact(long userId) {
        return users.findById(userId).map(UserContact::of);
    }

    /** The users with these ids, active or not, ordered by id; ids that name no user are left out. */
    @Transactional(readOnly = true)
    public List<UserContact> contacts(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : users.findAllById(Set.copyOf(userIds)).stream().map(UserContact::of)
                .sorted(Comparator.comparing(UserContact::id)).toList();
    }

    /** Every user, active or not, ordered by id; for whoever chooses among them. */
    @Transactional(readOnly = true)
    public List<UserContact> allContacts() {
        return users.findAll().stream().map(UserContact::of).sorted(Comparator.comparing(UserContact::id)).toList();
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

    /**
     * Keeps the user from being deleted until the end of the caller's transaction, for a user's own request that adds
     * records which go with them. It waits for whoever holds {@link #lock}, but not for others that only refer to the
     * user, such as a running booking, nor they for it. Take it before any other lock. On H2 (tests, development) it is
     * exclusive among its holders, so H2 shows nothing that depends on sharing it.
     *
     * @return whether the user still exists
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockShared(long userId) {
        return users.findForShareById(userId).isPresent();
    }
}
