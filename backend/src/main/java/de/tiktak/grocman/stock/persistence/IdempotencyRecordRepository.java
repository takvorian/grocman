package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.stock.domain.IdempotencyRecord;
import java.time.Instant;
import java.util.Collection;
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

    /** The records of a user from before {@code limit}, oldest first. */
    @Query("select r.id from IdempotencyRecord r where r.userId = :userId and r.createdAt < :limit order by r.id")
    List<Long> findIdsOlderThan(@Param("userId") long userId, @Param("limit") Instant limit, Limit most);

    /**
     * Removes records by id only: a condition on the user would make MariaDB wait for the records that other bookings
     * of the user are just writing, and two of them for each other.
     */
    @Modifying
    @Query("delete from IdempotencyRecord r where r.id in :ids")
    void deleteByIds(@Param("ids") Collection<Long> ids);
}
