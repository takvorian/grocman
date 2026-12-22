package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.GROUP_ORDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.OUTSIDER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.PRODUCT_GROUPS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.READER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.STORES;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.withVersion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.file.domain.SampleFiles;
import de.tiktak.grocman.masterdata.domain.PictureUse;
import de.tiktak.grocman.masterdata.domain.RecordUse;
import de.tiktak.grocman.masterdata.domain.TestImages;
import de.tiktak.grocman.masterdata.domain.TestRecordUses;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Stores and their logos through the API (FM-L-2, FM-L-4, W10.1, Q-SEC-5). */
@IntegrationTest
@Import(TestRecordUses.class)
class StoresIT {

    private static final String FILES = "/api/v1/files/";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private FileService files;

    private MasterDataClient api;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
    }

    private static Map<String, Object> store(String name, String color, String receiptText) {
        return body("name", name, "description", "Main street", "color", color, "receiptText", receiptText,
                "active", true);
    }

    private JsonNode createStore() throws Exception {
        return api.create(STORES, store(unique("Market"), "#0050AA", null));
    }

    @Test // W10.1, FM-L-2, FM-L-4: name, description, colour, receipt text, position, active flag; no logo at first
    void store_lifecycle() throws Exception {
        String name = unique("REWE");
        JsonNode created = api.expect(api.postJson(STORES, store(name, "#cc071e", "  REWE Markt GmbH "), WRITER)
                .andExpect(jsonPath("$.color").value("#CC071E"))
                .andExpect(jsonPath("$.receiptText").value("REWE Markt GmbH"))
                .andExpect(jsonPath("$.description").value("Main street"))
                .andExpect(jsonPath("$.logoFileId").doesNotExist())
                .andExpect(jsonPath("$.usage.products").value(0))
                .andExpect(jsonPath("$.usage.total").value(0)), 201);
        String path = STORES + "/" + created.get("id").asLong();

        // FM-L-4: without receipt text the name counts; the receipt text is optional
        api.putJson(path, withVersion(body("name", name, "color", "#123456", "receiptText", " ", "active", false),
                        0), WRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptText").doesNotExist())
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(1));

        api.deleteAs(path, 1, WRITER).andExpect(status().isNoContent());
        api.getAs(path, READER).andExpect(status().isNotFound());
    }

    @Test // FM-L-2: the colour is #RRGGBB like the colours of keys; FM-L-4: the receipt text has no invisible marks
    void invalidColorsAndReceiptTexts_areFieldErrors() throws Exception {
        for (String color : new String[] {"red", "#FFF", "#GGGGGG", "#11223344", "123456"}) {
            api.postJson(STORES, store(unique("Color"), color, null), WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("color"))
                    .andExpect(jsonPath("$.errors[0].code").value("PATTERN"));
        }
        api.postJson(STORES, store(unique("Marks"), "#000000", "REWE\u202EMarkt"), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("receiptText"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_INVALID_CHARACTER));
        JsonNode created = createStore();
        api.putJson(STORES + "/" + created.get("id").asLong(), withVersion(store(created.get("name").asString(),
                        "#000000", "a\u200Bb"), 0), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("receiptText"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_INVALID_CHARACTER));
    }

    @Test // FM-L-4: the receipt text is one line: line breaks and tabs are refused, inner spaces collapsed
    void receiptText_isASingleLine() throws Exception {
        for (String text : new String[] {"REWE\nMarkt", "REWE\r\nMarkt", "REWE\tMarkt", "REWE\u000BMarkt",
                "REWE\fMarkt", "REWE\u2028Markt", "REWE\u2029Markt"}) {
            api.postJson(STORES, store(unique("Lines"), "#000000", text), WRITER)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("receiptText"))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_NOT_SINGLE_LINE));
        }
        JsonNode created = api.expect(api.postJson(STORES, store(unique("Spaces"), "#000000",
                " \nREWE   Markt\u00A0\u2003GmbH \n"), WRITER), 201);
        assertThat(created.get("receiptText").asString()).isEqualTo("REWE Markt GmbH");
        api.putJson(STORES + "/" + created.get("id").asLong(), withVersion(store(created.get("name").asString(),
                        "#000000", "Edeka\nCenter"), 0), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_NOT_SINGLE_LINE));
    }

    @Test // FM-L-4: the limit of 100 characters counts what is stored: trimmed, inner spaces collapsed
    void receiptText_isMeasuredAsStored() throws Exception {
        String half = "x".repeat(50);
        api.postJson(STORES, store(unique("Spaced"), "#000000", " " + half + " ".repeat(60) + "y "), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptText").value(half + " y"));
        api.postJson(STORES, store(unique("Full"), "#000000", half + half), WRITER)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiptText").value(half + half));
        api.postJson(STORES, store(unique("Long"), "#000000", half + half + "x"), WRITER)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("receiptText"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_TEXT_TOO_LONG));
    }

    @Test // D11: store names are unique ignoring case and accents
    void nameVariants_areConflicts() throws Exception {
        String name = unique("Édeka");
        api.create(STORES, store(name, "#FFD700", null));
        JsonNode other = createStore();

        api.postJson(STORES, store(name.toUpperCase().replace("É", "E"), "#FFD700", null), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
        api.putJson(STORES + "/" + other.get("id").asLong(), withVersion(store(name, "#FFD700", null), 0), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NAME_NOT_UNIQUE))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_NOT_UNIQUE));
    }

    @Test // Q-UX-2: search and filter
    void list_searchesAndFilters() throws Exception {
        String marker = unique("Wochenmarkt").replace(" ", "");
        api.create(STORES, store(marker + " Nord", "#000000", null));
        api.create(STORES, body("name", marker + " Süd", "color", "#000000", "active", false));

        assertThat(api.list(STORES + "?q=" + marker.toLowerCase())).hasSize(2);
        assertThat(api.list(STORES + "?q=" + marker + "&active=false")).singleElement()
                .satisfies(node -> assertThat(node.get("name").asString()).isEqualTo(marker + " Süd"));
    }

    @Test // W10.1: a store in use shows its products and is deactivated, not deleted
    void usedStore_isNotDeleted() throws Exception {
        JsonNode created = createStore();
        long id = created.get("id").asLong();
        TestRecordUses.use(RecordUse.STORE_PRODUCTS, id, 48);

        api.getAs(STORES + "/" + id, READER)
                .andExpect(jsonPath("$.usage.products").value(48))
                .andExpect(jsonPath("$.usage.total").value(48));
        api.deleteAs(STORES + "/" + id, 0, WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.STORE_IN_USE));
        TestRecordUses.use(RecordUse.STORE_PRODUCTS, id, 0);
        api.deleteAs(STORES + "/" + id, 0, WRITER).andExpect(status().isNoContent());
    }

    @Test // W10.1: drag to reorder; the list names every store once with the version read
    void reorder() throws Exception {
        createStore();
        List<JsonNode> all = api.list(STORES + "?size=500");
        List<Map<String, Object>> entries = new ArrayList<>(all.reversed().stream()
                .map(MasterDataClient::entry).toList());

        JsonNode content = api.expect(api.putJson(STORES + "/order", body("stores", entries), WRITER), 200)
                .get("content");
        assertThat(content.get(0).get("id").asLong()).isEqualTo(all.getLast().get("id").asLong());
        assertThat(content.get(0).get("sortOrder").asInt()).isEqualTo(1);

        api.putJson(STORES + "/order", body("stores", entries.subList(1, entries.size())), WRITER)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.ORDER_MISMATCH));
        api.putJson(STORES + "/order", body("stores", entries), READER).andExpect(status().isForbidden());
    }

    @Test // FM-L-3: deleting a store deletes its own product group order in the same transaction
    void deletedStore_takesItsGroupOrderAlong() throws Exception {
        JsonNode store = createStore();
        long storeId = store.get("id").asLong();
        api.create(PRODUCT_GROUPS, body("name", unique("Bread"), "active", true));
        JsonNode order = api.getJson(GROUP_ORDER + "?storeId=" + storeId);
        List<Map<String, Object>> entries = new ArrayList<>();
        order.get("productGroups").forEach(position -> entries.add(body("id",
                position.get("productGroup").get("id").asLong())));
        api.expect(api.putJson(GROUP_ORDER + "?storeId=" + storeId, body("productGroups", entries.reversed()),
                WRITER), 200);

        api.deleteAs(STORES + "/" + storeId, 0, WRITER).andExpect(status().isNoContent());

        api.getAs(GROUP_ORDER + "?storeId=" + storeId, READER).andExpect(status().isNotFound());
    }

    @Test // FM-L-2: a large JPEG becomes a PNG of at most 256 px edge length, aspect ratio kept
    void largeJpegLogo_isScaledDownToPng() throws Exception {
        JsonNode store = createStore();

        JsonNode updated = api.expect(uploadLogo(store, 0, "photo.jpg", TestImages.jpeg(1200, 600))
                .andExpect(jsonPath("$.version").value(1)), 200);

        BufferedImage logo = logoOf(updated);
        assertThat(logo.getWidth()).isEqualTo(PictureUse.LOGO.maxEdge());
        assertThat(logo.getHeight()).isEqualTo(PictureUse.LOGO.maxEdge() / 2);
        assertThat(files.metadata(updated.get("logoFileId").asLong()).contentType()).isEqualTo("image/png");
    }

    @Test // FM-L-2: a tall PNG keeps its transparency; a GIF is accepted; a small logo is never scaled up
    void pngGifAndSmallLogos() throws Exception {
        JsonNode store = createStore();

        JsonNode tall = api.expect(uploadLogo(store, 0, "logo.png", TestImages.transparentPng(300, 600)), 200);
        BufferedImage png = logoOf(tall);
        assertThat(png.getWidth()).isEqualTo(128);
        assertThat(png.getHeight()).isEqualTo(256);
        assertThat(png.getColorModel().hasAlpha()).isTrue();
        assertThat(png.getRGB(10, 128) >>> 24).isZero();
        assertThat(png.getRGB(118, 128) >>> 24).isEqualTo(0xFF);

        JsonNode small = api.expect(uploadLogo(tall, 1, "logo.gif", TestImages.gif(40, 20)), 200);
        BufferedImage gif = logoOf(small);
        assertThat(gif.getWidth()).isEqualTo(40);
        assertThat(gif.getHeight()).isEqualTo(20);
    }

    @Test // FM-L-2: replacing or removing the logo deletes the old file; deleting the store deletes its logo
    void oldLogoFiles_areDeleted() throws Exception {
        JsonNode store = createStore();
        JsonNode first = api.expect(uploadLogo(store, 0, "a.png", TestImages.png(300, 300)), 200);
        long firstFile = first.get("logoFileId").asLong();

        JsonNode second = api.expect(uploadLogo(first, 1, "b.png", TestImages.png(100, 100)), 200);
        long secondFile = second.get("logoFileId").asLong();
        assertThat(secondFile).isNotEqualTo(firstFile);
        assertThat(files.exists(firstFile)).isFalse();
        assertThat(files.exists(secondFile)).isTrue();

        String path = STORES + "/" + store.get("id").asLong();
        JsonNode removed = api.expect(mvc.perform(delete(path + "/logo").param("version", "2").with(WRITER)), 200);
        assertThat(removed.get("logoFileId")).isNull();
        assertThat(files.exists(secondFile)).isFalse();
        mvc.perform(delete(path + "/logo").param("version", "3").with(WRITER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));

        JsonNode third = api.expect(uploadLogo(removed, 3, "c.png", TestImages.png(50, 50)), 200);
        api.deleteAs(path, 4, WRITER).andExpect(status().isNoContent());
        assertThat(files.exists(third.get("logoFileId").asLong())).isFalse();
    }

    @Test // FM-L-2, E6: SVG, HTML, WebP and PDF are refused; damaged pictures are 400, never 500
    void unsupportedAndDamagedFiles_areRefused() throws Exception {
        JsonNode store = createStore();
        for (byte[] content : List.of(SampleFiles.SVG, SampleFiles.HTML, SampleFiles.WEBP, SampleFiles.PDF)) {
            uploadLogo(store, 0, "logo.svg", content)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value(FileService.FILE_FIELD))
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED));
        }
        for (byte[] content : List.of(TestImages.damagedPng(), TestImages.truncatedJpeg(), SampleFiles.PNG,
                SampleFiles.GIF)) {
            uploadLogo(store, 0, "logo.png", content)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMAGE_UNREADABLE));
        }
        uploadLogo(store, 0, "empty.png", new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_FILE_EMPTY));
        api.getAs(STORES + "/" + store.get("id").asLong(), READER)
                .andExpect(jsonPath("$.logoFileId").doesNotExist())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test // FM-L-2: a decompression bomb is refused from its header; more than 10 MiB is 413
    void oversizedPictures_areRefused() throws Exception {
        JsonNode store = createStore();

        uploadLogo(store, 0, "bomb.png", TestImages.pngClaiming(100_000, 100_000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_IMAGE_TOO_LARGE));
        uploadLogo(store, 0, "huge.jpg", SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES + 1))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value(ErrorCodes.PAYLOAD_TOO_LARGE));
    }

    @Test // API-C-6, Q-SEC-5: the logo needs the version read and MASTERDATA_WRITE
    void logo_needsVersionAndPermission() throws Exception {
        JsonNode store = createStore();
        byte[] png = TestImages.png(20, 20);

        uploadLogo(store, 5, "a.png", png)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        mvc.perform(logoRequest(store, png, WRITER)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));
        mvc.perform(logoRequest(store, png, WRITER).header(HttpHeaders.IF_MATCH, "0")).andExpect(status().isOk());
        mvc.perform(logoRequest(store, png, READER).param("version", "1")).andExpect(status().isForbidden());
        mvc.perform(delete(STORES + "/" + store.get("id").asLong() + "/logo").param("version", "1").with(READER))
                .andExpect(status().isForbidden());
        api.getAs(STORES, OUTSIDER).andExpect(status().isForbidden());
        api.getAs(STORES + "/" + store.get("id").asLong(), OUTSIDER).andExpect(status().isForbidden());
        api.postJson(STORES, store(unique("Reader"), "#000000", null), READER).andExpect(status().isForbidden());
        uploadLogo(body("id", -1L), 0, "a.png", png).andExpect(status().isNotFound());
    }

    private ResultActions uploadLogo(JsonNode store, long version, String name, byte[] content) throws Exception {
        return uploadLogo(body("id", store.get("id").asLong()), version, name, content);
    }

    private ResultActions uploadLogo(Map<String, Object> store, long version, String name, byte[] content)
            throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, STORES + "/" + store.get("id") + "/logo")
                .file(new MockMultipartFile(FileService.FILE_FIELD, name, "image/png", content))
                .param("version", Long.toString(version)).with(WRITER));
    }

    private static MockMultipartHttpServletRequestBuilder logoRequest(JsonNode store, byte[] content,
            RequestPostProcessor user) {
        return multipart(HttpMethod.PUT, STORES + "/" + store.get("id").asLong() + "/logo")
                .file(new MockMultipartFile(FileService.FILE_FIELD, "a.png", "image/png", content)).with(user);
    }

    private BufferedImage logoOf(JsonNode store) throws Exception {
        long fileId = store.get("logoFileId").asLong();
        byte[] content = mvc.perform(get(FILES + fileId).with(READER)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return TestImages.read(content);
    }
}
