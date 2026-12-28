package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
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
    void requirePermission() {
        if (!currentUser.require().permissions().contains(Permission.STOCK_BOOK)) {
            throw new AccessDeniedException("Missing permission for initial stock");
        }
    }

    /** @param references what the draft names; incomplete when violations were found */
    void check(ProductDraft draft, ProductReferences references, List<BarcodeDraft> barcodes, InitialStock stock,
            List<FieldViolation> violations) {
        List<String> keys = barcodes.stream().map(barcode -> BarcodeCodes.key(barcode.barcode())).toList();
        for (int index = 0; index < stock.lines().size(); index++) {
            String barcode = stock.lines().get(index).barcode();
            if (barcode != null && !keys.contains(BarcodeCodes.key(barcode))) {
                violations.add(new FieldViolation(InitialStock.LINES_FIELD + "[" + index + "].barcode",
                        ErrorCodes.FIELD_BARCODE_NOT_OF_PRODUCT));
            }
        }
        // dates cannot be proposed by rules that contradict each other; those are reported themselves
        ProductDraft usable = draft.shelfLife().violations().isEmpty() ? draft
                : draft.withShelfLife(ShelfLife.DEFAULT);
        booker.check(new Product(usable, references), stock, violations);
    }

    void book(Product product, List<ProductBarcode> barcodes, InitialStock stock) {
        List<@Nullable ProductBarcode> ofLines = new ArrayList<>();
        for (InitialStock.Line line : stock.lines()) {
            String key = line.barcode() == null ? null : BarcodeCodes.key(line.barcode());
            ofLines.add(barcodes.stream().filter(barcode -> Objects.equals(barcode.getNormalizedBarcode(), key))
                    .findFirst().orElse(null));
        }
        booker.book(product, ofLines, stock);
    }
}
