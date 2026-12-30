package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.ACTIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.LOCATIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STATES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** State transitions per product through the API (FM-ST-1, W09.2, W09.3, Q-SEC-5). */
@IntegrationTest
class ProductTransitionsIT {

    private static final String TRANSITIONS = "/api/v1/product-transitions";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private long product;
    private long cook;
    private long cooked;
    private long soaked;

    @BeforeEach
    void setUp() throws Exception {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        product = id(fixtures.createProduct());
        cook = action(true);
        cooked = state(true);
        soaked = state(true);
    }

    private long action(boolean active) throws Exception {
        return id(api.create(ACTIONS, body("name", unique("Cook"), "icon", "COOK", "active", active)));
    }

    private long state(boolean active) throws Exception {
        return id(api.create(STATES, body("name", unique("cooked"), "color", "#e8d5f0", "active", active)));
    }

    /** Fresh to cooked, keeping the due date. */
    private Map<String, Object> transition() {
        return body("productId", product, "actionId", cook, "toStateId", cooked, "dueMode", "KEEP");
    }

    private static Map<String, Object> forUpdate(Map<String, Object> body, long version) {
        return withVersion(with(with(body, "productId", null), "yieldFactor",
                body.getOrDefault("yieldFactor", 1)), version);
    }

    @Test // FM-ST-1, W09.2: every field is kept; what is left out means fresh, the same location, factor 1
    void transition_lifecycle() throws Exception {
        JsonNode cellar = fixtures.location();
        var created = api.postJson(TRANSITIONS, with(transition(), "fromStateId", soaked, "dueMode", "REPLACE",
                        "dueDays", 14, "targetLocationId", id(cellar), "yieldFactor", 1.2), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.product.id").value(product))
                .andExpect(jsonPath("$.action.id").value(cook))
                .andExpect(jsonPath("$.action.icon").value("COOK"))
                .andExpect(jsonPath("$.fromState.id").value(soaked))
                .andExpect(jsonPath("$.toState.id").value(cooked))
                .andExpect(jsonPath("$.toState.color").value("#E8D5F0"))
                .andExpect(jsonPath("$.dueMode").value("REPLACE"))
                .andExpect(jsonPath("$.dueDays").value(14))
                .andExpect(jsonPath("$.targetLocation.name").value(cellar.get("name").asString()))
                .andExpect(jsonPath("$.yieldFactor").value(1.2));
        String path = TRANSITIONS + "/" + id(api.read(created));
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        api.putJson(path, forUpdate(transition(), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.fromState").doesNotExist())
                .andExpect(jsonPath("$.dueDays").doesNotExist())
                .andExpect(jsonPath("$.targetLocation").doesNotExist())
                .andExpect(jsonPath("$.yieldFactor").value(1.0));
        api.getAs(path, READER).andExpect(status().isOk()).andExpect(jsonPath("$.dueMode").value("KEEP"));

        api.putJson(path, forUpdate(transition(), 0), WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
        api.putJson(path, forUpdate(transition(), 1), WRITER).andExpect(status().isNotFound());
        api.deleteAs(path, 1, WRITER).andExpect(status().isNotFound());
        api.postJson(path + "/copies", body("productIds", List.of(product)), WRITER)
                .andExpect(status().isNotFound());
    }

    @Test // FM-ST-1: at most one transition per product, action and from-state, "fresh" being one of them
    void sameOrigin_isRefused() throws Exception {
        api.create(TRANSITIONS, transition());
        JsonNode fromSoaked = api.create(TRANSITIONS, with(transition(), "fromStateId", soaked));

        for (Map<String, Object> second : List.of(with(transition(), "toStateId", soaked),
                with(transition(), "fromStateId", soaked))) {
            api.postJson(TRANSITIONS, second, WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.TRANSITION_EXISTS))
                    .andExpect(jsonPath("$.errors[0].field").value("actionId"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.TRANSITION_EXISTS));
        }
        api.putJson(TRANSITIONS + "/" + id(fromSoaked), forUpdate(transition(), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.TRANSITION_EXISTS));
        api.create(TRANSITIONS, with(transition(), "actionId", action(true)));
        api.create(TRANSITIONS, with(transition(), "productId", id(fixtures.createProduct())));
    }

    @Test // FM-ST-1, FM-ST-4: the states differ; REPLACE and EARLIEST need days, KEEP has none; values in range
    void rules_areChecked() throws Exception {
        fixtures.assertViolations(api.postJson(TRANSITIONS, with(transition(), "fromStateId", cooked, "dueDays", 3),
                WRITER), "toStateId:STATE_UNCHANGED", "dueDays:DUE_DATE_KEPT");
        fixtures.assertViolations(api.postJson(TRANSITIONS, with(transition(), "dueMode", "REPLACE"), WRITER),
                "dueDays:NOT_NULL");
        fixtures.assertViolations(api.postJson(TRANSITIONS, with(transition(), "dueMode", "EARLIEST"), WRITER),
                "dueDays:NOT_NULL");
        fixtures.assertViolations(api.postJson(TRANSITIONS, with(transition(), "dueMode", "EARLIEST", "dueDays", -1,
                "yieldFactor", 0), WRITER), "dueDays:POSITIVE_OR_ZERO", "yieldFactor:POSITIVE");
        fixtures.assertViolations(api.postJson(TRANSITIONS, Map.of(), WRITER), "productId:NOT_NULL",
                "actionId:NOT_NULL", "toStateId:NOT_NULL", "dueMode:NOT_NULL");
        api.create(TRANSITIONS, with(transition(), "dueMode", "EARLIEST", "dueDays", 0));
    }

    @Test // FM-ST-1, D35: dishes and products that never expire can have every kind of transition
    void everyKindOfProduct_canHaveTransitions() throws Exception {
        long dish = id(fixtures.createProduct("kind", "DISH"));
        long chickpeas = id(fixtures.createProduct("neverExpires", true));

        for (long owner : List.of(dish, chickpeas)) {
            api.create(TRANSITIONS, with(transition(), "productId", owner, "dueMode", "REPLACE", "dueDays", 2));
        }
    }

    @Test // FM-ST-1: references exist; what is chosen anew is active, what was chosen before may be inactive
    void references_mustExistAndBeActive() throws Exception {
        long location = id(fixtures.location());
        fixtures.assertViolations(api.postJson(TRANSITIONS, body("productId", -1, "actionId", -1, "fromStateId", -1,
                        "toStateId", -2, "dueMode", "KEEP", "targetLocationId", -1), WRITER),
                "productId:UNKNOWN_ID", "actionId:UNKNOWN_ID", "fromStateId:UNKNOWN_ID", "toStateId:UNKNOWN_ID",
                "targetLocationId:UNKNOWN_ID");

        JsonNode existing = api.create(TRANSITIONS, with(transition(), "fromStateId", soaked, "targetLocationId",
                location));
        for (String path : List.of(PRODUCTS + "/" + product, ACTIONS + "/" + cook, STATES + "/" + cooked,
                STATES + "/" + soaked, LOCATIONS + "/" + location)) {
            fixtures.deactivate(path);
        }
        Map<String, Object> unchanged = with(transition(), "fromStateId", soaked, "targetLocationId", location,
                "yieldFactor", 0.9);
        api.expect(api.putJson(TRANSITIONS + "/" + id(existing), forUpdate(unchanged, 0), WRITER), 200);
        fixtures.assertViolations(api.postJson(TRANSITIONS, unchanged, WRITER), "productId:REFERENCE_INACTIVE",
                "actionId:REFERENCE_INACTIVE", "fromStateId:REFERENCE_INACTIVE", "toStateId:REFERENCE_INACTIVE",
                "targetLocationId:REFERENCE_INACTIVE");
        fixtures.assertViolations(api.postJson(TRANSITIONS + "/" + id(existing) + "/copies",
                        body("productIds", List.of(id(fixtures.createProduct()))), WRITER),
                "actionId:REFERENCE_INACTIVE", "fromStateId:REFERENCE_INACTIVE", "toStateId:REFERENCE_INACTIVE",
                "targetLocationId:REFERENCE_INACTIVE");
    }

    @Test // FM-ST-1, FM-ST-4, W20.4: what is no longer in use is said, so that a dialog does not offer it
    void inactiveReferences_areMarked() throws Exception {
        long location = id(fixtures.location());
        String path = TRANSITIONS + "/" + id(api.create(TRANSITIONS, with(transition(), "fromStateId", soaked,
                "targetLocationId", location)));
        List<String> references = List.of("action", "fromState", "toState", "targetLocation");
        for (String reference : references) {
            api.getAs(path, READER).andExpect(jsonPath("$." + reference + ".active").value(true));
        }

        for (String record : List.of(ACTIONS + "/" + cook, STATES + "/" + soaked, STATES + "/" + cooked,
                LOCATIONS + "/" + location)) {
            fixtures.deactivate(record);
        }
        for (String reference : references) {
            api.getAs(path, READER).andExpect(jsonPath("$." + reference + ".active").value(false));
        }
    }

    @Test // W09.2, API-C-4: filters by product, action and state (from or to), search in the product name, sorting
    void list_filtersAndSorts() throws Exception {
        String marker = unique("Eggs");
        long eggs = id(fixtures.createProduct("name", marker + " b"));
        long moreEggs = id(fixtures.createProduct("name", marker + " A"));
        long fresh = id(api.create(TRANSITIONS, with(transition(), "productId", eggs)));
        long fromSoaked = id(api.create(TRANSITIONS, with(transition(), "productId", moreEggs, "fromStateId", soaked)));
        String found = TRANSITIONS + "?q=" + marker.toUpperCase();

        assertThat(ids(found)).containsExactly(fromSoaked, fresh);
        assertThat(ids(found + "&sort=product,desc")).containsExactly(fresh, fromSoaked);
        assertThat(ids(found + "&sort=fromState")).containsExactly(fromSoaked, fresh);
        assertThat(ids(TRANSITIONS + "?productId=" + eggs)).containsExactly(fresh);
        assertThat(ids(TRANSITIONS + "?actionId=" + cook)).containsExactlyInAnyOrder(fresh, fromSoaked);
        assertThat(ids(TRANSITIONS + "?stateId=" + soaked)).containsExactly(fromSoaked);
        assertThat(ids(TRANSITIONS + "?stateId=" + cooked)).containsExactlyInAnyOrder(fresh, fromSoaked);
        for (String sort : List.of("action", "toState", "dueMode", "dueDays", "targetLocation", "yieldFactor", "id")) {
            assertThat(ids(found + "&sort=" + sort)).as(sort).hasSize(2);
        }
        api.getAs(TRANSITIONS + "?sort=version", READER).andExpect(status().isBadRequest());
    }

    private List<Long> ids(String path) throws Exception {
        return api.list(path).stream().map(ProductFixtures::id).toList();
    }

    @Test // W09.3: one transition for several products, in the order asked for
    void copy_addsTheTransitionToEveryProduct() throws Exception {
        long source = id(api.create(TRANSITIONS, with(transition(), "fromStateId", soaked, "dueMode", "EARLIEST",
                "dueDays", 3, "yieldFactor", 0.9)));
        long first = id(fixtures.createProduct());
        long second = id(fixtures.createProduct());

        api.postJson(TRANSITIONS + "/" + source + "/copies", body("productIds", List.of(second, first)), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transitions.length()").value(2))
                .andExpect(jsonPath("$.transitions[0].product.id").value(second))
                .andExpect(jsonPath("$.transitions[1].product.id").value(first))
                .andExpect(jsonPath("$.transitions[1].fromState.id").value(soaked))
                .andExpect(jsonPath("$.transitions[1].dueMode").value("EARLIEST"))
                .andExpect(jsonPath("$.transitions[1].dueDays").value(3))
                .andExpect(jsonPath("$.transitions[1].yieldFactor").value(0.9));
    }

    @Test // W09.3: all or nothing; every product refused is named with its reason
    void copy_namesEveryRefusedProductAndSavesNothing() throws Exception {
        String copies = TRANSITIONS + "/" + id(api.create(TRANSITIONS, transition())) + "/copies";
        long free = id(fixtures.createProduct());
        long inactive = id(fixtures.createProduct("active", false));

        api.postJson(copies, body("productIds", List.of(free, product)), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.TRANSITION_EXISTS))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("productIds[1]"));
        fixtures.assertViolations(api.postJson(copies, body("productIds", List.of(free, product, inactive, -1, free)),
                WRITER), "productIds[1]:TRANSITION_EXISTS", "productIds[2]:REFERENCE_INACTIVE",
                "productIds[3]:UNKNOWN_ID", "productIds[4]:DUPLICATE");
        fixtures.assertViolations(api.postJson(copies, body("productIds", List.of()), WRITER), "productIds:SIZE");
        assertThat(ids(TRANSITIONS + "?productId=" + free)).isEmpty();
    }

    @Test // FM-ST-1, FM-P-8: transitions keep action, states and location, but go with their product
    void transitions_countAsUsesAndGoWithTheProduct() throws Exception {
        long location = id(fixtures.location());
        api.create(TRANSITIONS, with(transition(), "fromStateId", soaked, "targetLocationId", location));

        api.getAs(ACTIONS + "/" + cook, READER).andExpect(jsonPath("$.usage.transitions").value(1));
        for (long state : List.of(soaked, cooked)) {
            api.getAs(STATES + "/" + state, READER).andExpect(jsonPath("$.usage.transitions").value(1));
            api.deleteAs(STATES + "/" + state, 0, WRITER).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.STATE_IN_USE));
        }
        api.deleteAs(ACTIONS + "/" + cook, 0, WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ACTION_IN_USE));
        api.deleteAs(LOCATIONS + "/" + location, 0, WRITER).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.LOCATION_IN_USE));

        api.deleteAs(PRODUCTS + "/" + product, 0, WRITER).andExpect(status().isNoContent());
        assertThat(ids(TRANSITIONS + "?actionId=" + cook)).isEmpty();
        api.deleteAs(ACTIONS + "/" + cook, 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(LOCATIONS + "/" + location, 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // Q-SEC-5: reading needs MASTERDATA_READ, changing MASTERDATA_WRITE
    void permissions() throws Exception {
        String path = TRANSITIONS + "/" + id(api.create(TRANSITIONS, transition()));

        api.getAs(TRANSITIONS, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(path, OUTSIDER).andExpect(status().isForbidden());
        api.postJson(TRANSITIONS, transition(), READER).andExpect(status().isForbidden());
        api.putJson(path, forUpdate(transition(), 0), READER).andExpect(status().isForbidden());
        api.postJson(path + "/copies", body("productIds", List.of(product)), READER)
                .andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
    }
}
