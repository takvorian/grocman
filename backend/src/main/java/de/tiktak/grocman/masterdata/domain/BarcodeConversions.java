package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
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
 * conversions of scope {@link ConversionScope#BARCODE}. A barcode has at most one conversion. It exists while the
 * barcode has a content and the product has a unit that stands for the package behind the barcode:
 *
 * <ul>
 *   <li>The purchase unit, unless it is a measure ({@link UnitKind#isMeasure}: a product bought by the kilogram): that
 *       says nothing about a package, and "1 kg = 500 g" would hide the true conversion.</li>
 *   <li>Without a purchase unit the stock unit, but only one of kind {@link UnitKind#PACKAGE} (a can). A piece is not
 *       what the barcode is on: a bag of 600 g must not say "1 piece = 600 g" of a product whose piece has 60 g.</li>
 *   <li>A content in that same unit needs no conversion.</li>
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

    /** Creates, changes or removes the conversions of these barcodes, as they and their products now say. */
    void update(Collection<ProductBarcode> barcodes) {
        Map<Long, UnitConversion> current = existing(barcodes);
        for (ProductBarcode barcode : barcodes) {
            update(barcode, packageUnit(barcode.getProduct()), current.get(barcode.getId()));
        }
    }

    /** Removes the conversions of these barcodes. */
    void remove(Collection<ProductBarcode> barcodes) {
        conversions.deleteAll(existing(barcodes).values());
    }

    private void update(ProductBarcode barcode, @Nullable Unit packageUnit, @Nullable UnitConversion current) {
        Unit contentUnit = barcode.getUnit();
        if (packageUnit == null || contentUnit == null || packageUnit.equals(contentUnit)) {
            if (current != null) {
                conversions.delete(current);
            }
        } else if (current == null) {
            conversions.save(UnitConversion.ofBarcode(barcode, packageUnit));
        } else {
            current.change(packageUnit, contentUnit, barcode.getAmount(), null);
        }
    }

    /** The unit that stands for one package with a barcode of the product; {@code null}: none does. */
    static @Nullable Unit packageUnit(Product product) {
        return packageUnit(product.getPurchaseUnit(), product.getStockUnit());
    }

    /** Likewise for a product with these units. */
    static @Nullable Unit packageUnit(@Nullable Unit purchaseUnit, Unit stockUnit) {
        return packageUnit(purchaseUnit, stockUnit, Unit::getKind);
    }

    /** Likewise for units in whatever form. */
    static <U> @Nullable U packageUnit(@Nullable U purchaseUnit, U stockUnit, Function<U, UnitKind> kindOf) {
        if (purchaseUnit != null) {
            return kindOf.apply(purchaseUnit).isMeasure() ? null : purchaseUnit;
        }
        return kindOf.apply(stockUnit) == UnitKind.PACKAGE ? stockUnit : null;
    }

    private Map<Long, UnitConversion> existing(Collection<ProductBarcode> barcodes) {
        List<Long> ids = barcodes.stream().map(ProductBarcode::getId).toList();
        return ids.isEmpty() ? Map.of() : conversions.findByBarcodeIds(ids).stream()
                .collect(Collectors.toMap(UnitConversion::getScopeOwnerId, Function.identity()));
    }
}
