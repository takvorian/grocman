package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** FM-BC-2, FM-P-5: names that probably mean the same. */
class NameSimilarityTest {

    private static final double SIMILAR = 0.7;

    @ParameterizedTest
    @CsvSource({"Schokoladen, Schokolade", "MILCH, Haltbare Milch 1.5 %", "Käse, kase", "Milch und Käse, Käse",
            "Coca-Cola, Coca Cola 0.33 l", "Haferfloken, Haferflocken",
            "Joghurt natur, Naturjoghurt", "Bio Joghurt natur, Bio Naturjoghurt", "Tomaten Mark, Tomatenmark",
            "Schokolade Pudding, Schokoladenpudding"})
    void likeNames_areSimilar(String one, String other) {
        assertThat(NameSimilarity.of(one, other)).isGreaterThan(SIMILAR)
                .isEqualTo(NameSimilarity.of(other, one));
    }

    @ParameterizedTest
    @CsvSource({"Milch, Milchreis", "Butter, Brot", "Tee und Kaffee, Obst und Gemüse", "500 g, 500 ml", "'', Milch",
            "p, Pfeffer", "Rindfleisch, Fleischwurst", "Erdbeer Joghurt, Himbeer Joghurt",
            "Spaghetti Barilla, Spaghettoni Barilla", "Erdbeerjoghurt, Himbeer Joghurt",
            "Himbeerjoghurt, Erdbeer Joghurt", "Spaghettonibarilla, Spaghetti Barilla",
            "Bio Erdbeerjoghurt, Bio Himbeer Joghurt", "Vollmilchschokolade, Milch Schokolade",
            "Zitronenlimonade, Orangen Limonade"})
    void otherNames_areNot(String one, String other) {
        assertThat(NameSimilarity.of(one, other)).isLessThan(SIMILAR);
    }

    @Test
    void theCloserName_isMoreSimilar() {
        assertThat(NameSimilarity.of("Milch", "Milch")).isEqualTo(1)
                .isGreaterThan(NameSimilarity.of("Milch", "Haltbare Milch"));
    }
}
