package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ActionIcon;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/actions/{id}} (W09.1).
 *
 * @param defaultStateId the state proposed as result; absent for none. An inactive state may stay, but cannot newly
 *     be chosen
 * @param active {@code false} retires an action in use
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record ActionUpdateRequest(@NotNull String name, @NotNull ActionIcon icon, @Nullable Long defaultStateId,
        @NotNull Boolean active, @Nullable Long version) {
}
