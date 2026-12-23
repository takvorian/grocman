package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** FM-NU-5: nutrition values of amounts, their rounding and the cases without a result. */
class NutritionServiceTest {

    private static final long PRODUCT = 7;
    private static final long GRAM = 1;
    private static final long PIECE = 2;
    private static final long SLICE = 3;
    private static final long BUNCH = 4;
    private static final ConversionContext CONTEXT = ConversionContext.forProduct(PRODUCT, null);

    private final ProductRepository products = mock(ProductRepository.class);
    private final UnitConversionRepository conversions = mock(UnitConversionRepository.class);
    private final UnitRepository units = mock(UnitRepository.class);
    private final Product product = mock(Product.class);
    private final Map<Long, Unit> known = Map.of(GRAM, unit(GRAM), PIECE, unit(PIECE), SLICE, unit(SLICE), BUNCH,
            unit(BUNCH));
    private final NutritionService service = new NutritionService(products,
            new UnitConversionResolver(conversions, units, products));

    NutritionServiceTest() {
        when(products.findById(PRODUCT)).thenReturn(Optional.of(product));
        when(units.findAllById(any())).thenAnswer(call -> List.copyOf(known.values()));
        UnitConversion piece = conversion(PIECE, GRAM, "60");
        UnitConversion slice = conversion(PIECE, SLICE, "7");
        when(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, PRODUCT))
                .thenReturn(List.of(piece, slice));
    }

    private static Unit unit(long id) {
        Unit unit = mock(Unit.class);
        when(unit.getId()).thenReturn(id);
        when(unit.getName()).thenReturn("Unit " + id);
        return unit;
    }

    private UnitConversion conversion(long from, long to, String factor) {
        UnitConversion conversion = mock(UnitConversion.class);
        Unit fromUnit = known.get(from);
        Unit toUnit = known.get(to);
        when(conversion.getId()).thenReturn(from * 10 + to);
        when(conversion.getFromUnit()).thenReturn(fromUnit);
        when(conversion.getToUnit()).thenReturn(toUnit);
        when(conversion.getFactor()).thenReturn(new BigDecimal(factor));
        return conversion;
    }

    private void givenTable(String refAmount, NutritionValues values) {
        Unit gram = known.get(GRAM);
        when(product.getNutritionRefUnit()).thenReturn(gram);
        when(product.getNutritionRefAmount()).thenReturn(new BigDecimal(refAmount));
        when(product.getNutritionValues()).thenReturn(values);
    }

    private static NutritionValues energyAndFat(String energyKcal, String fat) {
        return new NutritionValues(new BigDecimal(energyKcal), new BigDecimal(fat), null, null, null, null, null, null);
    }

    private List<NutritionOfAmount> ofAmounts(NutritionQuery... amounts) {
        return service.ofAmounts(PRODUCT, List.of(amounts), CONTEXT);
    }

    private static NutritionQuery amount(String amount, long unitId) {
        return new NutritionQuery(new BigDecimal(amount), unitId);
    }

    @Test // FM-NU-5: many amounts, one load of the conversions per level; unknown values stay unknown, zero is zero
    void amounts_areComputedWithOneLoad() {
        givenTable("100", energyAndFat("155", "11"));

        List<NutritionOfAmount> results = ofAmounts(amount("2", PIECE), amount("50", GRAM), amount("0", PIECE),
                amount("1", BUNCH));

        assertThat(results).containsExactly(
                new NutritionOfAmount.Computed(energyAndFat("186.0000", "13.2000")),
                new NutritionOfAmount.Computed(energyAndFat("77.5000", "5.5000")),
                new NutritionOfAmount.Computed(energyAndFat("0.0000", "0.0000")),
                new NutritionOfAmount.NotComputable(NutritionGap.NO_CONVERSION));
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, PRODUCT);
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL,
                UnitConversion.GLOBAL_OWNER);
    }

    @Test // FM-NU-5: exact along the path, rounded once: a slice is 60/7 g, stored as 8.5714 g it would give 7.7143
    void values_areRoundedOnceAtTheEnd() {
        givenTable("0.0001", energyAndFat("0.0001", "0.0009"));

        assertThat(ofAmounts(amount("1", SLICE)))
                .containsExactly(new NutritionOfAmount.Computed(energyAndFat("8.5714", "77.1429")));
        givenTable("3", energyAndFat("1", "2"));
        assertThat(ofAmounts(amount("1", GRAM)))
                .containsExactly(new NutritionOfAmount.Computed(energyAndFat("0.3333", "0.6667")));
        givenTable("1", energyAndFat("0.5", "0.4999"));
        assertThat(ofAmounts(amount("0.0001", GRAM))).as("half up")
                .containsExactly(new NutritionOfAmount.Computed(energyAndFat("0.0001", "0.0000")));
    }

    @Test // FM-NU-5: never an exception, never an estimate
    void gaps_areResults() {
        assertThat(ofAmounts(amount("1", PIECE)))
                .containsExactly(new NutritionOfAmount.NotComputable(NutritionGap.NO_NUTRITION_TABLE));
        givenTable("1", energyAndFat("155", "11"));
        assertThat(ofAmounts(amount("99999999999", PIECE), amount("99999999999", GRAM), amount("1", GRAM)))
                .containsExactly(new NutritionOfAmount.NotComputable(NutritionGap.OUT_OF_RANGE),
                        new NutritionOfAmount.NotComputable(NutritionGap.OUT_OF_RANGE),
                        new NutritionOfAmount.Computed(energyAndFat("155.0000", "11.0000")));
        assertThat(ofAmounts()).isEmpty();
    }

    @Test // API-C-4
    void unknownProduct_isNotFound() {
        assertThatThrownBy(() -> service.ofAmounts(8, List.of(), ConversionContext.global()))
                .isInstanceOf(NotFoundException.class);
    }
}
