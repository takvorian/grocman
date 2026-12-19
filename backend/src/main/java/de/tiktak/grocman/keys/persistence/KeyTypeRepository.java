package de.tiktak.grocman.keys.persistence;

import de.tiktak.grocman.keys.domain.BookingType;
import de.tiktak.grocman.keys.domain.KeyType;
import de.tiktak.grocman.keys.domain.KeyTypeBookingType;
import de.tiktak.grocman.keys.domain.KeyUsage;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.hibernate.jpa.SpecHints;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface KeyTypeRepository extends JpaRepository<KeyType, Long> {

    /** How long a change waits for the lock of its key type before it gives up with 409 (H8). */
    int LOCK_TIMEOUT_MILLIS = 3000;

    Page<KeyType> findByUsage(KeyUsage usage, Pageable pageable);

    /**
     * The key type locked for update: every change of its keys runs under this lock, so changes of the same key type
     * are serialised and "at most one default key" holds under concurrency (FM-K-3). A request that
     * cannot get the lock within {@link #LOCK_TIMEOUT_MILLIS} fails with 409 {@code CONCURRENT_MODIFICATION} (H8).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = "" + LOCK_TIMEOUT_MILLIS))
    @Query("select t from KeyType t where t.id = :id")
    Optional<KeyType> findLockedById(@Param("id") long id);

    /**
     * All key types locked for update, in id order: creating, changing or deleting a key type runs under this lock,
     * so changes of key type definitions are serialised (H9). Without it, two requests claiming the same free booking
     * type could deadlock on MariaDB instead of one getting {@code BOOKING_TYPE_ALREADY_ASSIGNED}: both check the
     * unique index {@code uk_key_type_booking_type} against entries of released assignments that are not yet purged,
     * then each waits for the other's gap lock. Key types are few, and their definitions change rarely.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = "" + LOCK_TIMEOUT_MILLIS))
    @Query("select t from KeyType t order by t.id")
    List<KeyType> lockAllInIdOrder();

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    /** Whether the shipped key types have been created (Q-I18N-7: first installation). */
    boolean existsByShippedKeyIsNotNull();

    /** The key types other than {@code id} that own one of the booking types (FM-BK-4). */
    @Query("select distinct t from KeyType t join t.bookingTypes b where b in :bookingTypes and t.id <> :id")
    List<KeyType> findOwnersOfAnyExcept(@Param("bookingTypes") Collection<BookingType> bookingTypes,
            @Param("id") long id);

    /** The booking types of the given key types, in one query (H11). */
    @Query("select new de.tiktak.grocman.keys.domain.KeyTypeBookingType(t.id, b) from KeyType t"
            + " join t.bookingTypes b where t.id in :ids")
    List<KeyTypeBookingType> findBookingTypesOf(@Param("ids") Collection<Long> keyTypeIds);

    /** Every key type assigned to at least one booking type, with its booking types. */
    @Query("select distinct t from KeyType t join fetch t.bookingTypes")
    List<KeyType> findAllWithBookingTypes();
}
