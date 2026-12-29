package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.masterdata.domain.CountedPackage;
import de.tiktak.grocman.stock.domain.StockBooking;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Which units the stock counts packages of a barcode in (FM-P-4). */
public interface CountedPackageRepository extends Repository<StockBooking, Long> {

    @Query("select distinct new de.tiktak.grocman.masterdata.domain.CountedPackage(e.content.productBarcodeId, "
            + "e.product.stockUnit.id) from StockEntry e where e.content.productBarcodeId in :barcodeIds")
    List<CountedPackage> findOfEntries(@Param("barcodeIds") Collection<Long> barcodeIds);

    @Query("select distinct new de.tiktak.grocman.masterdata.domain.CountedPackage(b.after.productBarcodeId, "
            + "b.unit.id) from StockBooking b where b.after.productBarcodeId in :barcodeIds")
    List<CountedPackage> findOfBookings(@Param("barcodeIds") Collection<Long> barcodeIds);
}
