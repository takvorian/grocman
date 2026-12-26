package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FM-NU-1 and FM-NU-4: energy in kJ and implausible values. */
class NutritionValuesTest {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static NutritionValues values(String fat, String saturated, String carbohydrates, String sugar,
            String fibre, String protein, String salt) {
        return new NutritionValues(null, number(fat), number(saturated), number(carbohydrates), number(sugar),
                number(fibre), number(protein), number(salt));
    }

    private static BigDecimal number(String text) {
        return text == null ? null : new BigDecimal(text);
    }

    @ParameterizedTest // FM-NU-1, sketch W04: 155 kcal are 649 kJ; unknown stays unknown, 0 stays 0
    @CsvSource({"155, 649", "0, 0", "0.1, 0", "0.12, 1", "884, 3699", ","})
    void energyKj_isDerivedFromKcal(String kcal, String expected) {
        NutritionValues values = new NutritionValues(number(kcal), null, null, null, null, null, null, null);

        assertThat(values.energyKj()).isEqualTo(number(expected));
    }

    @Test // FM-NU-4: a part above its whole; equal values are fine
    void partsAboveTheirWhole_areWarnings() {
        assertThat(values("10", "10.0001", "5", "5.1", null, null, null).warnings(HUNDRED)).containsExactlyInAnyOrder(
                NutritionWarning.SATURATED_FAT_EXCEEDS_FAT, NutritionWarning.SUGAR_EXCEEDS_CARBOHYDRATES);
        assertThat(values("10", "10.0", "5", "5", null, null, null).warnings(HUNDRED)).isEmpty();
    }

    @Test // FM-NU-1, FM-NU-4: an unknown whole is not 0, so its part is not judged
    void unknownWhole_isNoWarning() {
        assertThat(values(null, "3", null, "4", null, null, null).warnings(HUNDRED)).isEmpty();
        assertThat(NutritionValues.UNKNOWN.warnings(HUNDRED)).isEmpty();
    }

    @Test // FM-NU-4: fat, carbohydrates, fibre, protein and salt together; the "of which" values do not count again
    void sumAboveTheReference_isAWarning() {
        assertThat(values("50", "40", "30", "30", "10", "8", "2").warnings(HUNDRED)).isEmpty();
        assertThat(values("50", "40", "30", "30", "10", "8", "2.0001").warnings(HUNDRED))
                .containsExactly(NutritionWarning.SUM_EXCEEDS_REFERENCE);
        assertThat(values("60", null, "50", null, null, null, null).warnings(HUNDRED))
                .containsExactly(NutritionWarning.SUM_EXCEEDS_REFERENCE);
    }

    @Test // FM-NU-4: a reference that cannot be converted into grams leaves the sum unchecked, not the parts
    void referenceWithoutGrams_checksOnlyTheParts() {
        assertThat(values("90", "95", "90", null, null, null, null).warnings(null))
                .containsExactly(NutritionWarning.SATURATED_FAT_EXCEEDS_FAT);
    }

    @ParameterizedTest // FM-NU-3, D34 (e): a label that names only kJ; calculated back it names the same kJ
    @CsvSource({"180, 43.0", "649, 155.1", "0, 0.0"})
    void kilojoules_becomeKilocalories(BigDecimal kilojoules, BigDecimal kilocalories) {
        BigDecimal converted = NutritionValues.kcalOfKj(kilojoules);

        assertThat(converted).isEqualTo(kilocalories);
        assertThat(new NutritionValues(converted, null, null, null, null, null, null, null).energyKj())
                .isEqualByComparingTo(kilojoules);
    }
}
