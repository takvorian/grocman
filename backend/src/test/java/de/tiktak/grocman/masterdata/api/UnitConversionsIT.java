package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.UnitApi.CONVERSIONS;
import static de.tiktak.grocman.masterdata.api.UnitApi.READER;
import static de.tiktak.grocman.masterdata.api.UnitApi.RESOLVE;
import static de.tiktak.grocman.masterdata.api.UnitApi.UNITS;
import static de.tiktak.grocman.masterdata.api.UnitApi.WRITER;
import static de.tiktak.grocman.masterdata.api.UnitApi.conversion;
import static de.tiktak.grocman.masterdata.api.UnitApi.ids;
import static de.tiktak.grocman.masterdata.api.UnitApi.unit;
import static de.tiktak.grocman.masterdata.api.UnitApi.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Unit conversions and their resolution through the API (FM-U-1 to FM-U-4, W07.2 to W07.4). */
@IntegrationTest
@Import(TestRecordUses.class)
class UnitConversionsIT {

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

    @Test // FM-U-1, W07.3: a global conversion 1 from = factor × to, with note; stored with six decimal places
    void conversion_lifecycle() throws Exception {
        JsonNode from = api.createUnit();
        JsonNode to = api.createUnit();
        Map<String, Object> body = conversion(from.get("id").asLong(), to.get("id").asLong(), "1000");
        body.put("note", "Weight per product");
        var created = api.postJson(CONVERSIONS, body, WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("GLOBAL"))
                .andExpect(jsonPath("$.fromUnit.id").value(from.get("id").asLong()))
                .andExpect(jsonPath("$.fromUnit.name").value(from.get("name").asString()))
                .andExpect(jsonPath("$.fromUnit.namePlural").value(from.get("namePlural").asString()))
                .andExpect(jsonPath("$.fromUnit.abbreviation").value(from.get("abbreviation").asString()))
                .andExpect(jsonPath("$.fromUnit.decimals").value(2))
                .andExpect(jsonPath("$.toUnit.id").value(to.get("id").asLong()))
                .andExpect(jsonPath("$.note").value("Weight per product"))
                .andExpect(jsonPath("$.version").value(0));
        JsonNode response = api.read(created);
        assertThat(response.get("factor").decimalValue()).isEqualTo(new BigDecimal("1000.000000"));
        String path = CONVERSIONS + "/" + response.get("id").asLong();
        created.andExpect(header().string(HttpHeaders.LOCATION, path));
        assertThat(api.getJson(path).get("factor").decimalValue()).isEqualTo(new BigDecimal("1000.000000"));

        Map<String, Object> reversed = conversion(to.get("id").asLong(), from.get("id").asLong(), "0.001");
        JsonNode changed = api.read(api.putJson(path, withVersion(reversed, 0), WRITER).andExpect(status().isOk())
                .andExpect(jsonPath("$.fromUnit.id").value(to.get("id").asLong()))
                .andExpect(jsonPath("$.note").doesNotExist())
                .andExpect(jsonPath("$.version").value(1)));
        assertThat(changed.get("factor").decimalValue()).isEqualTo(new BigDecimal("0.001000"));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-U-1: at most one conversion per scope and pair of units, independent of the direction
    void secondConversionOfAPair_isAConflictInEitherDirection() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();
        long c = api.createUnitId();
        api.createConversion(a, b, "2");
        JsonNode other = api.createConversion(a, c, "3");

        for (Map<String, Object> duplicate : List.of(conversion(a, b, "5"), conversion(b, a, "0.5"))) {
            api.postJson(CONVERSIONS, duplicate, WRITER)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_EXISTS));
        }
        api.putJson(CONVERSIONS + "/" + other.get("id").asLong(), withVersion(conversion(b, a, "4"), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_EXISTS));
        api.putJson(CONVERSIONS + "/" + other.get("id").asLong(), withVersion(conversion(c, a, "0.5"), 0), WRITER)
                .andExpect(status().isOk()); // its own pair in the other direction
    }

    @Test // FM-U-1: parallel creations of one pair in both directions create exactly one conversion
    void parallelCreations_ofOnePair_createOneConversion() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();
        AtomicInteger next = new AtomicInteger();
        Callable<JsonNode> create = () -> api.read(api.postJson(CONVERSIONS,
                next.getAndIncrement() % 2 == 0 ? conversion(a, b, "2") : conversion(b, a, "0.5"), WRITER));

        List<JsonNode> results = UnitApi.parallel(PARALLEL_REQUESTS, create);

        assertThat(results).filteredOn(node -> node.has("id")).hasSize(1);
        assertThat(results).filteredOn(node -> !node.has("id")).allSatisfy(node -> assertThat(
                node.get("code").asString()).isIn(ErrorCodes.CONVERSION_EXISTS, ErrorCodes.CONCURRENT_MODIFICATION));
        assertThat(ids(api.getJson(CONVERSIONS + "?unitId=" + a))).hasSize(1);
    }

    @Test // FM-U-1: two different, existing units; a factor greater than 0 that fits DECIMAL(18,6)
    void invalidConversions_areFieldErrors() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();

        assertFieldError(conversion(a, a, "2"), "toUnitId", ErrorCodes.FIELD_SAME_UNIT);
        assertFieldError(conversion(a, Long.MAX_VALUE, "2"), "toUnitId", ErrorCodes.FIELD_UNIT_UNKNOWN);
        assertFieldError(conversion(Long.MAX_VALUE, b, "2"), "fromUnitId", ErrorCodes.FIELD_UNIT_UNKNOWN);
        assertFieldError(conversion(a, b, "0"), "factor", "POSITIVE");
        assertFieldError(conversion(a, b, "-1"), "factor", "POSITIVE");
        assertFieldError(conversion(a, b, "0.0000001"), "factor", "FACTOR");
        assertFieldError(conversion(a, b, "1234567890123"), "factor", "FACTOR");
        Map<String, Object> withoutFactor = conversion(a, b, "1");
        withoutFactor.remove("factor");
        assertFieldError(withoutFactor, "factor", "NOT_NULL");
        Map<String, Object> longNote = conversion(a, b, "1");
        longNote.put("note", "n".repeat(501));
        assertFieldError(longNote, "note", "SIZE");
        api.postJson(CONVERSIONS, conversion(a, b, "999999999999.999999"), WRITER).andExpect(status().isCreated());
    }

    @Test // W07.2, W07.3: the conversions of one unit, the global ones
    void list_filtersByUnitAndScope() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();
        long c = api.createUnitId();
        long ab = api.createConversion(a, b, "2").get("id").asLong();
        long ca = api.createConversion(c, a, "3").get("id").asLong();
        long bc = api.createConversion(b, c, "4").get("id").asLong();

        assertThat(ids(api.getJson(CONVERSIONS + "?unitId=" + a))).containsExactly(ab, ca);
        assertThat(ids(api.getJson(CONVERSIONS + "?unitId=" + c + "&scope=GLOBAL&sort=factor,desc")))
                .containsExactly(bc, ca);
        assertThat(ids(api.getJson(CONVERSIONS + "?unitId=" + b + "&scope=BARCODE"))).isEmpty();
        api.getAs(CONVERSIONS + "?scope=OTHER", READER).andExpect(status().isBadRequest());
    }

    @Test // FM-U-3, W07.4: the resolution returns the amount and the calculation path, chained over both directions
    void resolve_returnsTheCalculationPath() throws Exception {
        JsonNode box = api.createUnit();
        JsonNode piece = api.createUnit();
        JsonNode dozen = api.createUnit();
        long boxId = box.get("id").asLong();
        long pieceId = piece.get("id").asLong();
        long dozenId = dozen.get("id").asLong();
        long boxPieces = api.createConversion(boxId, pieceId, "30").get("id").asLong();
        long dozenPieces = api.createConversion(dozenId, pieceId, "12").get("id").asLong();

        JsonNode result = api.read(api.resolve("2", boxId, dozenId).andExpect(status().isOk())
                .andExpect(jsonPath("$.fromUnit.id").value(boxId))
                .andExpect(jsonPath("$.toUnit.abbreviation").value(dozen.get("abbreviation").asString()))
                .andExpect(jsonPath("$.steps.length()").value(2))
                .andExpect(jsonPath("$.steps[0].fromUnit.id").value(boxId))
                .andExpect(jsonPath("$.steps[0].toUnit.id").value(pieceId))
                .andExpect(jsonPath("$.steps[0].conversionId").value(boxPieces))
                .andExpect(jsonPath("$.steps[0].inverse").value(false))
                .andExpect(jsonPath("$.steps[0].level").value("GLOBAL"))
                .andExpect(jsonPath("$.steps[1].fromUnit.id").value(pieceId))
                .andExpect(jsonPath("$.steps[1].toUnit.id").value(dozenId))
                .andExpect(jsonPath("$.steps[1].conversionId").value(dozenPieces))
                .andExpect(jsonPath("$.steps[1].inverse").value(true)));
        assertThat(result.get("amount").decimalValue()).isEqualByComparingTo("2");
        assertThat(result.get("result").decimalValue()).isEqualTo(new BigDecimal("5.0000"));
        assertThat(result.get("steps").get(1).get("factor").decimalValue()).isEqualByComparingTo("12");

        JsonNode identity = api.read(api.resolve("1.5", boxId, boxId).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(0)));
        assertThat(identity.get("result").decimalValue()).isEqualByComparingTo("1.5");
        JsonNode third = api.read(api.resolve("1", dozenId, boxId).andExpect(status().isOk()));
        assertThat(third.get("result").decimalValue()).isEqualTo(new BigDecimal("0.4000"));
    }

    @Test // FM-U-4: without a path the resolution fails with CONVERSION_NOT_FOUND naming both units
    void resolve_withoutPath_isConversionNotFound() throws Exception {
        JsonNode bulb = api.createUnit();
        JsonNode clove = api.createUnit();

        api.resolve("1", bulb.get("id").asLong(), clove.get("id").asLong())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_NOT_FOUND))
                .andExpect(jsonPath("$.detail").value("There is no conversion from " + bulb.get("name").asString()
                        + " to " + clove.get("name").asString()
                        + " (product: \u2013). Create a conversion or enter the amount in another unit."));
    }

    @Test // FM-U-3: inactive units and their conversions still convert: amounts in them must stay usable
    void resolve_usesInactiveUnits() throws Exception {
        long from = api.createUnitId();
        JsonNode middle = api.createUnit();
        long to = api.createUnitId();
        api.createConversion(from, middle.get("id").asLong(), "2");
        api.createConversion(middle.get("id").asLong(), to, "5");
        Map<String, Object> inactive = unit(middle.get("name").asString(), middle.get("abbreviation").asString());
        inactive.put("active", false);
        api.putJson(UNITS + "/" + middle.get("id").asLong(), withVersion(inactive, 0), WRITER)
                .andExpect(status().isOk());

        assertThat(api.read(api.resolve("1", from, to).andExpect(status().isOk())).get("result").decimalValue())
                .isEqualByComparingTo("10");
    }

    @Test // DECIMAL(15,4): amounts beyond it are field errors, results beyond it CONVERSION_OUT_OF_RANGE
    void resolve_checksTheLimitsOfAmounts() throws Exception {
        long from = api.createUnitId();
        long to = api.createUnitId();
        api.createConversion(from, to, "1000000");

        api.resolve("99999999999.9999", from, to)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_OUT_OF_RANGE));
        api.resolve("0.0001", to, from)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONVERSION_OUT_OF_RANGE));
        api.resolve("0.00001", from, to)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("amount"))
                .andExpect(jsonPath("$.errors[0].code").value("AMOUNT"));
        assertThat(api.read(api.resolve("-2", from, to).andExpect(status().isOk())).get("result").decimalValue())
                .isEqualByComparingTo("-2000000");
    }

    @Test // FM-U-3: unknown units are field errors, missing parameters too
    void resolve_withUnknownUnits_isAFieldError() throws Exception {
        long known = api.createUnitId();

        api.resolve("1", Long.MAX_VALUE, known)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("from"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNIT_UNKNOWN));
        api.resolve("1", Long.MAX_VALUE, Long.MAX_VALUE - 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[1].field").value("to"));
        mvc.perform(get(RESOLVE).param("amount", "1").param("from", Long.toString(known)).with(READER))
                .andExpect(status().isBadRequest());
    }

    @Test // API-C-9: from and to name a unit by id (digits only) or by abbreviation, ignoring case and accents
    void resolve_acceptsIdsAndAbbreviations() throws Exception {
        String suffix = UnitApi.unique("");
        Map<String, Object> spoon = unit("Spoon " + suffix, "Lö" + suffix);
        spoon.put("active", false);
        JsonNode from = api.createUnit(spoon);
        JsonNode to = api.createUnit(unit("Drop " + suffix, "dr" + suffix));
        api.createConversion(from.get("id").asLong(), to.get("id").asLong(), "20");
        String fromId = Long.toString(from.get("id").asLong());
        String toId = Long.toString(to.get("id").asLong());

        for (String[] reference : List.of(new String[] {"Lö" + suffix, "dr" + suffix},
                new String[] {"LO" + suffix.toUpperCase(), "DR" + suffix},
                new String[] {fromId, "dr" + suffix},
                new String[] {"lö" + suffix, toId},
                new String[] {" " + fromId + " ", " dr" + suffix + "\u00A0"})) {
            JsonNode result = api.read(mvc.perform(get(RESOLVE).param("amount", "2").param("from", reference[0])
                    .param("to", reference[1]).with(READER)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.fromUnit.id").value(from.get("id").asLong())) // inactive: found
                    .andExpect(jsonPath("$.toUnit.id").value(to.get("id").asLong())));
            assertThat(result.get("result").decimalValue()).isEqualByComparingTo("40");
        }
        mvc.perform(get(RESOLVE).param("amount", "1").param("from", "nothing" + suffix).param("to", "none" + suffix)
                .with(READER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("from"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNIT_UNKNOWN))
                .andExpect(jsonPath("$.errors[1].field").value("to"))
                .andExpect(jsonPath("$.errors[1].code").value(ErrorCodes.FIELD_UNIT_UNKNOWN));
        mvc.perform(get(RESOLVE).param("amount", "1").param("from", fromId).param("to", " ").with(READER)) // API-C-5
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("to"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_INVALID));
        mvc.perform(get(RESOLVE).param("amount", "1").param("from", "99999999999999999999999")
                .param("to", "dr" + suffix).with(READER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_UNIT_UNKNOWN));
    }

    @Test // W07.3: the list sorts by the names of the from and the to unit, ignoring case and accents
    void list_sortsByUnitNames() throws Exception {
        String suffix = UnitApi.unique("");
        long anchor = api.createUnit(unit("Mitte " + suffix, "mi" + suffix)).get("id").asLong();
        long apfel = api.createUnit(unit("Äpfel " + suffix, "ap" + suffix)).get("id").asLong();
        long birne = api.createUnit(unit("birne " + suffix, "bi" + suffix)).get("id").asLong();
        long zitrone = api.createUnit(unit("Zitrone " + suffix, "zi" + suffix)).get("id").asLong();
        long fromZitrone = api.createConversion(zitrone, anchor, "1").get("id").asLong();
        long fromApfel = api.createConversion(apfel, anchor, "2").get("id").asLong();
        long toBirne = api.createConversion(anchor, birne, "3").get("id").asLong();
        String list = CONVERSIONS + "?unitId=" + anchor;

        assertThat(ids(api.getJson(list + "&sort=fromUnit"))).containsExactly(fromApfel, toBirne, fromZitrone);
        assertThat(ids(api.getJson(list + "&sort=fromUnit,desc"))).containsExactly(fromZitrone, toBirne, fromApfel);
        assertThat(ids(api.getJson(list + "&sort=toUnit,desc&sort=fromUnit")))
                .containsExactly(fromApfel, fromZitrone, toBirne);
    }

    @Test // Q-NF-2, API-C-6: stale versions are refused
    void optimisticLocking() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();
        String path = CONVERSIONS + "/" + api.createConversion(a, b, "2").get("id").asLong();

        api.putJson(path, withVersion(conversion(a, b, "3"), 0), WRITER).andExpect(status().isOk());
        api.putJson(path, withVersion(conversion(a, b, "4"), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        api.deleteAs(path, 0, WRITER).andExpect(status().isConflict());
        api.putJson(CONVERSIONS + "/" + Long.MAX_VALUE, withVersion(conversion(a, b, "4"), 0), WRITER)
                .andExpect(status().isNotFound());
    }

    @Test // Q-SEC-5: MASTERDATA_READ reads and resolves, MASTERDATA_WRITE changes
    void permissions() throws Exception {
        long a = api.createUnitId();
        long b = api.createUnitId();
        String path = CONVERSIONS + "/" + api.createConversion(a, b, "2").get("id").asLong();
        var withoutRead = TestUsers.withPermissions(Permission.STOCK_BOOK);

        mvc.perform(get(CONVERSIONS).with(withoutRead)).andExpect(status().isForbidden());
        mvc.perform(get(RESOLVE).param("amount", "1").param("from", Long.toString(a)).param("to", Long.toString(b))
                .with(withoutRead)).andExpect(status().isForbidden());
        api.getAs(path, READER).andExpect(status().isOk());
        api.postJson(CONVERSIONS, conversion(b, a, "2"), READER).andExpect(status().isForbidden());
        api.putJson(path, withVersion(conversion(a, b, "3"), 0), READER).andExpect(status().isForbidden());
        api.deleteAs(path, 0, READER).andExpect(status().isForbidden());
    }

    private void assertFieldError(Map<String, Object> body, String field, String code) throws Exception {
        api.postJson(CONVERSIONS, body, WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].code").value(code));
    }
}
