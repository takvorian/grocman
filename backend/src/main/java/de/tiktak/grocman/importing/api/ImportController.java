package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.importing.domain.GrocyAccess;
import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMessageLevel;
import de.tiktak.grocman.importing.domain.ImportPreviewService;
import de.tiktak.grocman.importing.domain.ImportRunService;
import de.tiktak.grocman.importing.domain.ImportRunner;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Import from Grocy (W26, FM-IMP). Address and key are settings; no request takes them. */
@RestController
@RequestMapping("/api/v1/imports")
@Tag(name = "imports")
public class ImportController {

    private static final String STARTED_AT = "startedAt";

    private final GrocyAccess access;
    private final ImportPreviewService previews;
    private final ImportRunner runner;
    private final ImportRunService runs;
    private final ImportMapper mapper;

    public ImportController(GrocyAccess access, ImportPreviewService previews, ImportRunner runner,
            ImportRunService runs, ImportMapper mapper) {
        this.access = access;
        this.previews = previews;
        this.runner = runner;
        this.runs = runs;
        this.mapper = mapper;
    }

    @PostMapping("/grocy/connection")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "checkGrocyConnection", summary = "Check the saved connection to Grocy",
            description = "Uses the settings import.grocyAddress and import.grocyApiKey. A failed check is a result "
                    + "(status), not an error. Answers within about 20 seconds.")
    public GrocyConnectionResponse checkConnection() {
        return mapper.toResponse(access.check());
    }

    @PostMapping("/grocy/preview")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "previewGrocyImport", summary = "What an import from Grocy would do",
            description = "Reads Grocy and changes nothing; nothing of the preview is kept. 422 GROCY_NOT_CONFIGURED, "
                    + "GROCY_VERSION_NOT_SUPPORTED or GROCY_NOT_READABLE when Grocy cannot be read; the connection "
                    + "check tells more. Reading a large Grocy takes a while: use a long time limit.")
    public ImportPreviewResponse preview(@Valid @RequestBody ImportPreviewRequest request, Locale language) {
        return mapper.toResponse(previews.preview(mapper.toDomain(request)), language);
    }

    @PostMapping("/grocy/run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "runGrocyImport", summary = "Start an import from Grocy",
            description = "Runs in the background; ask GET /imports/runs/{id} for its progress. The answer shows the "
                    + "run as it is by then: a short one can be finished already. Grocy is read anew. A "
                    + "missing or unusable answer to a required question fails the stage with a message. Answers are "
                    + "remembered: a question of the preview with answeredBefore needs none. 409 "
                    + "IMPORT_RUNNING while another run is under way; 422 as for the preview.")
    public ImportRunResponse run(@Valid @RequestBody ImportRunRequest request) {
        return mapper.toResponse(runs.get(runner.start(mapper.toDomain(request))));
    }

    @GetMapping("/runs")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "listImportRuns", summary = "Import runs",
            description = "Without sort parameter the newest first.")
    @SortableFields({STARTED_AT})
    public PageResponse<ImportRunSummaryResponse> list(@ParameterObject PageQuery query) {
        PageQuery sorted = query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(STARTED_AT + ",desc")) : query;
        return PageResponse.of(runs.list(Paging.toPageable(sorted)), mapper::toSummary);
    }

    @GetMapping("/runs/{id}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "getImportRun", summary = "An import run with its stages and counters")
    public ImportRunResponse get(@PathVariable long id) {
        return mapper.toResponse(runs.get(id));
    }

    @GetMapping("/runs/{id}/messages")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "listImportRunMessages", summary = "The log of an import run",
            description = "Without sort parameter in the order they were written. Those of a stage appear when it "
                    + "ends.")
    @SortableFields({"id"})
    public PageResponse<ImportMessageResponse> messages(@PathVariable long id, @ParameterObject PageQuery query,
            @Parameter(description = "Absent: all.") @RequestParam(required = false) @Nullable
                    ImportMessageLevel level,
            @Parameter(description = "Absent: all.") @RequestParam(required = false) @Nullable ImportEntity entity,
            Locale language) {
        return PageResponse.of(runs.messages(id, level, entity, Paging.toPageable(query)),
                message -> mapper.toResponse(message, language));
    }
}
