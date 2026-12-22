package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PATCH /api/v1/roles/{id}} (API-AUTH, W24.3): absent properties stay unchanged.
 *
 * @param name new name (free text, at most 100 characters), unique ignoring case and accents; cannot be cleared
 * @param permissions the new permissions, replacing the old ones; may be empty
 * @param version the version read, or header {@code If-Match} (API-C-6)
 */
public record RoleUpdateRequest(
        @Schema(maxLength = Role.NAME_MAX_LENGTH, description = NameLength.RULE)
        Patch<@NotNull String> name,
        Patch<@NotNull List<@NotNull Permission>> permissions,
        @Nullable Long version) {
}
