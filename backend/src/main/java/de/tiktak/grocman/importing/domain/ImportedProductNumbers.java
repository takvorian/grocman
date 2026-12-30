package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import de.tiktak.grocman.label.domain.GrocyProductNumbers;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import java.util.List;
import java.util.OptionalLong;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** FM-QR-7: the products behind the labels Grocy has printed, as far as they were imported. */
@Component
class ImportedProductNumbers implements GrocyProductNumbers {

    private final ImportMappingRepository mappings;
    private final ProductLookup products;

    ImportedProductNumbers(ImportMappingRepository mappings, ProductLookup products) {
        this.mappings = mappings;
        this.products = products;
    }

    /** A mapping outlives its product: one that was deleted since is none. */
    @Override
    @Transactional(readOnly = true)
    public OptionalLong productId(long grocyId) {
        return mappings.findBySourceAndEntityAndExternalId(ImportSource.GROCY, ImportEntity.PRODUCT,
                Long.toString(grocyId)).map(ImportMapping::getInternalId).stream()
                .flatMap(id -> products.findLabels(List.of(id)).isEmpty() ? Stream.empty() : Stream.of(id))
                .mapToLong(Long::longValue).findFirst();
    }
}
