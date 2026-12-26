package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.persistence.UserAccountRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to the users for other modules, whoever is signed in; not for an endpoint without a check of its own. */
@Service
public class UserDirectory {

    private final UserAccountRepository users;

    UserDirectory(UserAccountRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Optional<UserContact> find(long userId) {
        return users.findById(userId).map(UserContact::of);
    }

    /** The users with these ids, active or not, ordered by id; ids that name no user are left out. */
    @Transactional(readOnly = true)
    public List<UserContact> findAll(Collection<Long> userIds) {
        return users.findAllById(userIds).stream().map(UserContact::of)
                .sorted(Comparator.comparing(UserContact::id)).toList();
    }
}
