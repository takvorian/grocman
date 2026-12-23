package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ProductTransitionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import org.springframework.stereotype.Component;

/**
 * The records that belong to a product and go with it (FM-P-8): barcodes with their conversions, its own conversions,
 * its state transitions (FM-ST-1). They are no use that keeps the product.
 */
@Component
class ProductBelongings {

    private final ProductBarcodes barcodes;
    private final UnitConversionRepository conversions;
    private final ProductTransitionRepository transitions;

    ProductBelongings(ProductBarcodes barcodes, UnitConversionRepository conversions,
            ProductTransitionRepository transitions) {
        this.barcodes = barcodes;
        this.conversions = conversions;
        this.transitions = transitions;
    }

    /** Deletes them all; the caller has locked the product. */
    void deleteOf(Product product) {
        barcodes.deleteOf(product);
        conversions.deleteAll(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, product.getId()));
        transitions.deleteAll(transitions.findByProductId(product.getId()));
    }
}
