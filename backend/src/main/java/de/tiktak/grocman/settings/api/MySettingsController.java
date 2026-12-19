package de.tiktak.grocman.settings.api;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.validation.StorableTextValidator;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.settings.domain.SettingsAdministration;
import de.tiktak.grocman.settings.domain.ViewStateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The signed-in user's own settings (W23.5) and remembered view state (FM-SET "gemerkte Filter und Spalten",
 * Q-UX-2); every user sees and changes only their own.
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "settings")
public class MySettingsController {

    private static final String CONTENT_FIELD = "content";

    private final SettingsAdministration administration;
    private final ViewStateService views;
    private final SettingsMapper mapper;

    public MySettingsController(SettingsAdministration administration, ViewStateService views,
            SettingsMapper mapper) {
        this.administration = administration;
        this.views = views;
        this.mapper = mapper;
    }

    @GetMapping("/settings")
    @AuthenticatedEndpoint
    @Operation(summary = "The signed-in user's own settings, e.g. user.colorScheme (unset = general.colorScheme)")
    public List<SettingResponse> getMySettings() {
        return mapper.toResponses(administration.userSettings());
    }

    @PutMapping("/settings")
    @AuthenticatedEndpoint
    @Operation(summary = "Change several of the user's own settings, all or nothing, with the version read with each")
    public List<SettingResponse> changeMySettings(@Valid @RequestBody SettingsUpdateRequest request) {
        return mapper.toResponses(administration.changeUserSettings(mapper.toChanges(request)));
    }

    @GetMapping("/views/{viewKey}")
    @AuthenticatedEndpoint
    @Operation(summary = "Remembered filters and columns of a view; 404 when nothing is stored")
    public ViewStateResponse getView(@PathVariable String viewKey) {
        return mapper.toViewResponse(views.get(viewKey));
    }

    @PutMapping("/views/{viewKey}")
    @AuthenticatedEndpoint
    @Operation(summary = "Store the state of a view (a JSON object of at most 4000 characters, at most 100 views); "
            + "version null (or no If-Match) when nothing is stored; returned as the same JSON value")
    public ViewStateResponse putView(@PathVariable String viewKey, @Valid @RequestBody ViewStateRequest request,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        JsonNode content = request.content();
        if (!content.isObject()) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_VIEW_STATE_NOT_OBJECT));
        }
        if (!isStorable(content)) {
            throw new ValidationException(new FieldViolation(CONTENT_FIELD, ErrorCodes.FIELD_TEXT_NOT_STORABLE));
        }
        Long version = ifMatch == null || ifMatch.isBlank() ? request.version()
                : Long.valueOf(OptimisticLocking.requestedVersion(request.version(), ifMatch));
        return mapper.toViewResponse(views.put(viewKey, content.toString(), version));
    }

    /** Every string and property name is storable text: no NUL, no unpaired surrogate (else the row is unreadable). */
    private static boolean isStorable(JsonNode node) {
        if (node.isString()) {
            return StorableTextValidator.isStorable(node.stringValue());
        }
        if (node.isObject()) {
            return node.properties().stream().allMatch(property -> StorableTextValidator.isStorable(property.getKey())
                    && isStorable(property.getValue()));
        }
        return node.values().stream().allMatch(MySettingsController::isStorable);
    }

    @DeleteMapping("/views/{viewKey}")
    @AuthenticatedEndpoint
    @Operation(summary = "Forget the state of a view; needs the version as If-Match. Storing it again continues the "
            + "version, so an old If-Match never matches again")
    public ResponseEntity<Void> deleteView(@PathVariable String viewKey,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        views.delete(viewKey, OptimisticLocking.requestedVersion(null, ifMatch));
        return ResponseEntity.noContent().build();
    }
}
