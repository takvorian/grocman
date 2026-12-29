package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Books the initial stock of a new product (FM-P-6) in the transaction that creates it. The one bean is in the module
 * that keeps the stock; this module knows nothing of its bookings.
 */
public interface InitialStockBooker {

    /**
     * Adds what is wrong with the stock as far as it can be told before the product is saved, to be reported together
     * with the errors of the product. Amounts are not converted yet, and what is only missing is not reported.
     *
     * @param unsaved the product as it would be; a record it names wrongly is missing
     * @param booking {@code false}: for a preview, which shows a missing key instead of refusing it
     */
    void check(Product unsaved, InitialStock stock, boolean booking, List<FieldViolation> violations);

    /**
     * Books one transaction, all lines or none.
     *
     * @param product just saved, with its barcodes
     * @param barcodes the barcode of each line, in their order
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     */
    BookedInitialStock book(Product product, List<@Nullable ProductBarcode> barcodes, InitialStock stock);

    /**
     * What {@link #book} would book, by the same rules and with the same proposals, without booking; what is still
     * missing is left out instead of refused, as in the preview of a purchase.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     */
    InitialStockPreview preview(Product product, List<@Nullable ProductBarcode> barcodes, InitialStock stock);
}
