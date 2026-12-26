package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.json.ExternalJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** FM-BC-6: the paths of a freely configured service. */
class JsonPathTest {

    private static final JsonNode ROOT = new ExternalJson().mapper().readTree("""
            {"product": {"name": "Milk", "odd name": "x", "größe": "1 l", "nothing": null},
             "list": [{"id": "1", "value": "one"}, {"id": 2, "value": "two"}, {"id": "2", "value": "late"}, 7]}""");

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            $.product.name                      | Milk
            $['product']['odd name']            | x
            $.product.größe                     | 1 l
            $.list[0].value                     | one
            $.list[?(@.id=='1')].value          | one
            $.list[?(@.id == 2)].value          | two
            $.list[3]                           | 7
            " $.product.name "                  | Milk
            """)
    void aPath_leadsToItsValue(String path, String value) {
        assertThat(JsonPath.parse(path).orElseThrow().find(ROOT)).map(JsonNode::asString).contains(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"$.product.missing", "$.product.name.deeper", "$.list[99]", "$.product[0]",
            "$.product.nothing", "$.list[?(@.id=='9')]", "$.product.name[?(@.id=='9')]"})
    void aPathIntoNothing_findsNothing(String path) {
        assertThat(JsonPath.parse(path).orElseThrow().find(ROOT)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "product.name", "$product", "$.", "$..name", "$.*", "$.list[*]", "$.list[-1]",
            "$.list[0", "$.list[?(@.id=~/x/)]", "$.a b", "$.list[1234567]"})
    void anotherText_isNoPath(String text) {
        assertThat(JsonPath.parse(text)).isEmpty();
    }

    @Test
    void aPathThatIsTooLong_isRefused() {
        assertThat(JsonPath.parse("$" + ".a".repeat(200))).isEmpty();
    }
}
