package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.UnitApi.READER;
import static de.tiktak.grocman.masterdata.api.UnitApi.UNITS;
import static de.tiktak.grocman.masterdata.api.UnitApi.WRITER;
import static de.tiktak.grocman.masterdata.api.UnitApi.containerType;
import static de.tiktak.grocman.masterdata.api.UnitApi.ids;
import static de.tiktak.grocman.masterdata.api.UnitApi.unique;
import static de.tiktak.grocman.masterdata.api.UnitApi.unit;
import static de.tiktak.grocman.masterdata.api.UnitApi.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Units through the API (W07.1, W07.4, FM-U, D11). */
@IntegrationTest
@Import(TestRecordUses.class)
class UnitsIT {

    private static final int PARALLEL_REQUESTS = 6;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    private UnitApi api;

    @BeforeEach
    void setUp() {
        api = new UnitApi(mvc, json);
    }

    @Test // W07.1: a unit has name, plural, abbreviation, kind, decimals, description and active flag
    void unit_lifecycle() throws Exception {
        String suffix = unique("");
        Map<String, Object> body = unit("Package " + suffix, "Pck" + suffix);
        body.put("kind", "PACKAGE");
        body.put("decimals", 1);
        body.put("description", "Content differs per product");
        var created = api.postJson(UNITS, body, WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Package " + suffix))
                .andExpect(jsonPath("$.namePlural").value("Package " + suffix + "s"))
                .andExpect(jsonPath("$.abbreviation").value("Pck" + suffix))
                .andExpect(jsonPath("$.kind").value("PACKAGE"))
                .andExpect(jsonPath("$.decimals").value(1))
                .andExpect(jsonPath("$.description").value("Content differs per product"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.usageCount").value(0))
                .andExpect(jsonPath("$.version").value(0));
        long id = api.read(created).get("id").asLong();
        String path = UNITS + "/" + id;
        created.andExpect(header().string(HttpHeaders.LOCATION, path));

        Map<String, Object> changed = unit("  Bag " + suffix + " ", "Bg" + suffix);
        changed.put("kind", "COUNT");
        changed.put("decimals", 0);
        changed.put("active", false);
        api.putJson(path, withVersion(changed, 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bag " + suffix))
                .andExpect(jsonPath("$.kind").value("COUNT"))
                .andExpect(jsonPath("$.decimals").value(0))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.version").value(1));
        api.getAs(path, READER).andExpect(status().isOk()).andExpect(jsonPath("$.abbreviation").value("Bg" + suffix));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // W07.1, FM-U: decimals 0 to 3, required fields, lengths of the columns
    void invalidValues_areFieldErrors() throws Exception {
        assertFieldError(with("decimals", 4), "decimals", "MAX");
        assertFieldError(with("decimals", -1), "decimals", "MIN");
        assertFieldError(with("kind", null), "kind", "NOT_NULL");
        assertFieldError(with("kind", "LENGTH"), "kind", ErrorCodes.FIELD_INVALID);
        assertFieldError(with("abbreviation", "a".repeat(21)), "abbreviation", ErrorCodes.FIELD_NAME_TOO_LONG);
        assertFieldError(with("name", "n".repeat(101)), "name", ErrorCodes.FIELD_NAME_TOO_LONG);
        assertFieldError(with("name", "   "), "name", ErrorCodes.FIELD_REQUIRED);
        assertFieldError(with("namePlural", "x\u200By"), "namePlural", ErrorCodes.FIELD_NAME_INVALID_CHARACTER);
        assertFieldError(with("description", "d".repeat(501)), "description", "SIZE");
        assertFieldError(with("description", "a\u0000b"), "description", ErrorCodes.FIELD_TEXT_NOT_STORABLE);
    }

    @Test // API-C-9: a number names a unit by its id, so an abbreviation is never digits only
    void numericAbbreviation_isRefused() throws Exception {
        for (String abbreviation : List.of("42", " 007 ", "\uFF14\uFF12")) {
            assertFieldError(with("abbreviation", abbreviation), "abbreviation",
                    ErrorCodes.FIELD_ABBREVIATION_NUMERIC);
        }
        api.postJson(UNITS, with("abbreviation", unique("4x")), WRITER).andExpect(status().isCreated());
    }

    @Test // D11, W07.1: name and abbreviation are each unique ignoring case and accents
    void nameAndAbbreviation_areUnique() throws Exception {
        String suffix = unique("");
        api.createUnit(unit("Löffel " + suffix, "Lö" + suffix));
        long other = api.createUnit(unit("Gabel " + suffix, "Ga" + suffix)).get("id").asLong();

        api.postJson(UNITS, unit(" LOFFEL " + suffix.toUpperCase(), "x" + suffix), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        api.postJson(UNITS, unit("Messer " + suffix, "LO" + suffix), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ABBREVIATION_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("abbreviation"));
        api.putJson(UNITS + "/" + other, withVersion(unit("löffel " + suffix, "Ga" + suffix), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        api.putJson(UNITS + "/" + other, withVersion(unit("Gabel " + suffix, "lö" + suffix), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ABBREVIATION_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("abbreviation"));
        // the same text as name of one unit and abbreviation of another is allowed (Tasse/Tasse)
        api.postJson(UNITS, unit("Gb" + suffix, "Gabel " + suffix), WRITER).andExpect(status().isCreated());
    }

    @Test // D11: parallel creations of the same name: one wins, the others get the code of the check
    void parallelCreations_ofTheSameName_createOneUnit() throws Exception {
        String suffix = unique("");
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        Callable<JsonNode> create = () -> api.read(api.postJson(UNITS,
                unit("Race " + suffix, "r" + next.getAndIncrement() + suffix), WRITER));

        List<JsonNode> results = UnitApi.parallel(PARALLEL_REQUESTS, create);

        assertThat(results).filteredOn(node -> node.has("id")).hasSize(1);
        assertThat(results).filteredOn(node -> !node.has("id")).allSatisfy(node -> assertThat(
                node.get("code").asString()).isIn(ErrorCodes.NAME_NOT_UNIQUE, ErrorCodes.CONCURRENT_MODIFICATION));
        // M1-B0 (4): more than two inserts at once may also end in a deadlock on MariaDB, which names no field
        assertThat(results).filteredOn(node -> node.path("code").asString("").equals(ErrorCodes.NAME_NOT_UNIQUE))
                .allSatisfy(node -> assertThat(node.at("/errors/0/field").asString()).isEqualTo("name"));
    }

    @Test // W07.1: search by name or abbreviation ignoring case and accents, filters by active and kind, sorting
    void list_filtersAndSorts() throws Exception {
        String suffix = unique("");
        Map<String, Object> volume = unit("Bécher " + suffix, "bch" + suffix);
        volume.put("kind", "VOLUME");
        long cup = api.createUnit(volume).get("id").asLong();
        Map<String, Object> inactive = unit("Becher " + suffix + " alt", "bca" + suffix);
        inactive.put("active", false);
        long old = api.createUnit(inactive).get("id").asLong();
        long abbreviated = api.createUnit(unit("Anything " + suffix, "becher" + suffix)).get("id").asLong();

        assertThat(ids(api.getJson(UNITS + "?q=BECHER " + suffix + "&sort=name"))).containsExactly(cup, old);
        assertThat(ids(api.getJson(UNITS + "?q=becher" + suffix))).containsExactly(abbreviated);
        assertThat(ids(api.getJson(UNITS + "?q=" + suffix + "&active=false"))).containsExactly(old);
        assertThat(ids(api.getJson(UNITS + "?q=" + suffix + "&kind=VOLUME"))).containsExactly(cup);
        assertThat(ids(api.getJson(UNITS + "?q=" + suffix + "&sort=abbreviation,desc")))
                .containsExactly(abbreviated, cup, old);
        assertThat(ids(api.getJson(UNITS + "?q=" + suffix))).containsExactly(cup, old, abbreviated);
        api.getAs(UNITS + "?q=%25", READER).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        api.getAs(UNITS + "?sort=description", READER).andExpect(status().isBadRequest());
    }

    @Test // W07.1, D11: the list sorts by the plural, ignoring case and accents
    void list_sortsByPlural() throws Exception {
        String suffix = unique("");
        long pear = plural("A" + suffix, "\u00c4ste " + suffix);
        long branch = plural("B" + suffix, "zweige " + suffix);
        long leaf = plural("C" + suffix, "Bl\u00e4tter " + suffix);

        assertThat(ids(api.getJson(UNITS + "?q=" + suffix + "&sort=namePlural"))).containsExactly(pear, leaf, branch);
        assertThat(ids(api.getJson(UNITS + "?q=" + suffix + "&sort=namePlural,desc")))
                .containsExactly(branch, leaf, pear);
        // the comparison key of 100 characters may be longer than its column: only its beginning counts
        api.createUnit(withPlural(unit("D" + suffix, "D" + suffix), "\u4e2d".repeat(100)));
    }

    private long plural(String name, String plural) throws Exception {
        return api.createUnit(withPlural(unit(name, name), plural)).get("id").asLong();
    }

    private static Map<String, Object> withPlural(Map<String, Object> unit, String plural) {
        unit.put("namePlural", plural);
        return unit;
    }

    @Test // W07.4, FM-U: a unit in use is only deactivated, never deleted; the list shows its use count
    void usedUnit_isDeactivatedNotDeleted() throws Exception {
        JsonNode used = api.createUnit();
        long id = used.get("id").asLong();
        String path = UNITS + "/" + id;
        TestRecordUses.use(RecordUse.UNIT_OTHER, id, 7);

        api.getAs(UNITS + "?q=" + used.get("abbreviation").asString(), READER)
                .andExpect(jsonPath("$.content[0].usageCount").value(7));
        api.deleteAs(path, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.UNIT_IN_USE));
        Map<String, Object> deactivated = unit(used.get("name").asString(), used.get("abbreviation").asString());
        deactivated.put("active", false);
        api.putJson(path, withVersion(deactivated, 0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.usageCount").value(7));
    }

    @Test // W07.4: conversions and container types use their units
    void conversionsAndContainerTypes_useTheirUnits() throws Exception {
        long from = api.createUnitId();
        long to = api.createUnitId();
        long capacity = api.createUnitId();
        JsonNode conversion = api.createConversion(from, to, "3");
        Map<String, Object> jar = containerType(unique("Jar "), "250");
        jar.put("capacityAmount", 1);
        jar.put("capacityUnitId", capacity);
        api.createContainerType(jar);

        api.getAs(UNITS + "/" + from, READER).andExpect(jsonPath("$.usageCount").value(1));
        api.getAs(UNITS + "/" + to, READER).andExpect(jsonPath("$.usageCount").value(1));
        api.getAs(UNITS + "/" + capacity, READER).andExpect(jsonPath("$.usageCount").value(1));
        for (long used : new long[] {from, to, capacity}) {
            api.deleteAs(UNITS + "/" + used, 0, WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.UNIT_IN_USE));
        }
        api.deleteAs(UnitApi.CONVERSIONS + "/" + conversion.get("id").asLong(), 0, WRITER)
                .andExpect(status().isNoContent());
        api.deleteAs(UNITS + "/" + from, 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // Q-NF-2, API-C-6: stale versions are refused, also through If-Match
    void optimisticLocking() throws Exception {
        JsonNode created = api.createUnit();
        String path = UNITS + "/" + created.get("id").asLong();
        Map<String, Object> body = unit(created.get("name").asString(), created.get("abbreviation").asString());
        body.put("decimals", 3); // a real change: an unchanged unit keeps its version

        api.putJson(path, withVersion(body, 0), WRITER).andExpect(status().isOk());
        api.putJson(path, withVersion(body, 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.putJson(path, body, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        mvc.perform(delete(path).header(HttpHeaders.IF_MATCH, "\"1\"").with(WRITER))
                .andExpect(status().isNoContent());
    }

    @Test // API-C-3: unknown ids are 404
    void unknownUnit_isNotFound() throws Exception {
        String path = UNITS + "/" + Long.MAX_VALUE;
        api.getAs(path, READER).andExpect(status().isNotFound());
        api.putJson(path, withVersion(unit(unique("U"), unique("u")), 0), WRITER).andExpect(status().isNotFound());
        api.deleteAs(path, 0, WRITER).andExpect(status().isNotFound());
    }

    @Test // Q-SEC-5, D63: MASTERDATA_READ or STOCK_READ reads, MASTERDATA_WRITE changes
    void permissions() throws Exception {
        JsonNode created = api.createUnit();
        String path = UNITS + "/" + created.get("id").asLong();
        var withoutRead = TestUsers.withPermissions(Permission.STOCK_BOOK);
        var writeOnly = TestUsers.withPermissions(Permission.MASTERDATA_WRITE);

        mvc.perform(get(UNITS).with(withoutRead)).andExpect(status().isForbidden());
        mvc.perform(get(path).with(withoutRead)).andExpect(status().isForbidden());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        api.postJson(UNITS, unit(unique("U"), unique("u")), READER).andExpect(status().isForbidden());
        api.putJson(path, withVersion(unit(unique("U"), unique("u")), 0), READER).andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
        api.postJson(UNITS, unit(unique("U"), unique("u")), writeOnly).andExpect(status().isCreated());
        api.getAs(path, READER).andExpect(jsonPath("$.version").value(0));
    }

    private Map<String, Object> with(String field, Object value) {
        Map<String, Object> body = unit(unique("Unit "), unique("u"));
        body.put(field, value);
        return body;
    }

    private void assertFieldError(Map<String, Object> body, String field, String code) throws Exception {
        api.postJson(UNITS, body, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(code));
    }
}
