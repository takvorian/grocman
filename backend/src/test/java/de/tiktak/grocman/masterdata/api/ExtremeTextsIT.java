package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductImportClient.errors;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Texts as long as a request can be are refused in linear time (W06.5, W06.4): one cell must not keep a transaction
 * and its connection for hours.
 */
@IntegrationTest
class ExtremeTextsIT {

    private static final int TEN_MILLION = 10_000_000;
    private static final int TAGS_MAX_LENGTH = 32_767;
    /** Generous for a loaded machine, but days short of what quadratic effort needs. */
    private static final Duration LINEAR = Duration.ofSeconds(60);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private ProductImportClient csv;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        csv = new ProductImportClient(mvc, api);
    }

    /** No longer than an upload may be: 10 MiB in UTF-8. */
    private static Stream<Arguments> extremeTexts() {
        return Stream.of(Arguments.of("inner spaces", "x" + " ".repeat(TEN_MILLION) + "x"),
                Arguments.of("characters with a long key", "\uFDFA".repeat(TEN_MILLION / 3)),
                Arguments.of("apostrophes", "'".repeat(TEN_MILLION)),
                Arguments.of("accents", "a" + "\u0301\u0323".repeat(TEN_MILLION / 4)));
    }

    @ParameterizedTest // W06.5: an overlong cell is refused before it is normalised, with row and column
    @MethodSource("extremeTexts")
    void overlongCells_areRefusedAtOnce(String description, String text) throws Exception {
        long product = id(fixtures.createProduct());
        for (String column : List.of("name", "description", "parentProduct", "defaultStore", "keys", "minStockAmount",
                "active")) {
            JsonNode preview = assertTimeoutPreemptively(LINEAR,
                    () -> csv.preview("id," + column, product + "," + text), column);
            assertThat(errors(preview)).as(column).containsExactly("2: " + column + " " + switch (column) {
                case "name" -> "NAME_TOO_LONG";
                case "minStockAmount" -> "CSV_NUMBER_FORMAT";
                case "active" -> "VALUE_NOT_ALLOWED";
                default -> "TEXT_TOO_LONG";
            });
            assertThat(preview.toString()).as(column).hasSizeLessThan(1_000);
        }
    }

    @ParameterizedTest // W06.5: likewise for a row that names its product, and one refused has a name of normal length
    @MethodSource("extremeTexts")
    void overlongNameOfARow_isRefusedAtOnce(String description, String text) throws Exception {
        JsonNode preview = assertTimeoutPreemptively(LINEAR, () -> csv.preview("name,stockUnit", text + ",g"));

        assertThat(errors(preview)).containsExactly("2: name NAME_TOO_LONG");
        assertThat(preview.get("rows").get(0).has("action")).isFalse();
        assertThat(preview.get("rows").get(0).get("name").asString()).hasSizeLessThanOrEqualTo(100);
    }

    @Test // W06.5: a cell of tags has a limit of its own, which holds for all of its names together
    void tagsCell_isLimitedAsAWhole() throws Exception {
        long product = id(fixtures.createProduct());
        String tag = fixtures.key(fixtures.keyType("PRODUCT"), unique("Tag")).get("name").asString();
        String longest = tag + "|".repeat(TAGS_MAX_LENGTH - tag.length());

        assertThat(errors(csv.preview("id,keys", product + "," + longest))).isEmpty();
        assertThat(errors(csv.preview("id,keys", product + "," + longest + "|")))
                .containsExactly("2: keys TEXT_TOO_LONG");
    }

    @Test // W06.5: white space around a name is no part of it, however long; the inner spaces of a label text collapse
    void longWhitespace_isTrimmed() throws Exception {
        String name = unique("Trimmed");
        String spaces = " ".repeat(TEN_MILLION / 4);

        JsonNode preview = assertTimeoutPreemptively(LINEAR, () -> csv.preview("name,stockUnit,labelText",
                spaces + name + spaces + ",g,a" + spaces + "b"));

        assertThat(errors(preview)).isEmpty();
        assertThat(preview.get("rows").get(0).get("name").asString()).isEqualTo(name);
        assertThat(ProductImportClient.changes(preview)).contains("2: labelText none -> a b");
    }

    @Test // W06.4: a bulk change and a single save refuse such a name as fast
    void overlongName_isRefusedAtOnceBySaves() throws Exception {
        JsonNode product = fixtures.createProduct();
        String name = "x" + " ".repeat(TEN_MILLION) + "x";

        assertTimeoutPreemptively(LINEAR, () -> fixtures.assertViolations(api.patchJson(PRODUCTS, body("products",
                List.of(body("id", id(product), "version", 0, "name", name))), WRITER),
                "products[0].name:NAME_TOO_LONG"));
        assertTimeoutPreemptively(LINEAR, () -> fixtures.assertViolations(api.putJson(PRODUCTS + "/" + id(product),
                fixtures.update(product, "name", name), WRITER), "name:NAME_TOO_LONG"));
    }
}
