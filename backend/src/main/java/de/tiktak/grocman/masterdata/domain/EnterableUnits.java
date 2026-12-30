package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * In which units an amount of a product can be entered (FM-U-4, FM-U-5): those that convert into its stock unit and are
 * offered for new input. Bookings judge an entered unit by the same rules ({@link #isOffered} and the conversions of
 * {@link UnitConversionResolver}), so that a unit from this list is never refused for want of a conversion.
 */
@Service
public class EnterableUnits {

    static final String BARCODE_FIELD = "productBarcodeId";

    private final ProductRepository products;
    private final RecordReferences references;
    private final UnitConversionResolver conversions;

    EnterableUnits(ProductRepository products, RecordReferences references, UnitConversionResolver conversions) {
        this.products = products;
        this.references = references;
        this.conversions = conversions;
    }

    /** An inactive unit is accepted only where the product uses it itself. */
    public static boolean isOffered(Unit unit, Product product) {
        return unit.isActive() || unitsOf(product).contains(unit);
    }

    /**
     * The stock unit first, then the consume unit and the purchase unit of the product as
     * far as they convert, then all others by name. The order proposes nothing
     * for a booking type: that comes from its preview. The conversions are loaded once.
     *
     * @param barcodeId the package the amount is of: its conversion counts as well (FM-U-3)
     * @throws NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 {@code UNKNOWN_ID}, {@code BARCODE_NOT_OF_PRODUCT} on {@value #BARCODE_FIELD}
     */
    @Transactional(readOnly = true)
    public List<UnitSummary> of(long productId, @Nullable Long barcodeId) {
        Product product = NamedRecords.find(products, productId);
        List<FieldViolation> violations = new ArrayList<>();
        ProductBarcode barcode = references.barcode(BARCODE_FIELD, barcodeId, product, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return ofEach(product, Collections.singletonList(barcode)).getFirst();
    }

    /**
     * Likewise for several packages of a product, in their order; the conversions are loaded once for all of them.
     *
     * @param packages barcodes of the product; {@code null}: no package
     */
    List<List<UnitSummary>> ofEach(Product product, List<@Nullable ProductBarcode> packages) {
        return conversions.findEachConvertible(product.getStockUnit().getId(),
                packages.stream().map(barcode -> ConversionContexts.of(product, barcode)).toList()).stream()
                .map(units -> inOrder(units, product)).toList();
    }

    private static List<UnitSummary> inOrder(List<Unit> units, Product product) {
        List<Unit> own = unitsOf(product);
        return units.stream().filter(unit -> isOffered(unit, product))
                .sorted(Comparator.comparingInt((Unit unit) -> own.contains(unit) ? own.indexOf(unit) : own.size())
                        .thenComparing(unit -> UniqueNames.comparisonKey(unit.getName())))
                .map(UnitSummary::of).toList();
    }

    private static List<Unit> unitsOf(Product product) {
        return Stream.of(product.getStockUnit(), product.getConsumeUnit(), product.getPurchaseUnit())
                .filter(unit -> unit != null).distinct().toList();
    }
}
