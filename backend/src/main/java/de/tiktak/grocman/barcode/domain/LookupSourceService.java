package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.barcode.persistence.ProductLookupSourceRepository;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.PreparedPicture;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductView;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records with a product what was taken over from a service (D34 (b)). */
@Service
public class LookupSourceService {

    private static final String PART_CONSTRAINT = "uk_product_lookup_source_product_part";

    private final ProductLookupSourceRepository sources;
    private final ProductService products;

    LookupSourceService(ProductLookupSourceRepository sources, ProductService products) {
        this.sources = sources;
        this.products = products;
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    @Transactional(readOnly = true)
    public List<LookupSourceView> list(long productId) {
        products.requireExisting(productId);
        return sources.findByProductIdOrderByPartAsc(productId).stream().map(LookupSourceView::of).toList();
    }

    /** Replaces the origin of the data. */
    @Transactional
    public LookupSourceView saveData(long productId, String barcode, Hit hit) {
        return replace(ProductLookupSource.ofData(productId, barcode, hit));
    }

    /**
     * Gives the product the picture and records its origin, or neither.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public ProductView savePicture(long productId, long version, PreparedPicture picture, String barcode, Hit hit) {
        ProductView product = products.attachPicture(productId, version, picture);
        replace(ProductLookupSource.ofPicture(productId, product.pictureFileId(), barcode, hit));
        return product;
    }

    private LookupSourceView replace(ProductLookupSource source) {
        sources.deletePart(source.getProductId(), source.getPart());
        return LookupSourceView.of(UniqueViolations.translate(() -> sources.saveAndFlush(source), PART_CONSTRAINT,
                () -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION)));
    }
}
