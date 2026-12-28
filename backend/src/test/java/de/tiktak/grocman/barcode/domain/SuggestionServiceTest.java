package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.SimilarNameService;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.masterdata.domain.UnitView;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FM-BC-2: amounts only in units the installation has and offers. */
class SuggestionServiceTest {

    private final UnitService units = mock(UnitService.class);
    private final SuggestionService suggestions = new SuggestionService(units, mock(SimilarNameService.class));

    private ProductSuggestion suggestion() {
        return suggestion("500 g");
    }

    private ProductSuggestion suggestion(String content) {
        BarcodeLookupProvider service = mock(BarcodeLookupProvider.class);
        ServiceProduct product = new ServiceProduct("Rice", null, content, List.of(), new ServiceNutrition(false,
                StatedReference.PER_100_G,
                new NutritionValues(BigDecimal.TEN, null, null, null, null, null, null, null)), null, null);
        return suggestions.suggestion(new SearchResult.Hit(new ReadyProvider(1, 0, "Service", service,
                new ProviderAccess("ua", Duration.ofSeconds(3), null), false, ""), product));
    }

    @Test
    void aDeletedShippedUnit_isReplacedByOneWithItsAbbreviation() {
        UnitSummary own = new UnitSummary(7, "Gramme", "Grammes", "g", 0, UnitKind.WEIGHT, true);
        when(units.findShipped(ShippedUnit.GRAM)).thenReturn(Optional.empty());
        when(units.findByAbbreviation("g")).thenReturn(Optional.of(own));

        assertThat(suggestion().content().unit()).isEqualTo(own);
        assertThat(suggestion().nutrition().reference().unit()).isEqualTo(own);
    }

    @Test
    void withoutUnit_onlyTheTextRemains() {
        when(units.findShipped(ShippedUnit.GRAM)).thenReturn(Optional.empty());
        when(units.findByAbbreviation("g")).thenReturn(Optional.empty());

        assertThat(suggestion().contentText()).isEqualTo("500 g");
        assertThat(suggestion().content()).isNull();
        assertThat(suggestion().nutrition()).isNull();
    }

    @Test // FM-U-3: an inactive unit is not offered for new input
    void anInactiveUnit_isNotSuggested() {
        when(units.findShipped(ShippedUnit.GRAM)).thenReturn(Optional.of(
                new UnitView(1, 0, "Gram", "Grams", "g", UnitKind.WEIGHT, 0, null, false, 0)));

        assertThat(suggestion().content()).isNull();
    }

    @ParameterizedTest // FM-BC-2: g and kg, ml and l stand in for each other
    @CsvSource({"1 kg, GRAM, 1000", "1.5 l, MILLILITRE, 1500", "500 g, KILOGRAM, 0.5", "33 cl, LITRE, 0.33"})
    void aMissingUnit_isReplacedByTheOtherOfItsPair(String content, ShippedUnit there, BigDecimal amount) {
        when(units.findShipped(any())).thenReturn(Optional.empty());
        when(units.findByAbbreviation(any())).thenReturn(Optional.empty());
        when(units.findShipped(there)).thenReturn(Optional.of(
                new UnitView(1, 0, "There", "There", "x", UnitKind.WEIGHT, 0, null, true, 0)));

        assertThat(suggestion(content).content().amount()).isEqualByComparingTo(amount);
        assertThat(suggestion(content).content().unit().name()).isEqualTo("There");
    }

    @ParameterizedTest // never rounded, and pieces have no other unit
    @CsvSource({"0.05 g, KILOGRAM", "10 Stück, GRAM"})
    void anAmountThatDoesNotFitTheOtherUnit_isNone(String content, ShippedUnit there) {
        when(units.findShipped(any())).thenReturn(Optional.empty());
        when(units.findByAbbreviation(any())).thenReturn(Optional.empty());
        when(units.findShipped(there)).thenReturn(Optional.of(
                new UnitView(1, 0, "There", "There", "x", UnitKind.WEIGHT, 0, null, true, 0)));

        assertThat(suggestion(content).content()).isNull();
    }
}
