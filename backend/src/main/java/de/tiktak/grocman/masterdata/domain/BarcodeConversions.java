package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps the conversion of a barcode, "1 purchase unit = content" (FM-P-4, FM-U-1): the only place that writes
 * conversions of scope {@link ConversionScope#BARCODE}. A barcode has at most one. It exists while the barcode has a
 * content and the product a purchase unit that counts packages:
 *
 * <ul>
 *   <li>Without purchase unit the product is bought in its stock unit ("g"), and "1 g = 500 g" would be nonsense: no
 *       conversion.</li>
 *   <li>A purchase unit that is a measure ({@link UnitKind#isMeasure}: a product bought by the kilogram) says nothing
 *       about a package either; "1 kg = 500 g" would hide the true conversion.</li>
 *   <li>A content in the purchase unit itself needs none.</li>
 * </ul>
 *
 * The content itself is kept in every case. A changed kind of a unit counts from the next change of the barcode or of
 * the product's purchase unit on. The callers hold the lock of the product, so its purchase unit cannot change
 * meanwhile.
 */
@Component
class BarcodeConversions {

    private final UnitConversionRepository conversions;

    BarcodeConversions(UnitConversionRepository conversions) {
        this.conversions = conversions;
    }

    /** Creates, changes or removes the conversions of these barcodes of one product, as they and the product now say. */
    void update(Product product, Collection<ProductBarcode> barcodes) {
        Map<Long, UnitConversion> current = existing(barcodes);
        for (ProductBarcode barcode : barcodes) {
            update(barcode, product.getPurchaseUnit(), current.get(barcode.getId()));
        }
    }

    /** Removes the conversions of these barcodes. */
    void remove(Collection<ProductBarcode> barcodes) {
        conversions.deleteAll(existing(barcodes).values());
    }

    private void update(ProductBarcode barcode, @Nullable Unit purchaseUnit, @Nullable UnitConversion current) {
        if (!describesPackage(purchaseUnit, barcode.getUnit())) {
            if (current != null) {
                conversions.delete(current);
            }
        } else if (current == null) {
            conversions.save(UnitConversion.ofBarcode(barcode, purchaseUnit));
        } else {
            current.change(purchaseUnit, barcode.getUnit(), barcode.getAmount(), null);
        }
    }

    private static boolean describesPackage(@Nullable Unit purchaseUnit, @Nullable Unit contentUnit) {
        return purchaseUnit != null && contentUnit != null && !purchaseUnit.equals(contentUnit)
                && !purchaseUnit.getKind().isMeasure();
    }

    private Map<Long, UnitConversion> existing(Collection<ProductBarcode> barcodes) {
        List<Long> ids = barcodes.stream().map(ProductBarcode::getId).toList();
        return ids.isEmpty() ? Map.of() : conversions.findByBarcodeIds(ids).stream()
                .collect(Collectors.toMap(UnitConversion::getScopeOwnerId, Function.identity()));
    }
}
