package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.ACTIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STATES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** States and actions, freely maintainable, through the API (FM-ST-1, W09.1, Q-SEC-5). */
@IntegrationTest
@Import(TestRecordUses.class)
class StatesAndActionsIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    private MasterDataClient api;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
    }

    private static Map<String, Object> state(String name, String color, boolean active) {
        return body("name", name, "color", color, "active", active);
    }

    private static Map<String, Object> action(String name, String icon, Long stateId, boolean active) {
        return body("name", name, "icon", icon, "defaultStateId", stateId, "active", active);
    }

    private JsonNode createState(boolean active) throws Exception {
        return api.create(STATES, state(unique("cooked"), "#e8d5f0", active));
    }

    @Test // FM-ST-1, W09.1: states are freely maintainable: name, colour, active flag
    void state_lifecycle() throws Exception {
        String name = unique("gekocht");
        var created = api.postJson(STATES, state(name, "#e8d5f0", true), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.color").value("#E8D5F0"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.usage.stockEntries").value(0))
                .andExpect(jsonPath("$.usage.actions").value(0))
                .andExpect(jsonPath("$.usage.transitions").value(0))
                .andExpect(jsonPath("$.usage.total").value(0));
        long id = api.read(created).get("id").asLong();
        String path = STATES + "/" + id;
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        api.putJson(path, withVersion(state(name + " hart", "#000000", false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name + " hart"))
                .andExpect(jsonPath("$.active").value(false));
        api.postJson(STATES, state(" " + name.toUpperCase() + " HART", "#000000", true), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        api.postJson(STATES, state(unique("bad"), "lilac", true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("color"));
        assertThat(api.list(STATES + "?active=false&q=" + name.substring(name.length() - 8))).hasSize(1);
        api.putJson(path, withVersion(state(name, "#000000", true), 0), WRITER).andExpect(status().isConflict());

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-ST-1, W09.1: actions are freely maintainable: name, symbol from a fixed selection, proposed state
    void action_lifecycle() throws Exception {
        JsonNode cooked = createState(true);
        String name = unique("Kochen");
        var created = api.postJson(ACTIONS, action(name, "COOK", cooked.get("id").asLong(), true), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.icon").value("COOK"))
                .andExpect(jsonPath("$.defaultState.id").value(cooked.get("id").asLong()))
                .andExpect(jsonPath("$.defaultState.name").value(cooked.get("name").asString()))
                .andExpect(jsonPath("$.usage.transitions").value(0));
        long id = api.read(created).get("id").asLong();
        String path = ACTIONS + "/" + id;

        api.putJson(path, withVersion(action(name, "THAW", null, false), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.icon").value("THAW"))
                .andExpect(jsonPath("$.defaultState").doesNotExist())
                .andExpect(jsonPath("$.active").value(false));
        api.postJson(ACTIONS, action(name.toLowerCase(), "CUT", null, true), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        api.postJson(ACTIONS, action(unique("Flambieren"), "FLAMBE", null, true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("icon"));
        assertThat(api.list(ACTIONS + "?q=" + name.substring(name.length() - 8) + "&sort=icon")).hasSize(1);

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // W09.1: the proposed state must exist; an inactive state cannot newly be chosen, but may stay
    void proposedState_mustExistAndBeActive() throws Exception {
        JsonNode inactive = createState(false);
        JsonNode active = createState(true);
        long activeId = active.get("id").asLong();

        api.postJson(ACTIONS, action(unique("Soak"), "SOAK", -1L, true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("defaultStateId"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNKNOWN_ID));
        api.postJson(ACTIONS, action(unique("Soak"), "SOAK", inactive.get("id").asLong(), true), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REFERENCE_INACTIVE));

        JsonNode soak = api.create(ACTIONS, action(unique("Soak"), "SOAK", activeId, true));
        api.expect(api.putJson(STATES + "/" + activeId, withVersion(state(active.get("name").asString(), "#123456",
                false), 0), WRITER), 200);
        api.putJson(ACTIONS + "/" + soak.get("id").asLong(), withVersion(action(soak.get("name").asString(), "MIX",
                        activeId, true), 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultState.id").value(activeId));
        api.putJson(ACTIONS + "/" + soak.get("id").asLong(), withVersion(action(soak.get("name").asString(), "MIX",
                        inactive.get("id").asLong(), true), 1), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REFERENCE_INACTIVE));
    }

    @Test // FM-ST-1: a state proposed by an action or used by transitions is not deleted, only deactivated
    void usedStatesAndActions_areNotDeleted() throws Exception {
        JsonNode state = createState(true);
        long stateId = state.get("id").asLong();
        JsonNode action = api.create(ACTIONS, action(unique("Cut"), "CUT", stateId, true));
        long actionId = action.get("id").asLong();

        api.getAs(STATES + "/" + stateId, READER)
                .andExpect(jsonPath("$.usage.actions").value(1))
                .andExpect(jsonPath("$.usage.total").value(1));
        api.deleteAs(STATES + "/" + stateId, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.STATE_IN_USE));

        TestRecordUses.use(RecordUse.ACTION_TRANSITIONS, actionId, 3);
        TestRecordUses.use(RecordUse.STATE_TRANSITIONS, stateId, 2);
        api.getAs(ACTIONS + "/" + actionId, READER).andExpect(jsonPath("$.usage.transitions").value(3));
        String stateName = state.get("name").asString();
        api.getAs(STATES + "?q=" + stateName.substring(stateName.length() - 8), READER)
                .andExpect(jsonPath("$.content[0].usage.transitions").value(2))
                .andExpect(jsonPath("$.content[0].usage.total").value(3));
        api.deleteAs(ACTIONS + "/" + actionId, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ACTION_IN_USE));

        TestRecordUses.use(RecordUse.ACTION_TRANSITIONS, actionId, 0);
        TestRecordUses.use(RecordUse.STATE_TRANSITIONS, stateId, 0);
        api.deleteAs(ACTIONS + "/" + actionId, 0, WRITER).andExpect(status().isNoContent());
        api.deleteAs(STATES + "/" + stateId, 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // Q-SEC-5: reading needs MASTERDATA_READ, changing MASTERDATA_WRITE
    void permissions() throws Exception {
        JsonNode state = createState(true);

        api.getAs(STATES, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(ACTIONS, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(STATES + "/" + state.get("id").asLong(), OUTSIDER).andExpect(status().isForbidden());
        api.postJson(STATES, state(unique("x"), "#000000", true), READER).andExpect(status().isForbidden());
        api.postJson(ACTIONS, action(unique("x"), "OPEN", null, true), READER).andExpect(status().isForbidden());
        api.putJson(STATES + "/" + state.get("id").asLong(), withVersion(state(unique("x"), "#000000", true), 0),
                READER).andExpect(status().isForbidden());
        api.deleteAs(STATES + "/" + state.get("id").asLong(), 0, READER).andExpect(status().isForbidden());
        api.getAs(STATES, READER).andExpect(status().isOk());
        api.getAs(ACTIONS, READER).andExpect(status().isOk());
    }
}
