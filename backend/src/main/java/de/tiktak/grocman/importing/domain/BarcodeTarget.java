package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.BarcodeCodes;
import de.tiktak.grocman.masterdata.domain.StoredBarcode;
import org.jspecify.annotations.Nullable;

/** The barcode of GrocMan one barcode of Grocy is or becomes. */
final class BarcodeTarget {

    /** Of a message; both together with the text between them fit into a name of the log. */
    private static final int PRODUCT_LENGTH = 150;
    private static final int CODE_LENGTH = 90;
    static final String CODE = "barcode";

    private final GrocyRow row;
    private final ProductTarget product;
    private final String code;
    private @Nullable StoredBarcode stored;
    private boolean ofImport = true;

    BarcodeTarget(GrocyRow row, ProductTarget product) {
        String sent = row.text(CODE);
        this.row = row;
        this.product = product;
        this.code = BarcodeCodes.stored(sent == null ? "" : sent);
    }

    GrocyRow row() {
        return row;
    }

    ProductTarget product() {
        return product;
    }

    /** As GrocMan stores it; can be one it refuses. */
    String code() {
        return code;
    }

    String key() {
        return BarcodeCodes.key(code);
    }

    /** With product and code, for the log. */
    SourceRef ref() {
        return SourceRef.of(ImportEntity.BARCODE, row.id(),
                LogText.cut(product.name(), PRODUCT_LENGTH) + ": " + LogText.cut(code, CODE_LENGTH));
    }

    /** {@code null}: it is created, if at all. */
    @Nullable StoredBarcode stored() {
        return stored;
    }

    /** @param created whether an import created it */
    void is(StoredBarcode barcode, boolean created) {
        stored = barcode;
        ofImport = created;
    }

    /** Whether an import created the barcode, or creates it now; only such a one is changed (D84 f). */
    boolean isOfImport() {
        return ofImport;
    }
}
