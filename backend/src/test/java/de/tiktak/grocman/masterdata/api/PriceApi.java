package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/** Calls of the price API for integration tests. */
final class PriceApi {

    static final String DAY = "2024-05-10";

    private final MasterDataClient api;
    private final ProductFixtures fixtures;

    PriceApi(MasterDataClient api, ProductFixtures fixtures) {
        this.api = api;
        this.fixtures = fixtures;
    }

    static String path(JsonNode product) {
        return PRODUCTS + "/" + id(product) + "/prices";
    }

    static String path(JsonNode product, JsonNode price) {
        return path(product) + "/" + id(price);
    }

    /** 2.00 for 500 g on {@link #DAY}, changed by {@code namesAndValues}; {@code null} removes a property. */
    Map<String, Object> price(Object... namesAndValues) {
        return with(body("date", DAY, "packPrice", new BigDecimal("2.00"), "packAmount", 500, "packUnitId",
                fixtures.unit(ShippedUnit.GRAM)), namesAndValues);
    }

    JsonNode create(JsonNode product, Object... namesAndValues) throws Exception {
        return api.create(path(product), price(namesAndValues));
    }

    ResultActions tryCreate(JsonNode product, Object... namesAndValues) throws Exception {
        return api.postJson(path(product), price(namesAndValues), WRITER);
    }

    ResultActions tryPatch(JsonNode product, JsonNode price, Object... namesAndValues) throws Exception {
        Map<String, Object> changes = body("version", price.get("version").asLong());
        for (int index = 0; index < namesAndValues.length; index += 2) {
            changes.put((String) namesAndValues[index], namesAndValues[index + 1]);
        }
        return api.patchJson(path(product, price), changes, WRITER);
    }

    JsonNode patch(JsonNode product, JsonNode price, Object... namesAndValues) throws Exception {
        return api.expect(tryPatch(product, price, namesAndValues), 200);
    }

    /** The whole history, unless {@code parameters} ({@code from=…&unit=…}) name a period. */
    JsonNode history(JsonNode product, String parameters) throws Exception {
        return api.getJson(path(product) + "?" + parameters);
    }

    JsonNode everything(JsonNode product) throws Exception {
        return history(product, "from=1900-01-01");
    }

    /** The prices of the entries per unit of the history as plain numbers, {@code -} for one that stands apart. */
    static List<String> prices(JsonNode history) {
        List<String> prices = new ArrayList<>();
        history.get("entries").forEach(entry -> prices.add(entry.has("price") ? number(entry.get("price")) : "-"));
        return prices;
    }

    static List<Long> ids(JsonNode history) {
        List<Long> ids = new ArrayList<>();
        history.get("entries").forEach(entry -> ids.add(id(entry.get("entry"))));
        return ids;
    }

    /** Without trailing zeros. */
    static String number(JsonNode value) {
        return new BigDecimal(value.asString()).stripTrailingZeros().toPlainString();
    }
}
