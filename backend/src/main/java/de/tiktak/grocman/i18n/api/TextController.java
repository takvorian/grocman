package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.i18n.domain.TextFilter;
import de.tiktak.grocman.i18n.domain.TextMaintenanceService;
import de.tiktak.grocman.i18n.domain.TextTransferService;
import de.tiktak.grocman.i18n.domain.TransferFormat;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Text maintenance (API-BASE {@code /i18n/texts}, W25.1, W25.2, W25.4). */
@RestController
@RequestMapping("/api/v1/i18n/texts")
@Tag(name = "i18n")
public class TextController {

    private static final String FORMAT_FIELD = "format";
    private static final String FILE_NAME_PREFIX = "texts_";
    private static final MediaType PROPERTIES = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);
    private static final String CHARSET = "charset";
    private static final Set<String> UTF_8_NAMES = Set.of("UTF-8", "UTF8");
    private static final List<MediaType> IMPORT_TYPES = List.of(MediaType.TEXT_PLAIN, MediaType.APPLICATION_JSON);
    /** M1-B0 (7): the texts file as properties, in the contract. */
    private static final String PROPERTIES_FILE = "A properties file in UTF-8: one key=text line per text "
            + "(Java properties syntax: # comments, \\uXXXX escapes, a trailing backslash continues a line).";
    /** M1-B0 (7): the texts file as JSON, in the contract. */
    private static final String JSON_FILE = "One flat JSON object: text key to text, every value a string.";

    private final TextMaintenanceService maintenance;
    private final TextTransferService transfer;
    private final I18nMapper mapper;

    public TextController(TextMaintenanceService maintenance, TextTransferService transfer, I18nMapper mapper) {
        this.maintenance = maintenance;
        this.transfer = transfer;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Text keys with their texts per language (W25.1)",
            description = "Paged by key. The search ignores case but not accents and looks at "
                    + "the key and the texts of the shown languages; it behaves the same on every database.")
    @SortableFields(TextMaintenanceService.KEY_PROPERTY)
    public PageResponse<TextKeyResponse> listTexts(
            @Parameter(description = "Part of the key or of a text, ignoring case.") @RequestParam(required = false)
            @Nullable String search,
            @Parameter(description = "Key scope.", schema = @Schema(allowableValues = {"web", "android", "server",
                    "common"})) @RequestParam(required = false) @Nullable String scope,
            @Parameter(description = "Second key segment, e.g. login.") @RequestParam(required = false)
            @Nullable String area,
            @Parameter(description = "Shown languages (repeatable); default all.") @RequestParam(required = false)
            @Nullable List<String> language,
            @Parameter(description = "Only keys missing in a shown language.") @RequestParam(required = false)
            @Nullable Boolean missing,
            @Parameter(description = "Only keys modified in a shown language.") @RequestParam(required = false)
            @Nullable Boolean modified,
            @ParameterObject PageQuery query) {
        TextFilter filter = new TextFilter(search, scope, area, language == null ? List.of() : language,
                Boolean.TRUE.equals(missing), Boolean.TRUE.equals(modified));
        return PageResponse.of(maintenance.list(filter, Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/areas")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "The areas of the text keys with their number of keys (W25.1)",
            description = "Every scope.area that has keys, sorted by scope and area; the values the filters scope and "
                    + "area of the text list take. Not paged: there are a few dozen.")
    public List<TextAreaResponse> listTextAreas() {
        return maintenance.areas().stream().map(mapper::toResponse).toList();
    }

    @PatchMapping
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Save several texts, all or nothing (W25.1, Q-I18N-5)",
            description = "A missing text is created without version, an existing one needs the version read (409 "
                    + "CONCURRENT_MODIFICATION when outdated, and when a text sent without version exists: someone "
                    + "created it meanwhile). Field errors per entry (texts[i].…): LANGUAGE_UNKNOWN, "
                    + "TEXT_KEY_UNKNOWN, TEXT_DUPLICATE, NOT_BLANK, PLACEHOLDER_MISMATCH, "
                    + "PLACEHOLDERS_NOT_ALLOWED, TEXT_PATTERN_INVALID (a brace outside {n}). Visible at the next load "
                    + "of the texts (W25.5).")
    public TextsResponse saveTexts(@Valid @RequestBody TextsPatchRequest request) {
        return mapper.toResponse(maintenance.save(mapper.toChanges(request)));
    }

    @PostMapping("/reset")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Reset texts to the shipped default (W25.2)",
            description = "A text without shipped default is removed (status MISSING). Every entry needs the "
                    + "version read; 409 CONCURRENT_MODIFICATION when it is outdated or the text no longer exists.")
    public TextsResponse resetTexts(@Valid @RequestBody TextsResetRequest request) {
        return mapper.toResponse(maintenance.reset(mapper.toResets(request)));
    }

    @GetMapping("/export")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Export the texts of a language (W25.4)",
            description = "Every key with its text in the language, missing ones empty, sorted by key, UTF-8. "
                    + "properties: key=text lines; json: one flat object.")
    @ApiResponse(responseCode = "200", content = {
            @Content(mediaType = MediaType.TEXT_PLAIN_VALUE, schema = @Schema(type = "string",
                    description = PROPERTIES_FILE)),
            @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(type = "object",
                    description = JSON_FILE, additionalPropertiesSchema = String.class))})
    public ResponseEntity<byte[]> exportTexts(
            @Parameter(description = "Language code.") @RequestParam String language,
            @Parameter(schema = @Schema(allowableValues = {"properties", "json"})) @RequestParam String format) {
        TransferFormat transferFormat = parseFormat(format);
        TextTransferService.Export export = transfer.export(language, transferFormat);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(transferFormat == TransferFormat.JSON ? MediaType.APPLICATION_JSON : PROPERTIES);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(FILE_NAME_PREFIX + export.language() + "." + transferFormat.parameterValue()).build());
        return ResponseEntity.ok().headers(headers).body(export.content().getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping(path = "/import", consumes = {MediaType.TEXT_PLAIN_VALUE, MediaType.APPLICATION_JSON_VALUE})
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Import texts into a language, all or nothing (W25.4)",
            description = "The body is the file, UTF-8, at most 2 MiB (413 PAYLOAD_TOO_LARGE). The content type "
                    + "names the format: text/plain for properties, application/json for one flat object; any other "
                    + "type, or a declared charset other than UTF-8, is 415 MEDIA_TYPE_NOT_SUPPORTED. Empty texts are skipped, unknown keys ignored and counted; "
                    + "every other text is checked like in PATCH, field errors name the key. IMPORT_UNREADABLE on "
                    + "content for invalid UTF-8, properties or JSON.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = {
                    @Content(mediaType = MediaType.TEXT_PLAIN_VALUE, schema = @Schema(type = "string",
                            description = PROPERTIES_FILE)),
                    @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(type = "object",
                            description = JSON_FILE, additionalPropertiesSchema = String.class))}))
    public TextImportResponse importTexts(@Parameter(description = "Language code.") @RequestParam String language,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.CONTENT_TYPE) String contentType,
            @Parameter(hidden = true) InputStream content) throws HttpMediaTypeNotSupportedException {
        MediaType mediaType = MediaType.parseMediaType(contentType);
        if (!declaresUtf8OrNothing(mediaType)) {
            throw new HttpMediaTypeNotSupportedException(mediaType, IMPORT_TYPES, HttpMethod.POST);
        }
        TransferFormat format = MediaType.APPLICATION_JSON.isCompatibleWith(mediaType) ? TransferFormat.JSON
                : TransferFormat.PROPERTIES;
        return mapper.toResponse(transfer.importTexts(language, transfer.read(format, content)));
    }

    /** Only UTF-8 is read; another declared charset (also an unknown one) is refused instead of being misread. */
    private static boolean declaresUtf8OrNothing(MediaType mediaType) {
        String charset = mediaType.getParameter(CHARSET);
        return charset == null || UTF_8_NAMES.contains(charset.replace("\"", "").toUpperCase(Locale.ROOT));
    }

    private static TransferFormat parseFormat(String format) {
        return TransferFormat.fromParameter(format).orElseThrow(
                () -> new ValidationException(new FieldViolation(FORMAT_FIELD, ErrorCodes.FIELD_INVALID)));
    }
}
