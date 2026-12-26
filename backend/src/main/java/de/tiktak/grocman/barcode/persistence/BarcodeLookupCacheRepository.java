package de.tiktak.grocman.barcode.persistence;

import de.tiktak.grocman.barcode.domain.BarcodeLookupCache;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BarcodeLookupCacheRepository extends JpaRepository<BarcodeLookupCache, Long> {

    List<BarcodeLookupCache> findByBarcodeAndFetchedAtAfter(String barcode, Instant fetchedAt);

    @Modifying
    @Query("delete from BarcodeLookupCache c where c.barcode = :barcode and c.providerId in :providerIds")
    void deleteAnswers(@Param("providerIds") Collection<Long> providerIds, @Param("barcode") String barcode);

    @Modifying
    @Query("delete from BarcodeLookupCache c where c.fetchedAt <= :end")
    void deleteFetchedUntil(@Param("end") Instant end);

    @Modifying
    @Query("delete from BarcodeLookupCache c where c.providerId = :providerId")
    void deleteByProvider(@Param("providerId") long providerId);
}
