package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.AccessToken;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccessTokenRepository extends JpaRepository<AccessToken, Long> {

    Optional<AccessToken> findByTokenHash(String tokenHash);

    Page<AccessToken> findByUserAccountId(long userAccountId, Pageable pageable);

    /**
     * Revokes a token of this user. A delete statement rather than loading and deleting the entity: the version of a
     * token changes whenever its use is recorded, and revoking must not fail because the token was just used.
     *
     * @return 1 when the token existed and belonged to the user, else 0
     */
    @Modifying
    @Query("delete from AccessToken t where t.id = :id and t.userAccountId = :userAccountId")
    int deleteByIdAndUserAccountId(@Param("id") long id, @Param("userAccountId") long userAccountId);

    /**
     * Revokes every token of the user; a delete statement for the same reason as {@link #deleteByIdAndUserAccountId}.
     *
     * @return the number of revoked tokens
     */
    @Modifying
    @Query("delete from AccessToken t where t.userAccountId = :userAccountId")
    int deleteByUserAccountId(@Param("userAccountId") long userAccountId);
}
