package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** W04.2, D46: in which unit a price can be read. */
class ReadablePriceUnitsTest {

    private final UnitConversionRepository conversions = mock(UnitConversionRepository.class);
    private final ReadablePriceUnits readable = new ReadablePriceUnits(conversions);
    private final Unit gram = unit(1, UnitKind.WEIGHT, true);
    private final Unit kilogram = unit(2, UnitKind.WEIGHT, true);

    private static Unit unit(long id, UnitKind kind, boolean active) {
        Unit unit = mock(Unit.class);
        when(unit.getId()).thenReturn(id);
        when(unit.getKind()).thenReturn(kind);
        when(unit.isActive()).thenReturn(active);
        return unit;
    }

    private void convert(Unit from, Unit to, String factor) {
        stored(conversion(from, to, factor));
    }

    private static UnitConversion conversion(Unit from, Unit to, String factor) {
        UnitConversion conversion = mock(UnitConversion.class);
        when(conversion.getFromUnit()).thenReturn(from);
        when(conversion.getToUnit()).thenReturn(to);
        when(conversion.getFactor()).thenReturn(new BigDecimal(factor));
        return conversion;
    }

    private void stored(UnitConversion... all) {
        when(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.GLOBAL, UnitConversion.GLOBAL_OWNER))
                .thenReturn(List.of(all));
    }

    /** @param prices {@code null}: not comparable */
    private static PriceHistory history(Unit unit, String... prices) {
        UnitSummary summary = new UnitSummary(unit.getId(), "unit", "units", "u", 0, unit.getKind(), true);
        return new PriceHistory(null, null, summary, Stream.of(prices).map(price -> new PriceHistory.Entry(null,
                price == null ? null : new BigDecimal(price))).toList(), null);
    }

    @ParameterizedTest // D46: above 0 and below 0.10; one such price is enough
    @CsvSource({"0.0999, true", "0.0001, true", "0.1000, false", "2, false", "0.0000, false", ", false"})
    void smallPrices_areToldFromOthersInTheLargerUnit(String price, boolean larger) {
        convert(kilogram, gram, "1000.000000");

        assertThat(readable.largerFor(history(gram, "5", price)).isPresent()).isEqualTo(larger);
    }

    @Test // D46: a conversion says the same in both directions
    void conversionTheOtherWayRound_counts() {
        convert(gram, kilogram, "0.001000");

        assertThat(readable.largerFor(history(gram, "0.01"))).contains(kilogram);
    }

    @Test // W04.9, D46: the web takes the first of its units, which it reads by name
    void ofSeveral_theFirstByNameIsTaken() {
        Unit other = unit(3, UnitKind.WEIGHT, true);
        when(kilogram.getNormalizedName()).thenReturn("kilogram");
        when(other.getNormalizedName()).thenReturn("big gram");
        UnitConversion ofOther = conversion(gram, other, "0.001");
        UnitConversion ofKilogram = conversion(kilogram, gram, "1000");
        stored(ofKilogram, ofOther);

        assertThat(readable.largerFor(history(gram, "0.01"))).contains(other);
    }

    @Test // D46: only 1,000 times as large, active, and of the same kind
    void otherUnits_doNotCount() {
        PriceHistory small = history(gram, "0.01");
        convert(kilogram, gram, "500");
        assertThat(readable.largerFor(small)).isEmpty();
        convert(gram, kilogram, "0.002");
        assertThat(readable.largerFor(small)).isEmpty();
        convert(unit(3, UnitKind.WEIGHT, false), gram, "1000");
        assertThat(readable.largerFor(small)).isEmpty();
        convert(unit(4, UnitKind.VOLUME, true), gram, "1000");
        assertThat(readable.largerFor(small)).isEmpty();
        convert(kilogram, unit(5, UnitKind.WEIGHT, true), "1000");
        assertThat(readable.largerFor(small)).isEmpty();
    }

    @Test // D46: packages of every size compare only by weight and volume
    void pieces_stayPieces() {
        Unit piece = unit(6, UnitKind.COUNT, true);
        convert(unit(7, UnitKind.COUNT, true), piece, "1000");

        assertThat(readable.largerFor(history(piece, "0.01"))).isEmpty();
    }
}
