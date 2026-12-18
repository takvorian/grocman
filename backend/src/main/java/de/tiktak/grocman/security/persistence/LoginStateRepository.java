package de.tiktak.grocman.security.persistence;

import de.tiktak.grocman.security.domain.LoginState;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginStateRepository extends JpaRepository<LoginState, Long> {

    Optional<LoginState> findByUserAccountId(long userAccountId);

    /**
     * The state locked for update: concurrent attempts of the same user are counted one after the other, so no
     * increment is lost (Q-SEC-4).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from LoginState s where s.userAccountId = :userAccountId")
    Optional<LoginState> findForUpdateByUserAccountId(@Param("userAccountId") long userAccountId);
}
