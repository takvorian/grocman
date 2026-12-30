package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/** What labels show of products (FM-QR-3); the queries run in the integration tests of the label module. */
class ProductLookupTest {

    private final ProductRepository repository = mock();
    private final ProductLookup lookup = new ProductLookup(repository, mock());

    @Test // FM-QR-3: many products are read in batches, repeated ids once
    void manyProducts_areReadInBatches() {
        when(repository.findLabelsByIdIn(anyCollection())).thenAnswer(call -> call.<Collection<Long>>getArgument(0)
                .stream().map(id -> new ProductLabel(id, 0, "Product " + id, null, true)).toList());
        List<Long> ids = LongStream.concat(LongStream.range(0, 1001), LongStream.of(5, 5)).boxed().toList();

        Map<Long, ProductLabel> labels = lookup.findLabels(ids);

        assertThat(labels).hasSize(1001);
        verify(repository, times(3)).findLabelsByIdIn(anyCollection());
        assertThat(lookup.findLabels(List.of())).isEmpty();
    }

    @Test // FM-QR-3: the short text of the label, else the name
    void printedText_isTheLabelTextOrTheName() {
        assertThat(new ProductLabel(1, 0, "Rote Linsen", null, true).printedText()).isEqualTo("Rote Linsen");
        assertThat(new ProductLabel(1, 0, "Rote Linsen", "Linsen", true).printedText()).isEqualTo("Linsen");
    }
}
