package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.SystemRole;
import de.tiktak.grocman.security.domain.UserAccount;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long>, UserAccountSearch {

    Optional<UserAccount> findByNormalizedUsername(String normalizedUsername);

    /** The user with roles and permissions in one query (loaded on every request). */
    @Query("select u from UserAccount u left join fetch u.roles r left join fetch r.permissions where u.id = :id")
    Optional<UserAccount> findWithPermissionsById(@Param("id") long id);

    /**
     * The user, locked until the end of the transaction: changes that end the user's sessions and the creation of a
     * pairing code run one after the other (A01.1). Lock order: the user row before the administrator role.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findForUpdateById(@Param("id") long id);

    /**
     * The user, kept from being changed or deleted until the end of the transaction; others may do the same at once.
     * H2 has no such lock: there it is the one of {@link #findForUpdateById}, and only one at a time gets it.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findForShareById(@Param("id") long id);

    /** The users with their roles in one query (a page of the user list without N+1). */
    @Query("select distinct u from UserAccount u left join fetch u.roles where u.id in :ids")
    List<UserAccount> findWithRolesByIdIn(@Param("ids") Collection<Long> ids);

    /**
     * W24.4: the users who are active, have a password and hold the shipped role {@code key}: the administrators who
     * can sign in.
     */
    @Query("select count(distinct u) from UserAccount u join u.roles r where r.systemKey = :key and u.active = true "
            + "and u.passwordHash is not null")
    long countSignInCapableHolders(@Param("key") SystemRole key);
}
