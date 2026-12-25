package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.LabelPrintService;
import de.tiktak.grocman.label.domain.PrintItem;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Batch print of labels (FM-QR-4, W27.2 to W27.4). It stores nothing, so reading master data is enough. */
@RestController
@RequestMapping(LabelController.PATH)
@Tag(name = "labels")
public class LabelController {

    static final String PATH = "/api/v1/labels";
    private static final int FIRST_POSITION = 1;

    private final LabelPrintService prints;
    private final LabelMapper mapper;

    public LabelController(LabelPrintService prints, LabelMapper mapper) {
        this.prints = prints;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "printLabels", summary = "Labels of products as PDF, or their preview as JSON",
            description = "The PDF has the exact measures of the format and must be printed at 100 % (actual size). At "
                    + "most 500 items, 500 copies of each and " + LabelPrintService.MAX_LABELS + " labels in all. "
                    + "400 VALIDATION_FAILED: UNKNOWN_ID or REFERENCE_INACTIVE on formatId, UNKNOWN_ID on "
                    + "items[i].productId (inactive products are printed), MAX on startPosition beyond the sheet, "
                    + "TOO_MANY_LABELS on items; without preview LABEL_TEXT_UNSAVED on "
                    + "items[i].labelText.")
    @ApiResponse(responseCode = "200", content = {
            @Content(mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string",
                    format = "binary")),
            @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = LabelPreviewResponse.class))})
    public ResponseEntity<Object> print(@Valid @RequestBody LabelPrintRequest request,
            @Parameter(description = "true: answers the occupancy of the sheets as JSON instead of the PDF.")
            @RequestParam(defaultValue = "false") boolean preview) {
        int start = request.startPosition() == null ? FIRST_POSITION : request.startPosition();
        List<PrintItem> items = mapper.toPrintItems(request.items());
        return preview
                ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                        .body(mapper.toResponse(prints.plan(request.formatId(), start, items)))
                : ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                        .body(prints.print(request.formatId(), start, items));
    }
}
