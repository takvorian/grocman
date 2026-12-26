package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.stock.domain.IdempotencyRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The answers of booking requests by their {@code Idempotency-Key} (FM-BK-6); technical records. */
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByUserIdAndRequestKey(long userId, String requestKey);

    /** The records of all users from before {@code limit}, by ascending id. */
    @Query("select r.id from IdempotencyRecord r where r.createdAt < :limit order by r.id")
    List<Long> findIdsOlderThan(@Param("limit") Instant limit, Limit most);

    /** Removes one record, by its id only: a condition on anything else could make it wait for other records. */
    @Modifying
    @Query("delete from IdempotencyRecord r where r.id = :id")
    void removeById(@Param("id") long id);
}
