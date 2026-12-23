package de.tiktak.grocman.key.persistence;

import de.tiktak.grocman.key.domain.BookingKey;
import de.tiktak.grocman.key.domain.KeyOfType;
import de.tiktak.grocman.key.domain.ShippedKeyType;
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

    /** The ids of the keys of the key types, with their key type (counts of keys and uses per key type). */
    @Query("select new de.tiktak.grocman.key.domain.KeyOfType(k.id, k.keyType.id) from BookingKey k "
            + "where k.keyType.id in :keyTypeIds")
    List<KeyOfType> findKeysOfTypes(@Param("keyTypeIds") Collection<Long> keyTypeIds);

    /** The keys with their key type, in display order. */
    @Query("select k from BookingKey k join fetch k.keyType t where k.id in :ids order by t.id, k.sortOrder, k.id")
    List<BookingKey> findWithKeyType(@Param("ids") Collection<Long> ids);

    /** The active keys of the key types, in sort order per key type. */
    @Query("select k from BookingKey k where k.keyType.id in :keyTypeIds and k.active = true "
            + "order by k.sortOrder, k.id")
    List<BookingKey> findActiveByKeyTypes(@Param("keyTypeIds") Collection<Long> keyTypeIds);
}
