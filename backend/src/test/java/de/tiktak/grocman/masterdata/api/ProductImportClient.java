package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import de.tiktak.grocman.file.domain.FileService;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** Calls of the CSV import of products (W06.5) and what integration tests look at in its answer. */
final class ProductImportClient {

    static final String IMPORT = ProductFixtures.PRODUCTS + "/import";
    private static final String ENGLISH = "en";

    private final MockMvc mvc;
    private final MasterDataClient api;

    ProductImportClient(MockMvc mvc, MasterDataClient api) {
        this.mvc = mvc;
        this.api = api;
    }

    ResultActions importFile(byte[] file, boolean dryRun, RequestPostProcessor user) throws Exception {
        return mvc.perform(multipart(IMPORT).file(new MockMultipartFile(FileService.FILE_FIELD, "products.csv",
                "text/csv", file)).param("dryRun", Boolean.toString(dryRun))
                .header(HttpHeaders.ACCEPT_LANGUAGE, ENGLISH).with(user));
    }

    ResultActions importLines(boolean dryRun, String... lines) throws Exception {
        return importFile(String.join("\r\n", lines).getBytes(StandardCharsets.UTF_8), dryRun, WRITER);
    }

    JsonNode preview(String... lines) throws Exception {
        return api.expect(importLines(true, lines), 200);
    }

    JsonNode imported(String... lines) throws Exception {
        return api.expect(importLines(false, lines), 200);
    }

    /** {@code row: column old -> new} for every change of the preview. */
    static List<String> changes(JsonNode result) {
        List<String> changes = new ArrayList<>();
        result.get("rows").forEach(row -> row.get("changes").forEach(change -> changes.add(row.get("row").asInt() + ": "
                + change.get("column").asString() + " " + text(change, "oldValue") + " -> "
                + text(change, "newValue"))));
        return changes;
    }

    private static String text(JsonNode change, String property) {
        return change.has(property) ? change.get(property).asString() : "none";
    }

    /** {@code row: column CODE} for every error of the preview. */
    static List<String> errors(JsonNode result) {
        List<String> errors = new ArrayList<>();
        result.get("rows").forEach(row -> row.get("errors").forEach(error -> {
            assertThat(error.get("message").asString()).isNotBlank();
            errors.add(row.get("row").asInt() + ": " + error.get("field").asString() + " "
                    + error.get("code").asString());
        }));
        return errors;
    }

    static void assertCounts(JsonNode result, int created, int changed, int unchanged, int refused) {
        assertThat(List.of(result.get("created").asInt(), result.get("changed").asInt(),
                result.get("unchanged").asInt(), result.get("refused").asInt()))
                .containsExactly(created, changed, unchanged, refused);
    }
}
