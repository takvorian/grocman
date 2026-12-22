package de.tiktak.grocman.setting.api;

import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.setting.domain.SettingsAdministration;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Global settings (API-BASE {@code GET/PUT /settings}, W23.1, W23.4). Every signed-in user may call both; which
 * settings a user sees and may change depends on the settings themselves (permission of each setting, normally
 * {@code SETTINGS_ADMIN}), checked in {@link SettingsAdministration}.
 */
@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "settings")
public class SettingsController {

    private final SettingsAdministration administration;
    private final SettingsMapper mapper;

    public SettingsController(SettingsAdministration administration, SettingsMapper mapper) {
        this.administration = administration;
        this.mapper = mapper;
    }

    @GetMapping
    @AuthenticatedEndpoint
    @Operation(summary = "Global settings: those readable by every user (time zone, currency, week start, colour "
            + "scheme), all of them with SETTINGS_ADMIN; secrets only as 'stored'")
    public List<SettingResponse> getSettings() {
        return mapper.toResponses(administration.globalSettings());
    }

    @PutMapping
    @AuthenticatedEndpoint
    @Operation(summary = "Change several global settings, all or nothing; each needs its permission (normally "
            + "SETTINGS_ADMIN, otherwise 403) and the version read with it (otherwise 409)",
            description = SettingsUpdateRequest.ERRORS)
    public List<SettingResponse> changeSettings(@Valid @RequestBody SettingsUpdateRequest request) {
        return mapper.toResponses(administration.changeGlobalSettings(mapper.toChanges(request)));
    }
}
