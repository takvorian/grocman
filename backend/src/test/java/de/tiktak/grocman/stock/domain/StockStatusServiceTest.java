package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What other modules ask about the status of stock (FM-S-3); the answers themselves are tested in StockStatusIT. */
class StockStatusServiceTest {

    private final StockStatusService service = new StockStatusService(mock(), mock(), mock(), mock(), mock());

    @ParameterizedTest // FM-S-3: a status of products is refused, never answered with "no entry"
    @EnumSource(names = {"BELOW_MIN", "OUT_OF_STOCK"})
    void statusOfProducts_isNoStatusOfEntries(StockStatus status) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.entriesWith(status))
                .withMessageContaining(status.name());
    }
}
