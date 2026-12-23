package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps the conversion of a barcode, "1 purchase unit = content" (FM-P-4, FM-U-1): the only place that writes
 * conversions of scope {@link ConversionScope#BARCODE}. A product without purchase unit is bought in its stock unit.
 * A barcode has at most one conversion. It exists while the barcode has a content and the unit the product is bought in
 * counts packages:
 *
 * <ul>
 *   <li>A unit that is a measure ({@link UnitKind#isMeasure}: a product bought by the kilogram) says nothing about a
 *       package; "1 kg = 500 g" would hide the true conversion.</li>
 *   <li>A content in the unit the product is bought in needs none.</li>
 * </ul>
 *
 * The content itself is kept in every case. A changed kind of a unit counts from the next time the barcode or its
 * product is saved. The callers hold the lock of the product, so its units cannot change meanwhile.
 */
@Component
class BarcodeConversions {

    private final UnitConversionRepository conversions;

    BarcodeConversions(UnitConversionRepository conversions) {
        this.conversions = conversions;
    }

    /**
     * Creates, changes or removes the conversions of these barcodes of one product, as they and the product now say.
     */
    void update(Product product, Collection<ProductBarcode> barcodes) {
        Unit boughtIn = Objects.requireNonNullElse(product.getPurchaseUnit(), product.getStockUnit());
        Map<Long, UnitConversion> current = existing(barcodes);
        for (ProductBarcode barcode : barcodes) {
            update(barcode, boughtIn, current.get(barcode.getId()));
        }
    }

    /** Removes the conversions of these barcodes. */
    void remove(Collection<ProductBarcode> barcodes) {
        conversions.deleteAll(existing(barcodes).values());
    }

    private void update(ProductBarcode barcode, Unit boughtIn, @Nullable UnitConversion current) {
        if (!describesPackage(boughtIn, barcode.getUnit())) {
            if (current != null) {
                conversions.delete(current);
            }
        } else if (current == null) {
            conversions.save(UnitConversion.ofBarcode(barcode, boughtIn));
        } else {
            current.change(boughtIn, barcode.getUnit(), barcode.getAmount(), null);
        }
    }

    private static boolean describesPackage(Unit boughtIn, @Nullable Unit contentUnit) {
        return contentUnit != null && !boughtIn.equals(contentUnit) && !boughtIn.getKind().isMeasure();
    }

    private Map<Long, UnitConversion> existing(Collection<ProductBarcode> barcodes) {
        List<Long> ids = barcodes.stream().map(ProductBarcode::getId).toList();
        return ids.isEmpty() ? Map.of() : conversions.findByBarcodeIds(ids).stream()
                .collect(Collectors.toMap(UnitConversion::getScopeOwnerId, Function.identity()));
    }
}
