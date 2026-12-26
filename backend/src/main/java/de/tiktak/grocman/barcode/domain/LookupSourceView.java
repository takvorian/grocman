package de.tiktak.grocman.barcode.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** The origin of the data or the picture of a product (D34 (b)). */
public record LookupSourceView(LookupPart part, String barcode, String service, @Nullable String productAddress,
        @Nullable Licence licence, Instant takenAt) {

    static LookupSourceView of(ProductLookupSource source) {
        Licence licence = source.getLicenceName() == null ? null
                : new Licence(source.getLicenceName(), source.getLicenceAddress());
        return new LookupSourceView(source.getPart(), source.getBarcode(), source.getServiceName(),
                source.getProductAddress(), licence, source.getCreatedAt());
    }
}
