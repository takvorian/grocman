package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.NameDirectory.Entry;
import java.util.List;
import org.junit.jupiter.api.Test;

/** W06.5: records are named in a file so that it finds exactly them again. */
class NameDirectoryTest {

    @Test // W06.5: units also by abbreviation; names go before abbreviations
    void find_prefersTheFirstName() {
        NameDirectory units = new NameDirectory(List.of(new Entry(1, List.of("Gram", "g")),
                new Entry(2, List.of("Glass", "Gram")), new Entry(3, List.of("G", "x"))));

        assertThat(units.find(" gräm ")).containsExactly(1L);
        assertThat(units.find("g")).containsExactly(3L);
        assertThat(units.find("X")).containsExactly(3L);
        assertThat(units.find("litre")).isEmpty();
        assertThat(units.findByName("x")).isEmpty();
        assertThat(units.findByName("glass")).contains(2L);
        assertThat(new NameDirectory(List.of()).findByName("glass")).isEmpty();
    }

    @Test // W06.5, FM-K-4: a tag that shares its name is written with its key type, or by id
    void nameOf_isUnambiguous() {
        NameDirectory tags = new NameDirectory(List.of(new Entry(1, List.of("Bio", "Diet: Bio")),
                new Entry(2, List.of("Bio", "Label: Bio")), new Entry(3, List.of("Raw", "Diet: Raw")),
                new Entry(4, List.of("Same")), new Entry(5, List.of("Same"))));

        assertThat(tags.find("bio")).containsExactly(1L, 2L);
        assertThat(tags.nameOf(1)).isEqualTo("Diet: Bio");
        assertThat(tags.nameOf(3)).isEqualTo("Raw");
        assertThat(tags.nameOf(5)).isEqualTo("#5");
        assertThat(tags.find("#5")).containsExactly(5L);
        assertThat(tags.find("#6")).isEmpty();
        assertThat(tags.nameOf(6)).isEqualTo("#6");
    }

    @Test // W06.5: names with the separator of the tags
    void tags_areSplitAndEscaped() {
        assertThat(ProductNames.splitTags("a| b\\|c |d\\\\||\\")).containsExactly("a", " b|c ", "d\\", "\\");
    }
}
