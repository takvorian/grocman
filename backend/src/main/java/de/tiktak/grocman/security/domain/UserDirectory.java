package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Display names of users for records that remember who did something (stock transactions, Q-SEC-10). */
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
}
