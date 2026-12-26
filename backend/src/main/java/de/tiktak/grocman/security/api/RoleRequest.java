package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code POST /api/v1/roles} (API-AUTH, W24.3).
 *
 * @param name name of the role (free text, at most 100 characters), unique ignoring case and accents
 * @param permissions the permissions of the role; may be empty
 */
public record RoleRequest(@Schema(maxLength = Role.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull List<@NotNull Permission> permissions) {
}
