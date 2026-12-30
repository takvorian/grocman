package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/** What the creation of a product adds to its initial stock (FM-P-6): the permission and the barcodes of the lines. */
@Component
class InitialStocks {

    private final InitialStockBooker booker;
    private final CurrentUser currentUser;

    InitialStocks(InitialStockBooker booker, CurrentUser currentUser) {
        this.booker = booker;
        this.currentUser = currentUser;
    }

    /** @throws AccessDeniedException 403: who creates products may not book stock without {@code STOCK_BOOK} */
    void requirePermission(InitialStock stock) {
        if (!stock.lines().isEmpty() && !currentUser.require().permissions().contains(Permission.STOCK_BOOK)) {
            throw new AccessDeniedException("Missing permission for initial stock");
        }
    }

    /**
     * @param references what the draft names; incomplete when violations were found
     * @param booking {@code false}: for a preview
     */
    void check(ProductDraft draft, ProductReferences references, List<BarcodeDraft> barcodes, InitialStock stock,
            boolean booking, List<FieldViolation> violations) {
        if (stock.lines().isEmpty()) {
            violations.add(new FieldViolation(InitialStock.BOOKING_FIELD, ErrorCodes.FIELD_NOT_APPLICABLE));
            return;
        }
        List<String> keys = barcodes.stream().map(barcode -> BarcodeCodes.key(barcode.barcode())).toList();
        for (int index = 0; index < stock.lines().size(); index++) {
            String key = barcodeKey(stock.lines().get(index));
            if (key != null && !keys.contains(key)) {
                violations.add(new FieldViolation(InitialStock.LINES_FIELD + "[" + index + "].barcode",
                        ErrorCodes.FIELD_BARCODE_NOT_LISTED));
            }
        }
        // dates cannot be proposed by rules that contradict each other; those are reported themselves
        ProductDraft usable = draft.shelfLife().violations().isEmpty() ? draft
                : draft.withShelfLife(ShelfLife.DEFAULT);
        booker.check(new Product(usable, references), stock, booking, violations);
    }

    /** An empty code names no barcode, like every empty text. */
    private static @Nullable String barcodeKey(InitialStock.Line line) {
        String key = line.barcode() == null ? "" : BarcodeCodes.key(line.barcode());
        return key.isEmpty() ? null : key;
    }

    BookedInitialStock book(Product product, List<ProductBarcode> barcodes, InitialStock stock) {
        return booker.book(product, ofLines(barcodes, stock), stock);
    }

    InitialStockPreview preview(Product product, List<ProductBarcode> barcodes, InitialStock stock) {
        return booker.preview(product, ofLines(barcodes, stock), stock);
    }

    /** The barcode of each line, in their order; those of a preview hold no key to compare. */
    private static List<@Nullable ProductBarcode> ofLines(List<ProductBarcode> barcodes, InitialStock stock) {
        List<@Nullable ProductBarcode> ofLines = new ArrayList<>();
        for (InitialStock.Line line : stock.lines()) {
            String key = barcodeKey(line);
            ofLines.add(barcodes.stream()
                    .filter(barcode -> BarcodeCodes.key(barcode.getBarcode()).equals(key)).findFirst().orElse(null));
        }
        return ofLines;
    }
}
