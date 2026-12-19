package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.i18n.domain.LanguageInfo;
import de.tiktak.grocman.i18n.domain.LanguageService;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Set;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Languages (API-BASE {@code /i18n/languages}, W25.3, Q-I18N-5). */
@RestController
@RequestMapping(LanguageController.PATH)
@Tag(name = "i18n")
public class LanguageController {

    static final String PATH = "/api/v1/i18n/languages";
    private static final Set<String> SORTABLE = Set.of("code", "name");

    private final LanguageService languages;
    private final I18nMapper mapper;
    private final CurrentUser currentUser;

    public LanguageController(LanguageService languages, I18nMapper mapper, CurrentUser currentUser) {
        this.languages = languages;
        this.mapper = mapper;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PublicEndpoint
    @Operation(summary = "The active languages",
            description = "Public: the sign-in page offers them. No versions; the maintenance list is "
                    + "/i18n/languages/maintenance. Sortable by code and name.")
    public PageResponse<LanguageResponse> languages(@ParameterObject PageQuery query) {
        return PageResponse.of(languages.listActive(Paging.toPageable(query, SORTABLE)), mapper::toResponse);
    }

    @GetMapping("/{code}")
    @PublicEndpoint
    @Operation(summary = "One language",
            description = "Public for active languages; an inactive one only for callers with SETTINGS_ADMIN, 404 "
                    + "LANGUAGE_NOT_FOUND for everybody else. The code may be written in any case.")
    public LanguageResponse language(@PathVariable String code) {
        boolean maintainer = currentUser.get().map(user -> user.permissions().contains(Permission.SETTINGS_ADMIN))
                .orElse(false);
        return mapper.toResponse(languages.get(code, maintainer));
    }

    @GetMapping("/maintenance")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "All languages, active or not, with versions (W25.3)",
            description = "Sortable by code and name.")
    public PageResponse<LanguageDetailsResponse> maintainedLanguages(@ParameterObject PageQuery query) {
        return PageResponse.of(languages.listAll(Paging.toPageable(query, SORTABLE)), mapper::toDetails);
    }

    @GetMapping("/progress")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Translation progress of every language, English first (W25.3)")
    public PageResponse<LanguageProgressResponse> languageProgress() {
        return PageResponse.of(new PageImpl<>(languages.progress()), mapper::toResponse);
    }

    @PostMapping
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a language (W25.3)",
            description = "Not default. 400 LANGUAGE_CODE_INVALID for anything but a language with optional region; "
                    + "409 LANGUAGE_EXISTS.")
    public ResponseEntity<LanguageDetailsResponse> createLanguage(
            @Valid @RequestBody LanguageCreateRequest request) {
        LanguageInfo created = languages.create(request.code(), request.name(), request.active());
        return ResponseEntity.created(URI.create(PATH + "/" + created.code())).body(mapper.toDetails(created));
    }

    @PutMapping("/{code}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(summary = "Change name, active flag and default flag of a language (W25.3)",
            description = "422 LANGUAGE_FALLBACK_REQUIRED when English is deactivated; 422 LANGUAGE_DEFAULT_REQUIRED "
                    + "when the default language is deactivated or loses the flag, or an inactive one becomes default.")
    public LanguageDetailsResponse updateLanguage(@PathVariable String code,
            @Valid @RequestBody LanguageUpdateRequest request,
            @Parameter(hidden = true) @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toDetails(languages.update(code, version, request.name(), request.active(),
                request.defaultLanguage()));
    }

    @DeleteMapping("/{code}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a language with its texts (W25.3)",
            description = "Needs the version as If-Match header. 422 LANGUAGE_FALLBACK_REQUIRED (English), "
                    + "LANGUAGE_DEFAULT_REQUIRED (default language), LANGUAGE_SHIPPED (shipped language: deactivate "
                    + "it).")
    public void deleteLanguage(@PathVariable String code,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        languages.delete(code, OptimisticLocking.requestedVersion(null, ifMatch));
    }
}
