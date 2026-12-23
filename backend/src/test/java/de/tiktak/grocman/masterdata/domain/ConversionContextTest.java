package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** FM-U-3: the order of the levels barcode → product → parent product → global, and the rules of a candidate. */
class ConversionContextTest {

    private static final ConversionContext.Level GLOBAL = new ConversionContext.Level(ResolutionLevel.GLOBAL,
            ConversionScope.GLOBAL, UnitConversion.GLOBAL_OWNER);

    @Test
    void global_hasOnlyTheGlobalLevel() {
        assertThat(ConversionContext.global().levels()).containsExactly(GLOBAL);
    }

    @Test
    void barcode_comesBeforeProductParentAndGlobal() {
        assertThat(ConversionContext.forBarcode(7, 3, 2L).levels()).containsExactly(
                new ConversionContext.Level(ResolutionLevel.BARCODE, ConversionScope.BARCODE, 7),
                new ConversionContext.Level(ResolutionLevel.PRODUCT, ConversionScope.PRODUCT, 3),
                new ConversionContext.Level(ResolutionLevel.PARENT_PRODUCT, ConversionScope.PRODUCT, 2),
                GLOBAL);
        assertThat(ConversionContext.forProduct(3, null).levels()).containsExactly(
                new ConversionContext.Level(ResolutionLevel.PRODUCT, ConversionScope.PRODUCT, 3), GLOBAL);
    }

    @Test
    void levels_mustBeOrderedDistinctAndEndGlobal() {
        ConversionContext.Level product = new ConversionContext.Level(ResolutionLevel.PRODUCT,
                ConversionScope.PRODUCT, 3);

        assertThatThrownBy(() -> new ConversionContext(List.of(GLOBAL, product)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConversionContext(List.of(product, product, GLOBAL)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConversionContext(List.of(product))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConversionContext(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test // FM-U-1: a conversion connects two different units with a factor greater than 0
    void candidate_needsTwoUnitsAndAPositiveFactor() {
        assertThatThrownBy(() -> new CandidateConversion(1, 2, 2, BigDecimal.ONE, ResolutionLevel.GLOBAL,
                false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CandidateConversion(1, 2, 3, BigDecimal.ZERO, ResolutionLevel.GLOBAL,
                false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CandidateConversion(1, 2, 3, BigDecimal.ONE.negate(), ResolutionLevel.GLOBAL,
                false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
