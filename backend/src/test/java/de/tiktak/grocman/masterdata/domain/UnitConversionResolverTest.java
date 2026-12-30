package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * FM-U-8, FM-U-3: the resolver's display forms. Without exceptions for "no path" and "out of range", and for many
 * amounts with one load of the conversions per context: one query per level and one for the units, however many
 * amounts.
 */
class UnitConversionResolverTest {

    private static final long PRODUCT = 77;
    private static final long PACKAGE = 1;
    private static final long GRAM = 2;
    private static final long KILOGRAM = 3;
    private static final long BULB = 4;
    private static final long CLOVE = 5;
    private static final long MISSING = 99;

    private final UnitConversionRepository conversions = mock(UnitConversionRepository.class);
    private final UnitRepository units = mock(UnitRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final UnitConversionResolver resolver = new UnitConversionResolver(conversions, units, products);
    private final Map<Long, Unit> known = Map.of(PACKAGE, unit(PACKAGE, "Package"), GRAM, unit(GRAM, "Gram"),
            KILOGRAM, unit(KILOGRAM, "Kilogram"), BULB, unit(BULB, "Bulb"), CLOVE, unit(CLOVE, "Clove"));

    private final UnitConversion ownPackage = conversion(11, PACKAGE, GRAM, "500");
    private final UnitConversion perKilogram = conversion(12, KILOGRAM, GRAM, "1000");

    UnitConversionResolverTest() {
        when(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, PRODUCT))
                .thenReturn(List.of(ownPackage));
        when(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL, UnitConversion.GLOBAL_OWNER))
                .thenReturn(List.of(perKilogram));
        when(units.findById(anyLong())).thenAnswer(call -> Optional.ofNullable(known.get(call.<Long>getArgument(0))));
        when(units.findAllById(any())).thenAnswer(call -> {
            List<Unit> found = new ArrayList<>();
            call.<Collection<Long>>getArgument(0)
                    .forEach(id -> Optional.ofNullable(known.get(id)).ifPresent(found::add));
            return found;
        });
    }

    @Test // FM-U-8: many amounts, every outcome, one load of the conversions and one of the units
    void tryResolveAll_loadsOncePerCall() {
        ConversionContext context = ConversionContext.forProduct(PRODUCT, null);

        List<Resolution> resolutions = resolver.tryResolveAll(List.of(
                new ConversionQuery(new BigDecimal("3"), PACKAGE, KILOGRAM),
                new ConversionQuery(new BigDecimal("1"), BULB, CLOVE),
                new ConversionQuery(new BigDecimal("99999999999"), KILOGRAM, GRAM),
                new ConversionQuery(new BigDecimal("250"), GRAM, KILOGRAM),
                new ConversionQuery(new BigDecimal("2"), BULB, BULB)), context);

        assertThat(resolutions).hasSize(5);
        assertThat(resolutions.get(0)).isInstanceOfSatisfying(Resolution.Resolved.class, resolved -> {
            assertThat(resolved.result().result()).isEqualTo(new BigDecimal("1.5000"));
            assertThat(resolved.result().steps()).extracting(step -> step.toUnit().name())
                    .containsExactly("Gram", "Kilogram");
            assertThat(resolved.result().steps()).extracting(ConversionResult.ResolvedStep::level)
                    .containsExactly(ResolutionLevel.PRODUCT, ResolutionLevel.GLOBAL);
        });
        assertThat(resolutions.get(1)).isInstanceOfSatisfying(Resolution.NoPath.class, noPath -> {
            assertThat(noPath.fromUnit().name()).isEqualTo("Bulb");
            assertThat(noPath.toUnit().name()).isEqualTo("Clove");
        });
        assertThat(resolutions.get(2)).isInstanceOfSatisfying(Resolution.OutOfRange.class,
                outOfRange -> assertThat(outOfRange.fromUnit().id()).isEqualTo(KILOGRAM));
        assertThat(resolutions.get(3)).isInstanceOfSatisfying(Resolution.Resolved.class,
                resolved -> assertThat(resolved.result().result()).isEqualTo(new BigDecimal("0.2500")));
        assertThat(resolutions.get(4)).isInstanceOfSatisfying(Resolution.Resolved.class,
                resolved -> assertThat(resolved.result().steps()).isEmpty());
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, PRODUCT);
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL,
                UnitConversion.GLOBAL_OWNER);
        verify(units, times(1)).findAllById(any());
        verifyNoMoreInteractions(conversions, units);
    }

    @Test // FM-U-8: an empty list needs no unit
    void tryResolveAll_ofNothing_isEmpty() {
        assertThat(resolver.tryResolveAll(List.of(), ConversionContext.global())).isEmpty();
        verify(units, times(0)).findAllById(any());
    }

    @Test // FM-U-8: unknown units are named by their position
    void tryResolveAll_withUnknownUnits_isAFieldError() {
        assertThatThrownBy(() -> resolver.tryResolveAll(List.of(
                new ConversionQuery(BigDecimal.ONE, GRAM, KILOGRAM),
                new ConversionQuery(BigDecimal.ONE, MISSING, MISSING)), ConversionContext.global()))
                .isInstanceOfSatisfying(ValidationException.class, rejected -> assertThat(rejected.getViolations())
                        .containsExactly(new FieldViolation("[1].from", ErrorCodes.FIELD_UNIT_UNKNOWN),
                                new FieldViolation("[1].to", ErrorCodes.FIELD_UNIT_UNKNOWN)));
    }

    @Test // FM-U-8, FM-U-4: one amount without exception; the throwing form reports the same as 422
    void tryResolve_reportsWithoutException() {
        assertThat(resolver.tryResolve(BigDecimal.ONE, BULB, CLOVE, ConversionContext.global()))
                .isEqualTo(new Resolution.NoPath(UnitSummary.of(known.get(BULB)), UnitSummary.of(known.get(CLOVE))));
        assertThat(resolver.tryResolve(new BigDecimal("99999999999"), KILOGRAM, GRAM, ConversionContext.global()))
                .isInstanceOf(Resolution.OutOfRange.class);
        assertThat(resolver.tryResolve(BigDecimal.ONE, PACKAGE, GRAM, ConversionContext.global()))
                .isInstanceOf(Resolution.NoPath.class); // the package conversion belongs to the product

        assertThatThrownBy(() -> resolver.resolve(BigDecimal.ONE, BULB, CLOVE, ConversionContext.global()))
                .isInstanceOfSatisfying(BusinessRuleException.class, rejected -> {
                    assertThat(rejected.getCode()).isEqualTo(ErrorCodes.CONVERSION_NOT_FOUND);
                    assertThat(rejected.getArgs()).containsExactly("Bulb", "Clove", "\u2013");
                });
        Product garlic = mock(Product.class);
        when(garlic.getName()).thenReturn("Garlic");
        when(products.findById(PRODUCT)).thenReturn(Optional.of(garlic));
        for (ConversionContext context : List.of(ConversionContext.forProduct(PRODUCT, 78L),
                ConversionContext.forBarcode(79L, PRODUCT, 78L))) { // FM-U-4: the product is named
            assertThatThrownBy(() -> resolver.resolve(BigDecimal.ONE, BULB, CLOVE, context))
                    .isInstanceOfSatisfying(BusinessRuleException.class,
                            rejected -> assertThat(rejected.getArgs()).containsExactly("Bulb", "Clove", "Garlic"));
        }
        assertThatThrownBy(() -> resolver.resolve(new BigDecimal("99999999999"), KILOGRAM, GRAM,
                ConversionContext.global())).isInstanceOfSatisfying(BusinessRuleException.class,
                        rejected -> assertThat(rejected.getCode()).isEqualTo(ErrorCodes.CONVERSION_OUT_OF_RANGE));
        assertThatThrownBy(() -> resolver.tryResolve(BigDecimal.ONE, MISSING, GRAM, ConversionContext.global()))
                .isInstanceOf(ValidationException.class);
    }

    private static ConversionSum.Part part(String amount, long unitId, ConversionContext context) {
        return new ConversionSum.Part(new BigDecimal(amount), unitId, context);
    }

    @Test // FM-P-2, FM-S-3: exact, rounded once at the end, each part by its own conversions, one load for all sums
    void sumEach_addsExactlyAndRoundsOnce() {
        ConversionContext ofProduct = ConversionContext.forProduct(PRODUCT, null);
        when(ownPackage.getScopeOwnerId()).thenReturn(PRODUCT);
        ConversionContext global = ConversionContext.global();
        UnitConversion grams = conversion(13, BULB, GRAM, "3");
        when(conversions.findByScopeTypeAndScopeOwnerIdIn(any(), any())).thenAnswer(call -> {
            List<UnitConversion> found = new ArrayList<>(
                    call.getArgument(0) == ConversionScope.PRODUCT ? List.of(ownPackage) : List.of(perKilogram, grams));
            return found;
        });

        List<ConvertedSum> sums = resolver.sumEach(List.of(
                new ConversionSum(List.of(part("1", GRAM, global), part("1", GRAM, global), part("1", GRAM, global)),
                        BULB),
                new ConversionSum(List.of(part("0.04", GRAM, global), part("0.04", GRAM, global)), KILOGRAM),
                new ConversionSum(List.of(part("2", PACKAGE, ofProduct), part("0.5", KILOGRAM, global)), KILOGRAM),
                new ConversionSum(List.of(part("7.5", CLOVE, global)), CLOVE)));

        assertThat(sums).containsExactly(new ConvertedSum(new BigDecimal("1.0000"), true), // not three times 0.3333
                new ConvertedSum(new BigDecimal("0.0001"), true), // each alone would be 0
                new ConvertedSum(new BigDecimal("1.5000"), true),
                new ConvertedSum(new BigDecimal("7.5000"), true)); // its own unit needs no conversion
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerIdIn(ConversionScope.PRODUCT, Set.of(PRODUCT));
        verify(conversions, times(1)).findByScopeTypeAndScopeOwnerIdIn(ConversionScope.GLOBAL,
                Set.of(UnitConversion.GLOBAL_OWNER));
        verifyNoMoreInteractions(conversions);
    }

    @Test // FM-P-2, FM-U-4: a part without a conversion is left out and said so, never taken as it is
    void sumEach_namesAnIncompleteSum() {
        when(conversions.findByScopeTypeAndScopeOwnerIdIn(any(), any())).thenReturn(List.of(perKilogram));
        ConversionContext global = ConversionContext.global();

        assertThat(resolver.sumEach(List.of(
                new ConversionSum(List.of(part("500", GRAM, global), part("3", BULB, global)), KILOGRAM),
                new ConversionSum(List.of(part("3", BULB, global)), KILOGRAM),
                new ConversionSum(List.of(), KILOGRAM)))).containsExactly(
                        new ConvertedSum(new BigDecimal("0.5000"), false),
                        new ConvertedSum(new BigDecimal("0.0000"), false),
                        new ConvertedSum(new BigDecimal("0.0000"), true));
        assertThat(resolver.sumEach(List.of())).isEmpty();
    }

    private static Unit unit(long id, String name) {
        Unit unit = mock(Unit.class);
        when(unit.getId()).thenReturn(id);
        when(unit.getName()).thenReturn(name);
        when(unit.getNamePlural()).thenReturn(name + "s");
        when(unit.getAbbreviation()).thenReturn(name.toLowerCase(Locale.ROOT));
        when(unit.getDecimals()).thenReturn(2);
        when(unit.getKind()).thenReturn(id == GRAM || id == KILOGRAM ? UnitKind.WEIGHT : UnitKind.COUNT);
        when(unit.isActive()).thenReturn(true);
        return unit;
    }

    private UnitConversion conversion(long id, long from, long to, String factor) {
        UnitConversion conversion = mock(UnitConversion.class);
        when(conversion.getId()).thenReturn(id);
        Unit fromUnit = known.get(from);
        Unit toUnit = known.get(to);
        when(conversion.getFromUnit()).thenReturn(fromUnit);
        when(conversion.getToUnit()).thenReturn(toUnit);
        when(conversion.getFactor()).thenReturn(new BigDecimal(factor));
        return conversion;
    }
}
