package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.RecordFilters;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Short views of products by id for other modules (scans, labels), without the queries of a whole product. */
@Service
public class ProductLookup {

    /** Ids of one query: databases limit the parameters of a statement. */
    private static final int BATCH_SIZE = 500;

    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;

    ProductLookup(ProductRepository products, ProductBarcodeRepository barcodes) {
        this.products = products;
        this.barcodes = barcodes;
    }

    /** The product behind a scanned label, active or not (FM-QR-2); empty when there is none (any more). */
    @Transactional(readOnly = true)
    public Optional<ScannedProduct> findScanned(long id) {
        return products.findById(id).map(ScannedProduct::of);
    }

    /** What labels show of the products (FM-QR-3), by id; unknown ids are missing. */
    @Transactional(readOnly = true)
    public Map<Long, ProductLabel> findLabels(Collection<Long> ids) {
        List<Long> distinct = ids.stream().distinct().toList();
        return IntStream.iterate(0, start -> start < distinct.size(), start -> start + BATCH_SIZE)
                .mapToObj(start -> distinct.subList(start, Math.min(start + BATCH_SIZE, distinct.size())))
                .flatMap(batch -> products.findLabelsByIdIn(batch).stream())
                .collect(Collectors.toMap(ProductLabel::id, Function.identity()));
    }

    /**
     * The products a search finds (FM-S-5): those whose name contains {@code text}, ignoring case and accents, and the
     * one that has it as its barcode.
     *
     * @param text not blank
     */
    @Transactional(readOnly = true)
    public Set<Long> findIds(String text) {
        Set<Long> ids = products.findBy(RecordFilters.<Product>matching(text, null, Map.of()),
                query -> query.as(IdOnly.class).stream().map(IdOnly::getId).collect(Collectors.toSet()));
        if (BarcodeCodes.isValid(text)) {
            barcodes.findByNormalizedBarcode(BarcodeCodes.key(text))
                    .ifPresent(barcode -> ids.add(barcode.getProduct().getId()));
        }
        return ids;
    }

    /** Reads the id and nothing else. */
    interface IdOnly {

        Long getId();
    }
}
