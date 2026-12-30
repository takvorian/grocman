package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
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
import java.util.stream.Stream;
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
        when(unit.getKind()).thenReturn(id == GRAM ? UnitKind.WEIGHT : UnitKind.COUNT);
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

    @Test // FM-NU-5: only the values have to fit, not the amount in the reference unit on the way to them
    void convertedAmountOutsideTheRange_isNoGap() {
        givenTable("99999999999", energyAndFat("155", "11"));
        assertThat(ofAmounts(amount("99999999999", PIECE))).as("6 * 10^12 g")
                .containsExactly(new NutritionOfAmount.Computed(energyAndFat("9300.0000", "660.0000")));
        givenTable("0.0001", energyAndFat("9000", "900"));
        UnitConversion crumb = conversion(GRAM, BUNCH, "1000000");
        when(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, PRODUCT)).thenReturn(List.of(crumb));
        assertThat(ofAmounts(amount("1", BUNCH))).as("0.000001 g")
                .containsExactly(new NutritionOfAmount.Computed(energyAndFat("90.0000", "9.0000")));
    }

    @Test // FM-NU-1, FM-NU-5: every value is the one of its own nutrient
    void everyNutrient_keepsItsPlace() {
        givenTable("100", nutrients("100", "10", "5", "40", "20", "3", "7", "1"));

        assertThat(ofAmounts(amount("200", GRAM))).containsExactly(new NutritionOfAmount.Computed(nutrients("200.0000",
                "20.0000", "10.0000", "80.0000", "40.0000", "6.0000", "14.0000", "2.0000")));
    }

    /** In the order of the record: energy, fat, saturated fat, carbohydrates, sugar, fibre, protein, salt. */
    private static NutritionValues nutrients(String... values) {
        BigDecimal[] all = Stream.of(values).map(BigDecimal::new).toArray(BigDecimal[]::new);
        return new NutritionValues(all[0], all[1], all[2], all[3], all[4], all[5], all[6], all[7]);
    }

    @Test // FM-NU-5: the conversions of another product would give plausible, wrong values: refused as a mistake
    void contextOfAnotherProduct_isRefused() {
        givenTable("100", energyAndFat("155", "11"));

        for (ConversionContext wrong : List.of(ConversionContext.global(), ConversionContext.forProduct(8, PRODUCT),
                ConversionContext.forBarcode(9, 8, PRODUCT))) {
            assertThatThrownBy(() -> service.ofAmounts(PRODUCT, List.of(amount("1", PIECE)), wrong))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(service.ofAmounts(PRODUCT, List.of(amount("1", GRAM)), ConversionContext.forBarcode(9, PRODUCT, 8L)))
                .hasSize(1);
    }

    @Test // API-C-4
    void unknownProduct_isNotFound() {
        assertThatThrownBy(() -> service.ofAmounts(8, List.of(), ConversionContext.forProduct(8, null)))
                .isInstanceOf(NotFoundException.class);
    }
}
