package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Comparison keys of names that must be unique: case and accents ignored, the same on every database. */
class UniqueNamesTest {

    @Test
    void caseAccentsAndWhitespace_areIgnored() {
        assertThat(UniqueNames.comparisonKey("Gäste")).isEqualTo("gaste");
        assertThat(UniqueNames.comparisonKey("  GÄSTE ")).isEqualTo("gaste");
        assertThat(UniqueNames.comparisonKey("Crème\tbrûlée   Fan")).isEqualTo("creme brulee fan");
        assertThat(UniqueNames.comparisonKey("Straße")).isEqualTo(UniqueNames.comparisonKey("STRASSE"));
        assertThat(UniqueNames.comparisonKey("ﬁle")).isEqualTo("file");
    }

    @Test
    void differentNames_stayDifferent() {
        assertThat(UniqueNames.comparisonKey("Gäste")).isNotEqualTo(UniqueNames.comparisonKey("Gast"));
        assertThat(UniqueNames.comparisonKey("a b")).isNotEqualTo(UniqueNames.comparisonKey("ab"));
    }

    @Test
    void displayName_keepsWhatWasTypedTrimmed() {
        assertThat(UniqueNames.displayName("  Gäste  Zimmer ")).isEqualTo("Gäste  Zimmer");
    }
}
