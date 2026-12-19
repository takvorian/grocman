package de.tiktak.grocman.keys.persistence;

import de.tiktak.grocman.keys.domain.BookingKey;
import de.tiktak.grocman.keys.domain.KeyCount;
import de.tiktak.grocman.keys.domain.ShippedKeyType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingKeyRepository extends JpaRepository<BookingKey, Long> {

    Page<BookingKey> findByKeyTypeId(long keyTypeId, Pageable pageable);

    List<BookingKey> findByKeyTypeIdOrderBySortOrderAscIdAsc(long keyTypeId);

    /** The key shipped with the given code in the shipped key type (unique by {@code uk_booking_key_shipped_key}). */
    Optional<BookingKey> findByKeyTypeShippedKeyAndShippedKey(ShippedKeyType keyType, String shippedKey);

    boolean existsByKeyTypeIdAndActiveTrue(long keyTypeId);

    boolean existsByKeyTypeIdAndActiveTrueAndIdNot(long keyTypeId, long id);

    Optional<BookingKey> findByIdAndKeyTypeId(long id, long keyTypeId);

    boolean existsByKeyTypeIdAndNormalizedName(long keyTypeId, String normalizedName);

    boolean existsByKeyTypeIdAndNormalizedNameAndIdNot(long keyTypeId, String normalizedName, long id);

    @Query("select coalesce(max(k.sortOrder), 0) from BookingKey k where k.keyType.id = :keyTypeId")
    int maxSortOrder(@Param("keyTypeId") long keyTypeId);

    @Query("select new de.tiktak.grocman.keys.domain.KeyCount(k.keyType.id, count(k)) from BookingKey k "
            + "where k.keyType.id in :keyTypeIds group by k.keyType.id")
    List<KeyCount> countByKeyTypes(@Param("keyTypeIds") Collection<Long> keyTypeIds);

    /** The active keys of the key types, in sort order per key type. */
    @Query("select k from BookingKey k where k.keyType.id in :keyTypeIds and k.active = true "
            + "order by k.sortOrder, k.id")
    List<BookingKey> findActiveByKeyTypes(@Param("keyTypeIds") Collection<Long> keyTypeIds);
}
