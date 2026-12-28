package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** FM-P-4: which purchases replace a price that was typed in. */
class TypedPriceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);
    private static final TypedPrice TYPED = new TypedPrice(BigDecimal.TEN, DAY, 5L);

    private static ProductPrice purchase(long id, LocalDate day) {
        ProductPrice purchase = mock(ProductPrice.class);
        when(purchase.getId()).thenReturn(id);
        when(purchase.getPriceDate()).thenReturn(day);
        return purchase;
    }

    @Test // FM-P-4: recorded later, and not made on an earlier day
    void purchase_replacesATypedPriceOnlyWhenItIsNewer() {
        assertThat(TYPED.yieldsTo(purchase(6, DAY))).isTrue();
        assertThat(TYPED.yieldsTo(purchase(6, DAY.plusDays(1)))).isTrue();
        assertThat(TYPED.yieldsTo(purchase(6, DAY.minusDays(1)))).isFalse();
        assertThat(TYPED.yieldsTo(purchase(5, DAY))).isFalse();
        assertThat(TYPED.yieldsTo(purchase(5, DAY.plusDays(1)))).isFalse();
    }
}
