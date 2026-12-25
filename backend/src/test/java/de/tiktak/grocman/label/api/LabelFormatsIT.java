package de.tiktak.grocman.label.api;

import static de.tiktak.grocman.label.api.LabelTestClient.FORMATS;
import static de.tiktak.grocman.label.api.LabelTestClient.READER;
import static de.tiktak.grocman.label.api.LabelTestClient.WRITER;
import static de.tiktak.grocman.label.api.LabelTestClient.format;
import static de.tiktak.grocman.label.api.LabelTestClient.id;
import static de.tiktak.grocman.label.api.LabelTestClient.run;
import static de.tiktak.grocman.label.api.LabelTestClient.with;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.label.domain.LabelFormatService;
import de.tiktak.grocman.label.domain.LabelSettings;
import de.tiktak.grocman.label.domain.PrintedSheets;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Maintaining label formats and their test page (FM-QR-5, FM-QR-6, W27.4, W27.5). */
@IntegrationTest
class LabelFormatsIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private LabelFormatService formats;

    @Autowired
    private SettingsService settings;

    @Autowired
    private PlatformTransactionManager transactions;

    private LabelTestClient api;

    @BeforeEach
    void setUp() {
        api = new LabelTestClient(mvc, json, units);
    }

    @Test // FM-QR-5: the shipped formats are there, marked as shipped, in the order of the specification
    void shippedFormats_areListed() throws Exception {
        JsonNode page = api.expect(api.get(FORMATS + "?size=5", READER), 200);

        List<String> shipped = new ArrayList<>();
        page.get("content").forEach(entry -> {
            assertThat(entry.get("system").asBoolean()).isTrue();
            shipped.add(entry.get("columns").asInt() * entry.get("rows").asInt() + ": "
                    + entry.get("labelWidth").decimalValue().stripTrailingZeros().toPlainString() + " x "
                    + entry.get("labelHeight").decimalValue().stripTrailingZeros().toPlainString());
        });
        assertThat(shipped).containsExactly("24: 70 x 37", "40: 52.5 x 29.7", "65: 38.1 x 21.2", "21: 63.5 x 38.1",
                "24: 63 x 34");
    }

    @Test // W27.5: every field is stored, read, replaced and deleted
    void format_lifecycle() throws Exception {
        Map<String, Object> request = with(format(), "marginTop", 0.4567, "gapVertical", 0.01, "showBorder", true);
        MockHttpServletResponse answer = api.post(FORMATS, request, WRITER);
        JsonNode created = api.expect(answer, 201);
        String path = FORMATS + "/" + id(created);

        assertThat(answer.getHeader(HttpHeaders.LOCATION)).isEqualTo(path);
        assertThat(api.expect(api.get(path, READER), 200)).isEqualTo(created);
        assertThat(created.get("system").asBoolean()).isFalse();
        request.forEach((name, value) -> {
            if (value instanceof Number number) {
                assertThat(created.get(name).decimalValue()).as(name).isEqualByComparingTo(number.toString());
            } else {
                assertThat(created.get(name).asString()).as(name).isEqualTo(value.toString());
            }
        });

        JsonNode changed = api.expect(api.put(path, with(request, "layout", "TEXT_BESIDE", "active", false,
                "version", 0), WRITER), 200);
        assertThat(changed.get("version").asLong()).isEqualTo(1);
        assertThat(changed.get("layout").asString()).isEqualTo("TEXT_BESIDE");
        api.expectProblem(api.put(path, with(request, "version", 0), WRITER), 409,
                ErrorCodes.CONCURRENT_MODIFICATION);
        api.expectProblem(api.delete(path + "?version=0", WRITER), 409, ErrorCodes.CONCURRENT_MODIFICATION);
        assertThat(api.delete(path + "?version=1", WRITER).getStatus()).isEqualTo(204);
        api.expectProblem(api.get(path, READER), 404, ErrorCodes.NOT_FOUND);
    }

    @Test // W27.5: a copy is a new format with the values of another one, also of a shipped one
    void copy_isANewFormatWithTheSameValues() throws Exception {
        JsonNode shipped = api.expect(api.get(FORMATS + "?size=1", READER), 200).get("content").get(0);
        Map<String, Object> values = format();
        values.replaceAll((name, value) -> shipped.get(name));

        api.expectProblem(api.post(FORMATS, values, WRITER), 409, ErrorCodes.NAME_NOT_UNIQUE);
        JsonNode copy = api.createFormat(with(values, "name", LabelTestClient.unique("Copy")).entrySet().stream()
                .flatMap(entry -> List.of(entry.getKey(), entry.getValue()).stream()).toArray());

        assertThat(copy.get("system").asBoolean()).isFalse();
        assertThat(copy.get("labelWidth")).isEqualTo(shipped.get("labelWidth"));
    }

    @Test // W27.5: names are unique ignoring case and accents, and the field is named
    void names_areUnique() throws Exception {
        JsonNode first = api.createFormat("name", LabelTestClient.unique("Grüne Etiketten"));
        String same = first.get("name").asString().toUpperCase().replace('Ü', 'U');

        JsonNode problem = api.expect(api.post(FORMATS, with(format(), "name", same), WRITER), 409);
        assertThat(problem.get("errors").get(0).get("field").asString()).isEqualTo("name");
        JsonNode second = api.createFormat();
        api.expectProblem(api.put(FORMATS + "/" + id(second), with(format(), "name", same, "version", 0), WRITER),
                409, ErrorCodes.NAME_NOT_UNIQUE);
        api.expect(api.put(FORMATS + "/" + id(first), with(format(), "name", same, "version", 0), WRITER), 200);
    }

    @Test // W27.5: the same name twice at once: one is created, the others are told
    void sameNameAtTheSameTime_isCreatedOnce() throws Exception {
        Map<String, Object> request = format();
        List<MockHttpServletResponse> answers = ParallelRequests.run(4, () -> api.post(FORMATS, request, WRITER));
        assertThat(answers).extracting(MockHttpServletResponse::getStatus).containsOnlyOnce(201);
        for (MockHttpServletResponse answer : answers) {
            if (answer.getStatus() != 201) {
                assertNameNotUnique(answer);
            }
        }
    }

    @Test // W27.5: a name taken between check and saving: only the constraint notices, the answer names the field too
    void nameTakenMeanwhile_isNotUnique() throws Exception {
        Map<String, Object> request = format();

        HeldTransactions.defaultIsolation(transactions).race(
                () -> run(() -> api.expect(api.post(FORMATS, request, WRITER), 201)),
                () -> run(() -> assertNameNotUnique(api.post(FORMATS, request, WRITER))));
    }

    private void assertNameNotUnique(MockHttpServletResponse answer) throws Exception {
        JsonNode problem = api.expect(answer, 409);
        assertThat(problem.get("code").asString()).isEqualTo(ErrorCodes.NAME_NOT_UNIQUE);
        assertThat(problem.get("errors").get(0).get("field").asString()).isEqualTo("name");
    }

    @Test // FM-QR-5, FM-QR-6, W27.5: limits of the single values
    void valuesOutOfRange_areRefused() throws Exception {
        api.createFormat("qrSize", 12);
        api.expectViolations(api.post(FORMATS, with(format(), "qrSize", 11.9), WRITER), "qrSize:DECIMAL_MIN");
        api.expectViolations(api.post(FORMATS, with(format(), "textLines", 4), WRITER), "textLines:MAX");
        api.expectViolations(api.post(FORMATS, with(format(), "textLines", 0, "columns", 0, "rows", 101, "fontSize",
                3.9, "pageWidth", 601, "marginTop", -0.1, "labelHeight", 0, "gapVertical", 0.00001), WRITER),
                "textLines:MIN", "columns:MIN", "rows:MAX", "fontSize:DECIMAL_MIN", "pageWidth:DECIMAL_MAX",
                "marginTop:POSITIVE_OR_ZERO", "labelHeight:POSITIVE", "gapVertical:AMOUNT");
        api.expectViolations(api.post(FORMATS, with(format(), "columns", 1, "gapHorizontal", 99_999_999_999L),
                WRITER), "gapHorizontal:MAX");
        api.expectViolations(api.post(FORMATS, with(format(), "name", " "), WRITER), "name:REQUIRED");
        api.expectViolations(api.post(FORMATS, with(format(), "layout", "BESIDE"), WRITER), "layout:INVALID");
    }

    @Test // FM-QR-6, W27.5: everything has to fit the sheet and the label; the message says how much is needed
    void whatDoesNotFit_isRefused() throws Exception {
        api.expectViolations(api.post(FORMATS, with(format(), "columns", 4, "rows", 9), WRITER),
                "columns:LABELS_TOO_WIDE", "rows:LABELS_TOO_HIGH");
        JsonNode problem = api.expect(api.post(FORMATS, with(format(), "qrSize", 30), WRITER), 400);
        assertThat(problem.get("errors").get(0).get("code").asString()).isEqualTo("LABEL_TOO_LOW");
        assertThat(problem.get("errors").get(0).get("message").asString()).contains("47.36 mm", "37 mm");
        JsonNode created = api.createFormat();
        api.expectViolations(api.put(FORMATS + "/" + id(created), with(format(), "labelWidth", 27, "version", 0),
                WRITER), "labelWidth:LABEL_TOO_NARROW");
    }

    @Test // W27.5: numbers in messages have the decimal separator of the message's language
    void messages_writeNumbersInTheirLanguage() throws Exception {
        String body = json.writeValueAsString(with(format(), "labelWidth", 70.25));
        for (Map.Entry<String, String> expected : Map.of("de", "Die Spalten brauchen 210,75 mm",
                "en", "The columns need 210.75 mm").entrySet()) {
            mvc.perform(MockMvcRequestBuilders.post(FORMATS).with(WRITER).contentType(MediaType.APPLICATION_JSON)
                            .content(body).header(HttpHeaders.ACCEPT_LANGUAGE, expected.getKey()))
                    .andExpect(MockMvcResultMatchers.jsonPath("$.errors[0].message")
                            .value(startsWith(expected.getValue())));
        }
    }

    @Test // W27.5, D11: ignoring case and accents, where the names themselves would sort Ab, aC, äa
    void names_sortByTheirComparisonKey() throws Exception {
        String prefix = LabelTestClient.unique("Sorted") + " ";
        for (String name : List.of("aC", "Ab", "äa", "Zz", "äd")) {
            api.createFormat("name", prefix + name, "active", false);
        }

        List<String> names = new ArrayList<>();
        api.expect(api.get(FORMATS + "?active=false&size=200&sort=name,asc", READER), 200).get("content")
                .forEach(entry -> names.add(entry.get("name").asString()));

        assertThat(names).filteredOn(name -> name.startsWith(prefix)).extracting(name ->
                name.substring(prefix.length())).containsExactly("äa", "Ab", "aC", "äd", "Zz");
    }

    @Test // W27.2, W27.5: the choice of a print shows active formats only
    void list_isFiltered() throws Exception {
        long inactive = id(api.createFormat("active", false));

        JsonNode found = api.expect(api.get(FORMATS + "?active=false&size=200&sort=name,asc", READER), 200)
                .get("content");
        List<Long> ids = new ArrayList<>();
        found.forEach(entry -> {
            assertThat(entry.get("active").asBoolean()).isFalse();
            ids.add(id(entry));
        });
        assertThat(ids).contains(inactive);
        api.expect(api.get(FORMATS + "?active=true&size=1&sort=active,desc", READER), 200).get("content")
                .forEach(entry -> assertThat(entry.get("active").asBoolean()).isTrue());
    }

    @Test // FM-QR-5, W27.4
    void testPage_isAPdfWithAllFrames() throws Exception {
        JsonNode format = api.createFormat("active", false);

        MockHttpServletResponse answer = api.get(FORMATS + "/" + id(format) + "/test-page", READER);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).isEqualTo(MediaType.APPLICATION_PDF_VALUE);
        assertThat(PrintedSheets.read(answer.getContentAsByteArray())).singleElement()
                .satisfies(page -> assertThat(page.frames()).hasSize(24));
        api.expectProblem(api.get(FORMATS + "/0/test-page", READER), 404, ErrorCodes.NOT_FOUND);
    }

    @Test // FM-SET "Etiketten": no default at first; everybody may read the setting
    void defaultFormat_isNone() throws Exception {
        assertThat(settings.value(LabelSettings.DEFAULT_FORMAT)).isEqualTo(LabelSettings.NONE);
        JsonNode all = api.expect(api.get("/api/v1/settings", READER), 200);
        assertThat(all.toString()).contains("labels.defaultFormatId");
    }

    @Test // Q-SEC-5
    void permissions() throws Exception {
        RequestPostProcessor other = TestUsers.withPermissions(Permission.STOCK_BOOK);
        assertThat(api.get(FORMATS, other).getStatus()).isEqualTo(403);
        assertThat(api.get(FORMATS + "/1/test-page", other).getStatus()).isEqualTo(403);
        assertThat(api.post(FORMATS, format(), READER).getStatus()).isEqualTo(403);
        assertThat(api.put(FORMATS + "/1", with(format(), "version", 0), READER).getStatus()).isEqualTo(403);
        assertThat(api.delete(FORMATS + "/1?version=0", READER).getStatus()).isEqualTo(403);
        assertThat(formats.get(1).system()).isTrue();
    }
}
