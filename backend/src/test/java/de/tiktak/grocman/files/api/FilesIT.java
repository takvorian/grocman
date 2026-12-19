package de.tiktak.grocman.files.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.files.domain.FileMetadata;
import de.tiktak.grocman.files.domain.FileService;
import de.tiktak.grocman.files.domain.SampleFiles;
import de.tiktak.grocman.files.domain.StoredFile;
import de.tiktak.grocman.files.persistence.StoredFileRepository;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestFileHolder;
import de.tiktak.grocman.testsupport.TestFileHolderRepository;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.stream.Stream;
import org.hibernate.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Files in the database (E6, API-C-10): upload, recognition by content, limits, download headers, metadata and
 * {@link FileService} for other modules. Runs on H2, MariaDB and PostgreSQL, including a file at the size limit.
 */
@IntegrationTest
class FilesIT {

    private static final String FILES = "/api/v1/files";
    private static final RequestPostProcessor WRITER = TestUsers.withPermissions(Permission.MASTERDATA_WRITE);
    private static final RequestPostProcessor READER = TestUsers.withPermissions(Permission.STOCK_READ);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FileService files;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private TestUsers users;

    @Autowired
    private StoredFileRepository storedFiles;

    @Autowired
    private TestFileHolderRepository holders;

    static Stream<Arguments> allowedFiles() {
        return Stream.of(
                Arguments.of("photo.jpg", SampleFiles.JPEG, "image/jpeg"),
                Arguments.of("logo.png", SampleFiles.PNG, "image/png"),
                Arguments.of("anim.gif", SampleFiles.GIF, "image/gif"),
                Arguments.of("photo.webp", SampleFiles.WEBP, "image/webp"),
                Arguments.of("recipe.pdf", SampleFiles.PDF, "application/pdf"),
                Arguments.of("note.m4a", SampleFiles.M4A, "audio/mp4"),
                Arguments.of("note.mp4", SampleFiles.ANDROID_MP4, "audio/mp4"),
                Arguments.of("note.ogg", SampleFiles.OGG, "audio/ogg"),
                Arguments.of("note.webm", SampleFiles.WEBM, "audio/webm"),
                Arguments.of("song.mp3", SampleFiles.MP3_ID3, "audio/mpeg"),
                Arguments.of("frame.mp3", SampleFiles.MP3_FRAME, "audio/mpeg"),
                Arguments.of("note.wav", SampleFiles.WAV, "audio/wav"),
                // the name and the claimed type do not count
                Arguments.of("picture.bin", SampleFiles.PNG, "image/png"));
    }

    @ParameterizedTest // API-C-10: every allowed type, recognised from the content
    @MethodSource("allowedFiles")
    void allowedFile_isStoredWithTheTypeOfItsContent(String name, byte[] content, String contentType)
            throws Exception {
        MvcResult result = upload(WRITER, name, "application/octet-stream", content)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.contentType").value(contentType))
                .andExpect(jsonPath("$.size").value(content.length))
                .andExpect(jsonPath("$.checksum").value(sha256(content)))
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(FILES + "/")))
                .andReturn();
        String location = result.getResponse().getHeader(HttpHeaders.LOCATION);

        mvc.perform(get(location).with(READER))
                .andExpect(status().isOk())
                .andExpect(content().contentType(contentType))
                .andExpect(content().bytes(content));
    }

    static Stream<Arguments> disguisedFiles() {
        return Stream.of(
                Arguments.of("page.png", SampleFiles.HTML, "image/png"),
                Arguments.of("drawing.svg", SampleFiles.SVG, "image/svg+xml"),
                Arguments.of("image.jpg", SampleFiles.SVG, "image/jpeg"),
                Arguments.of("setup.pdf", SampleFiles.EXECUTABLE, "application/pdf"),
                Arguments.of("archive.zip", SampleFiles.ZIP, "application/zip"),
                Arguments.of("video.webm", SampleFiles.MATROSKA_VIDEO, "audio/webm"),
                Arguments.of("notes.txt", SampleFiles.TEXT, "text/plain"));
    }

    @ParameterizedTest // API-C-10: HTML named .png, SVG, executables and other content are refused
    @MethodSource("disguisedFiles")
    void otherContent_isRefused(String name, byte[] content, String claimedType) throws Exception {
        upload(WRITER, name, claimedType, content)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("file"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_FILE_TYPE_NOT_ALLOWED))
                .andExpect(jsonPath("$.errors[0].message").value(org.hamcrest.Matchers.containsString("image/png")));
    }

    @Test // API-C-10: an empty file and a request without file are refused
    void emptyOrMissingFile_isRefused() throws Exception {
        upload(WRITER, "empty.png", "image/png", new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("file"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_FILE_EMPTY));
        mvc.perform(multipart(FILES).file(new MockMultipartFile("other", "a.png", "image/png", SampleFiles.PNG))
                        .with(WRITER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").exists());
    }

    @Test // E6, API-C-10: a file of exactly 10 MiB is stored and read back unchanged on every database
    void fileAtTheLimit_isStoredAndReadBack() throws Exception {
        byte[] content = SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES);

        String location = upload(WRITER, "large.jpg", "image/jpeg", content)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.size").value(FileService.MAX_SIZE_BYTES))
                .andExpect(jsonPath("$.checksum").value(sha256(content)))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        byte[] downloaded = mvc.perform(get(location).with(READER))
                .andExpect(status().isOk())
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, FileService.MAX_SIZE_BYTES))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(Arrays.equals(downloaded, content)).isTrue();
    }

    @ParameterizedTest // E6, API-C-10 (review F1): worst-case content for escaping drivers, exactly 10 MiB
    @ValueSource(bytes = {0x00, '\'', '\\', '"'})
    void worstCaseContentAtTheLimit_isStoredAndReadBack(byte filling) throws Exception {
        byte[] content = new byte[FileService.MAX_SIZE_BYTES];
        Arrays.fill(content, filling);
        System.arraycopy(SampleFiles.JPEG, 0, content, 0, SampleFiles.JPEG.length);

        String location = upload(WRITER, "worst.jpg", "image/jpeg", content)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.checksum").value(sha256(content)))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        byte[] downloaded = mvc.perform(get(location).with(READER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(Arrays.equals(downloaded, content)).isTrue();
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
        assertThat(Arrays.equals(files.content(id).content(), content)).isTrue();
        files.delete(id);
    }

    @ParameterizedTest // API-C-10 (review F6): long names in any script fit; only characters and length are checked
    @ValueSource(strings = {"Ж", "食", "\uD83C\uDF45"})
    void longNamesInAnyScript_areStored(String character) throws Exception {
        String name = character.repeat((StoredFile.NAME_MAX_LENGTH - ".jpg".length()) / character.length()) + ".jpg";

        upload(WRITER, name, "image/jpeg", SampleFiles.JPEG)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name));
        upload(WRITER, character + name, "image/jpeg", SampleFiles.JPEG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
    }

    @Test // API-C-10, Q-SEC-3 (review): the app uploads and downloads with its bearer token
    void uploadAndDownload_workWithABearerToken() throws Exception {
        TestToken app = users.tokenWithPermissions(Permission.RECIPE_WRITE);
        String location = upload(app, "token.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        mvc.perform(get(location).with(users.tokenWithPermissions())).andExpect(status().isOk())
                .andExpect(content().bytes(SampleFiles.PNG));
        upload(users.tokenWithPermissions(Permission.STOCK_READ), "token.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isForbidden());
    }

    @Test // Q-SEC-10: the audit columns of stored_file name the uploading user
    void upload_recordsTheUser() throws Exception {
        TestSession writer = users.loginWithPermissions(Permission.MEALPLAN_WRITE);
        String location = upload(writer, "audit.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        StoredFile row = storedFiles.findById(Long.parseLong(location.substring(location.lastIndexOf('/') + 1)))
                .orElseThrow();
        assertThat(row.getCreatedBy()).isEqualTo(writer.userId());
        assertThat(row.getUpdatedBy()).isEqualTo(writer.userId());
    }

    @Test // E6 (review hint): clearing the reference and deleting the file in one transaction works on every database
    void deleteAfterClearingTheReferenceInOneTransaction_works() {
        FileMetadata stored = files.store("referenced.png", SampleFiles.PNG);
        long holderId = holders.save(new TestFileHolder(stored.id())).getId();

        transactions.executeWithoutResult(status -> {
            holders.findById(holderId).orElseThrow().clearFile();
            files.delete(stored.id());
        });

        assertThat(files.exists(stored.id())).isFalse();
        assertThat(holders.findById(holderId).orElseThrow().getFileId()).isNull();
    }

    @Test // API-C-10: one byte above the limit is 413 PAYLOAD_TOO_LARGE as problem details
    void fileAboveTheLimit_isTooLarge() throws Exception {
        upload(WRITER, "huge.jpg", "image/jpeg", SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES + 1))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(ErrorCodes.PAYLOAD_TOO_LARGE));
    }

    @Test // API-C-10: the name loses directories, keeps quotes and umlauts, refuses line breaks
    void fileName_isCleanedAndValidated() throws Exception {
        upload(WRITER, "C:\\Users\\x\\..\\Grüße \"Oma\".png", "image/png", SampleFiles.PNG)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Grüße \"Oma\".png"));
        upload(WRITER, "../../etc/passwd.png", "image/png", SampleFiles.PNG)
                .andExpect(jsonPath("$.name").value("passwd.png"));
        upload(WRITER, "  spaced.png  ", "image/png", SampleFiles.PNG)
                .andExpect(jsonPath("$.name").value("spaced.png"));
        upload(WRITER, "a\nb.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("file"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_INVALID_CHARACTER));
        upload(WRITER, "folder/", "image/png", SampleFiles.PNG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        upload(WRITER, "n".repeat(StoredFile.NAME_MAX_LENGTH + 1), "image/png", SampleFiles.PNG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_NAME_TOO_LONG));
    }

    @Test // API-C-10: download headers: type, length, ETag, caching, no sniffing, CSP, inline with encoded name
    void download_hasProtectiveAndCachingHeaders() throws Exception {
        FileMetadata stored = files.store("Grüße \"Oma\".png", SampleFiles.PNG);

        mvc.perform(get(FILES + "/" + stored.id()).with(READER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, SampleFiles.PNG.length))
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + stored.checksum() + "\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, private, immutable"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'none'; img-src 'self'; media-src 'self'; sandbox"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"Gr__e _Oma_.png\"; filename*=UTF-8''Gr%C3%BC%C3%9Fe%20%22Oma%22.png"))
                .andExpect(header().doesNotExist(HttpHeaders.PRAGMA))
                .andExpect(header().doesNotExist(HttpHeaders.EXPIRES));
    }

    @Test // API-C-10: a PDF is an attachment
    void pdf_isDownloadedAsAttachment() throws Exception {
        FileMetadata stored = files.store("recipe.pdf", SampleFiles.PDF);

        mvc.perform(get(FILES + "/" + stored.id()).with(READER))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, startsWith("attachment; ")));
    }

    @Test // API-C-10: If-None-Match with the ETag gives 304 without body
    void matchingETag_isNotModified() throws Exception {
        FileMetadata stored = files.store("etag.png", SampleFiles.PNG);
        String etag = "\"" + stored.checksum() + "\"";

        mvc.perform(get(FILES + "/" + stored.id()).with(READER).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(content().bytes(new byte[0]));
        mvc.perform(get(FILES + "/" + stored.id()).with(READER).header(HttpHeaders.IF_NONE_MATCH, "\"other\""))
                .andExpect(status().isOk());
        // RFC 9110: lists, weak comparison and "*" (Spring's conditional-request handling)
        for (String condition : new String[] {"\"other\", " + etag, "W/" + etag, "*"}) {
            int status = mvc.perform(get(FILES + "/" + stored.id()).with(READER)
                    .header(HttpHeaders.IF_NONE_MATCH, condition)).andReturn().getResponse().getStatus();
            assertThat(status).as(condition).isEqualTo(304);
        }
    }

    @Test // API-C-10 (voice notes): byte ranges give 206 with the requested part
    void range_givesThePartialContent() throws Exception {
        FileMetadata stored = files.store("note.ogg", SampleFiles.OGG);

        mvc.perform(get(FILES + "/" + stored.id()).with(READER).header(HttpHeaders.RANGE, "bytes=4-9"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 4-9/" + SampleFiles.OGG.length))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "audio/ogg"))
                .andExpect(content().bytes(Arrays.copyOfRange(SampleFiles.OGG, 4, 10)));
        // review hint: a 416 never carries the file
        mvc.perform(get(FILES + "/" + stored.id()).with(READER).header(HttpHeaders.RANGE, "bytes=900-999"))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(result -> assertThat(new String(result.getResponse().getContentAsByteArray(),
                        StandardCharsets.ISO_8859_1)).doesNotContain(new String(SampleFiles.OGG,
                        StandardCharsets.ISO_8859_1)));
    }

    @Test // API-C-10: the metadata without the content
    void metadata_describesTheFile() throws Exception {
        FileMetadata stored = files.store("meta.gif", SampleFiles.GIF);

        mvc.perform(get(FILES + "/" + stored.id() + "/metadata").with(READER))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":" + stored.id() + ",\"name\":\"meta.gif\",\"contentType\":"
                        + "\"image/gif\",\"size\":" + SampleFiles.GIF.length + ",\"checksum\":\""
                        + sha256(SampleFiles.GIF) + "\"}", org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test // API-C-10: unknown ids are 404 problem details
    void unknownFile_isNotFound() throws Exception {
        mvc.perform(get(FILES + "/987654321").with(READER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCodes.NOT_FOUND));
        mvc.perform(get(FILES + "/987654321/metadata").with(READER))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest // Q-SEC-5: uploading needs any of the write permissions
    @EnumSource(value = Permission.class,
            names = {"MASTERDATA_WRITE", "RECIPE_WRITE", "MEALPLAN_WRITE", "SETTINGS_ADMIN"})
    void anyWritePermission_mayUpload(Permission permission) throws Exception {
        upload(TestUsers.withPermissions(permission), "p.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isCreated());
    }

    @Test // Q-SEC-1, Q-SEC-5: reading needs a sign-in only, uploading a write permission
    void permissions() throws Exception {
        FileMetadata stored = files.store("perm.png", SampleFiles.PNG);

        upload(READER, "p.png", "image/png", SampleFiles.PNG)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        upload(TestUsers.withPermissions(Permission.STOCK_BOOK, Permission.SHOPPING_WRITE), "p.png", "image/png",
                SampleFiles.PNG)
                .andExpect(status().isForbidden());
        TestSession anonymous = users.anonymous();
        upload(anonymous, "p.png", "image/png", SampleFiles.PNG).andExpect(status().isUnauthorized());
        mvc.perform(get(FILES + "/" + stored.id())).andExpect(status().isUnauthorized());
        mvc.perform(get(FILES + "/" + stored.id() + "/metadata")).andExpect(status().isUnauthorized());
        mvc.perform(get(FILES + "/" + stored.id()).with(TestUsers.withPermissions()))
                .andExpect(status().isOk());
    }

    @Test // E6: FileService for other modules: store, exists, metadata, delete (also of a missing file)
    void fileService_forOtherModules() {
        FileMetadata stored = files.store("import.webp", SampleFiles.WEBP);

        assertThat(files.exists(stored.id())).isTrue();
        assertThat(files.metadata(stored.id())).isEqualTo(stored);
        assertThat(files.content(stored.id()).content()).isEqualTo(SampleFiles.WEBP);

        files.delete(stored.id());

        assertThat(files.exists(stored.id())).isFalse();
        assertThatThrownBy(() -> files.metadata(stored.id())).isInstanceOf(NotFoundException.class);
        files.delete(stored.id());
    }

    @Test // E6: imports above the limit are refused by the service too
    void fileServiceAboveTheLimit_isTooLarge() {
        assertThatThrownBy(() -> files.store("big.jpg", SampleFiles.jpegOfSize(FileService.MAX_SIZE_BYTES + 1)))
                .hasFieldOrPropertyWithValue("code", ErrorCodes.PAYLOAD_TOO_LARGE);
    }

    @Test // E6: metadata and existence are queries without the entity, so the content is never read
    void metadata_doesNotLoadTheContent() {
        FileMetadata stored = files.store("lazy.png", SampleFiles.PNG);

        transactions.executeWithoutResult(status -> {
            assertThat(files.metadata(stored.id())).isEqualTo(stored);
            assertThat(files.exists(stored.id())).isTrue();
            assertThat(entityManager.unwrap(Session.class).getStatistics().getEntityCount()).isZero();
            // review hint: the content is a projection too, so Hibernate keeps no second copy of it
            assertThat(files.content(stored.id()).content()).isEqualTo(SampleFiles.PNG);
            assertThat(entityManager.unwrap(Session.class).getStatistics().getEntityCount()).isZero();
        });
    }

    private ResultActions upload(RequestPostProcessor user, String name, String type, byte[] content)
            throws Exception {
        return mvc.perform(multipart(FILES).file(new MockMultipartFile("file", name, type, content)).with(user));
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }
}
