package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** FM-U-8: the display forms of the resolver against the database, with units and conversions of this test only. */
@IntegrationTest
@Import(TestRecordUses.class)
class UnitConversionResolverIT {

    @Autowired
    private UnitService units;

    @Autowired
    private UnitConversionService conversions;

    @Autowired
    private UnitConversionResolver resolver;

    @Test // FM-U-8: a list converts every amount it can and reports the others without exception
    void tryResolveAll_convertsWhatItCan() {
        long box = unit("Box");
        long piece = unit("Piece");
        long dozen = unit("Dozen");
        long alone = unit("Alone");
        conversions.createGlobal(new ConversionDraft(box, piece, new BigDecimal("30"), null));
        conversions.createGlobal(new ConversionDraft(dozen, piece, new BigDecimal("12"), null));

        List<Resolution> resolutions = resolver.tryResolveAll(List.of(
                new ConversionQuery(new BigDecimal("2"), box, dozen),
                new ConversionQuery(new BigDecimal("6"), piece, dozen),
                new ConversionQuery(BigDecimal.ONE, box, alone),
                new ConversionQuery(new BigDecimal("99999999999"), box, piece)), ConversionContext.global());

        assertThat(resolutions.get(0)).isInstanceOfSatisfying(Resolution.Resolved.class, resolved -> {
            assertThat(resolved.result().result()).isEqualTo(new BigDecimal("5.0000"));
            assertThat(resolved.result().steps()).hasSize(2);
        });
        assertThat(resolutions.get(1)).isInstanceOfSatisfying(Resolution.Resolved.class,
                resolved -> assertThat(resolved.result().result()).isEqualTo(new BigDecimal("0.5000")));
        assertThat(resolutions.get(2)).isInstanceOf(Resolution.NoPath.class);
        assertThat(resolutions.get(3)).isInstanceOf(Resolution.OutOfRange.class);
        assertThat(resolver.tryResolve(BigDecimal.ONE, alone, box, ConversionContext.global()))
                .isInstanceOf(Resolution.NoPath.class);
    }

    private long unit(String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return units.create(new UnitDraft(name + " " + suffix, name + "s " + suffix, name.charAt(0) + suffix,
                UnitKind.COUNT, 0, null, true)).id();
    }
}
