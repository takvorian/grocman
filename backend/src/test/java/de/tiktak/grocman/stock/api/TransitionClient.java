package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Merges and state changes, and the actions and transitions state changes need, for integration tests. */
public final class TransitionClient {

    public static final String MERGES = "/api/v1/stock/merges";
    public static final String STATE_CHANGES = "/api/v1/stock/state-changes";
    private static final String TRANSITIONS = "/api/v1/product-transitions";
    private static final String ACTIONS = "/api/v1/actions";
    private static final String STATES = "/api/v1/states";

    private final DivisionClient client;
    private final StockClient stock;

    public TransitionClient(DivisionClient client) {
        this.client = client;
        this.stock = client.stock();
    }

    public JsonNode action() throws Exception {
        return stock.createMaster(ACTIONS, "name", StockClient.unique("Cook"), "icon", "COOK", "active", true);
    }

    public void deactivateAction(JsonNode action) throws Exception {
        stock.putMaster(ACTIONS + "/" + id(action), body("version", action.get("version"), "name",
                action.get("name"), "icon", action.get("icon"), "active", false));
    }

    public void deactivateState(JsonNode state) throws Exception {
        stock.putMaster(STATES + "/" + id(state), body("version", state.get("version"), "name", state.get("name"),
                "color", state.get("color"), "active", false));
    }

    /** A transition of the product from fresh to a new state, which keeps the due date unless {@code more} differs. */
    public JsonNode transition(JsonNode product, Object... more) throws Exception {
        Map<String, Object> transition = body("productId", id(product), "dueMode", "KEEP");
        transition.putAll(body(more));
        if (!transition.containsKey("actionId")) {
            transition.put("actionId", id(action()));
        }
        if (!transition.containsKey("toStateId")) {
            transition.put("toStateId", id(stock.state()));
        }
        return stock.expect(stock.post(TRANSITIONS, transition, null, StockClient.MASTER), 201);
    }

    public static long actionOf(JsonNode transition) {
        return transition.at("/action/id").asLong();
    }

    /** One line for this entry and the action of the transition. */
    public static Map<String, Object> line(JsonNode entry, JsonNode transition, Object... more) {
        Map<String, Object> line = body("stockEntryId", id(entry), "actionId", actionOf(transition));
        line.putAll(body(more));
        return line;
    }

    /** The whole entry in the state the transition leads to. */
    public JsonNode changed(JsonNode entry, JsonNode transition) throws Exception {
        return client.book(STATE_CHANGES, DivisionClient.at("lines", List.of(line(entry, transition))))
                .at("/entries/0");
    }

    /** A merge of the entries as they were read. */
    public static Map<String, Object> merge(JsonNode... entries) {
        return DivisionClient.at("entries", List.of(entries).stream().map(entry -> body("stockEntryId", id(entry),
                "version", entry.get("version"))).toList());
    }
}
