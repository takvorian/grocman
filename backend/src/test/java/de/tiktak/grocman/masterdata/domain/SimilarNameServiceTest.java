package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** FM-BC-2, FM-P-5: suggestions by a similar name. */
class SimilarNameServiceTest {

    private static final RecordRef MILK = new RecordRef(1, "Milch");
    private static final RecordRef LONG_LIFE_MILK = new RecordRef(2, "Haltbare Milch");
    private static final RecordRef BREAD = new RecordRef(3, "Brot");

    private final ProductRepository products = mock(ProductRepository.class);
    private final ProductGroupRepository groups = mock(ProductGroupRepository.class);
    private final SimilarNameService names = new SimilarNameService(products, groups);

    @BeforeEach
    void setUp() {
        List<RecordRef> all = List.of(LONG_LIFE_MILK, BREAD, MILK);
        when(products.findActiveNames()).thenReturn(all);
        when(groups.findActiveNames()).thenReturn(all);
    }

    @Test
    void products_comeMostSimilarFirst() {
        assertThat(names.products(List.of("Milch"), 5)).containsExactly(MILK, LONG_LIFE_MILK);
        assertThat(names.products(List.of("Milch"), 1)).containsExactly(MILK);
        assertThat(names.products(List.of("Butter", "Brot"), 5)).containsExactly(BREAD);
    }

    @Test // the most specific category decides, not the best match
    void productGroup_followsTheCategories() {
        assertThat(names.productGroup(List.of("Vollkornbrote", "Milch", "Brot"))).contains(MILK);
        assertThat(names.productGroup(List.of("Brot", "Milch"))).contains(BREAD);
        assertThat(names.productGroup(List.of("Seife"))).isEmpty();
        assertThat(names.productGroup(List.of())).isEmpty();
    }
}
