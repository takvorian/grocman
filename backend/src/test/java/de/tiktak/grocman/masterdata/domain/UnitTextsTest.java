package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Q-I18N-7, FM-U-7: labels of the enums shown to users and the names of every shipped unit exist in both languages. */
class UnitTextsTest {

    private final PropertiesMessageResolver messages = new PropertiesMessageResolver();

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void enumLabelsAndShippedNames_exist(String language) {
        Locale locale = Locale.forLanguageTag(language);
        Stream<String> keys = Stream.of(
                Arrays.stream(UnitKind.values()).map(value -> "common.enum.UnitKind." + value.name()),
                Arrays.stream(ConversionScope.values()).map(value -> "common.enum.ConversionScope." + value.name()),
                Arrays.stream(ResolutionLevel.values()).map(value -> "common.enum.ResolutionLevel." + value.name()),
                Arrays.stream(ShippedUnit.values()).flatMap(unit -> Stream.of(unit.nameKey(), unit.pluralKey(),
                        unit.abbreviationKey()))).flatMap(stream -> stream);

        assertThat(keys).allSatisfy(key -> assertThat(messages.resolve(key, locale)).as(key).isNotEqualTo(key));
    }
}
