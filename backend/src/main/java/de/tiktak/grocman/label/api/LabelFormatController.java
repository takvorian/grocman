package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.label.domain.LabelFormatService;
import de.tiktak.grocman.label.domain.LabelFormatView;
import de.tiktak.grocman.label.domain.LabelPrintService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Label formats (FM-QR-5, W27.5). Read with {@code MASTERDATA_READ}, changed with {@code MASTERDATA_WRITE}: W00.2 puts
 * the labels under master data.
 */
@RestController
@RequestMapping(LabelFormatController.PATH)
@Tag(name = "labels")
public class LabelFormatController {

    static final String PATH = "/api/v1/label-formats";
    private static final String CHECKS = "Lengths in millimetres. 400 VALIDATION_FAILED with LABELS_TOO_WIDE on "
            + "columns or LABELS_TOO_HIGH on rows (the labels do not fit the sheet), LABEL_TOO_NARROW on labelWidth or "
            + "LABEL_TOO_LOW on labelHeight (the code with its quiet zone of 4/21 of its size on every side and the "
            + "text do not fit the label; the width needed for text grows with fontSize, so that the widest character "
            + "and an ellipsis fit a line), MAX on gapHorizontal or gapVertical (wider or higher than the sheet, also "
            + "with a single column or row); 409 NAME_NOT_UNIQUE";

    private final LabelFormatService formats;
    private final LabelPrintService prints;
    private final LabelFormatMapper mapper;

    public LabelFormatController(LabelFormatService formats, LabelPrintService prints, LabelFormatMapper mapper) {
        this.formats = formats;
        this.prints = prints;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "listLabelFormats", summary = "Label formats, shipped and own",
            description = "Without sort parameter in the order of their creation.")
    @SortableFields({"name", "active", "id"})
    public PageResponse<LabelFormatResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Only active (true) or only inactive (false) formats.")
            @RequestParam(required = false) @Nullable Boolean active) {
        return PageResponse.of(formats.list(active, Paging.toPageable(query)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getLabelFormat", summary = "One label format")
    public LabelFormatResponse get(@PathVariable long id) {
        return mapper.toResponse(formats.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createLabelFormat", summary = "Add a label format",
            description = "To copy a format, send its values with another name. " + CHECKS + ".")
    public ResponseEntity<LabelFormatResponse> create(@Valid @RequestBody LabelFormatCreateRequest request) {
        LabelFormatView created = formats.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateLabelFormat", summary = "Replace every value of a label format, also of a "
            + "shipped one", description = CHECKS + ", CONCURRENT_MODIFICATION.")
    public LabelFormatResponse update(@PathVariable long id, @Valid @RequestBody LabelFormatUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(formats.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteLabelFormat", summary = "Delete a label format, also a shipped one",
            description = "A deleted shipped format does not come back. If it is the default format "
                    + "(labels.defaultFormatId), there is none from then on. 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        formats.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }

    @GetMapping("/{id}/test-page")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getLabelFormatTestPage", summary = "One sheet with the frames of all labels, as PDF",
            description = "To check on the own printer, at 100 %, whether the frames meet the labels (FM-QR-5).")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
            schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<byte[]> testPage(@PathVariable long id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).body(prints.testPage(id));
    }
}
