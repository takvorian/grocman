package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.PairingCode;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Pairing codes are technical records: they are deleted with delete statements, never changed. */
public interface PairingCodeRepository extends JpaRepository<PairingCode, Long> {

    Optional<PairingCode> findByCodeHash(String codeHash);

    /**
     * Consumes a code. Of concurrent calls for the same code exactly one deletes the row; the database serialises
     * them on the row lock.
     *
     * @return 1 for the caller that consumed the code, 0 when it was gone already
     */
    @Modifying
    @Query("delete from PairingCode p where p.id = :id")
    int consume(@Param("id") long id);

    /** Removes every code of the user: earlier codes when a new one is created, all of them when the user is deleted. */
    @Modifying
    @Query("delete from PairingCode p where p.userAccountId = :userAccountId")
    int deleteByUserAccountId(@Param("userAccountId") long userAccountId);

    /** Removes the codes expired at {@code now}. */
    @Modifying
    @Query("delete from PairingCode p where p.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
