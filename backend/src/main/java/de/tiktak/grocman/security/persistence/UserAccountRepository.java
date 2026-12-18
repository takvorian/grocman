package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.UserAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByNormalizedUsername(String normalizedUsername);

    /** The user with roles and permissions in one query (loaded on every request). */
    @Query("select u from UserAccount u left join fetch u.roles r left join fetch r.permissions where u.id = :id")
    Optional<UserAccount> findWithPermissionsById(@Param("id") long id);
}
