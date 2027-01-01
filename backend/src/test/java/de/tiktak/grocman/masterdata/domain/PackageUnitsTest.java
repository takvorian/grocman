package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.domain.PackageUnits.UnitOfKind;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Whether the content of a barcode is one package of its product (FM-P-4, D40, D85). */
class PackageUnitsTest {

    private static final long PACK = 1;
    private static final long GRAM = 2;
    private static final long TONNE = 3;
    private static final long PIECE = 4;
    private static final UnitOfKind PACKAGE = new UnitOfKind(PACK, UnitKind.PACKAGE);

    private static PackageUnits.Comparison compare(String ofOne, String content, long stockUnit) {
        return PackageUnits.compare(PACKAGE, new BigDecimal(content), GRAM, stockUnit, List.of(
                new CandidateConversion(1, PACK, GRAM, new BigDecimal(ofOne), ResolutionLevel.PRODUCT, false),
                new CandidateConversion(2, TONNE, GRAM, new BigDecimal(1_000_000), ResolutionLevel.GLOBAL, true)));
    }

    @ParameterizedTest // D85 a: as amounts of the stock, each rounded once
    @CsvSource({"453.59237,453.59237,true", "453.59237,453.59244,true", "453.59237,453.59245,false",
        "453.59237,453.59234,false", "333.333333,333.333333,true", "333.333333,333.33335,false"})
    void compare_roundsBothOnceInTheStockUnit(String ofOne, String content, boolean same) {
        assertThat(compare(ofOne, content, GRAM).isSame()).isEqualTo(same);
        assertThat(compare(ofOne, content, GRAM).ofOne()).isEqualByComparingTo(ofOne);
    }

    @ParameterizedTest // D85 a: a coarse stock unit decides as long as it has something to compare
    @CsvSource({"500,520,true", "500,560,false", "20,30,false", "20,20,true", "20,60,false"})
    void compare_inACoarseStockUnit(String ofOne, String content, boolean same) {
        assertThat(compare(ofOne, content, TONNE).isSame()).isEqualTo(same);
    }

    @ParameterizedTest // D85 a: nothing leads to the stock unit
    @CsvSource({"500,500.00004,true", "500,500.0001,false"})
    void compare_withoutAWayToTheStockUnit(String ofOne, String content, boolean same) {
        assertThat(compare(ofOne, content, PIECE).isSame()).isEqualTo(same);
    }

    @Test // FM-P-4: the product says nothing about its package in that unit
    void compare_withoutAWayFromThePackage() {
        assertThat(PackageUnits.compare(PACKAGE, BigDecimal.ONE, PIECE, GRAM, List.of())).isNull();
    }
}
