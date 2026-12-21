package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.Store;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Optional;
import org.hibernate.jpa.SpecHints;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface StoreRepository extends OrderedRecordRepository<Store> {

    /** How long a change of a store's product group order waits for the lock of the store before it gives up (409). */
    int LOCK_TIMEOUT_MILLIS = 3000;

    /**
     * The store locked for update: saving or resetting its own product group order runs under this lock, so that two
     * saves of the same store run one after the other and the second sees the versions the first wrote (FM-L-3).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = "" + LOCK_TIMEOUT_MILLIS))
    @Query("select s from Store s where s.id = :id")
    Optional<Store> findLockedById(@Param("id") long id);
}
