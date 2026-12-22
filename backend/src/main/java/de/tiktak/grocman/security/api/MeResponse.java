package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.ColorScheme;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The signed-in user (API-AUTH {@code GET /me}, also the answer of the sign-in).
 *
 * @param version version of the user, to send with {@code PATCH /me} (API-C-6)
 * @param language preferred language as BCP-47 tag, if set
 * @param roles the user's roles
 * @param permissions effective permissions of all roles (Q-SEC-7: the clients hide what the user may not do)
 * @param mustChangePassword the user must change the password before anything else (W01.3)
 * @param colorScheme the colour scheme in effect for the user: the own choice ({@code user.colorScheme}), else the
 *     installation default ({@code general.colorScheme}), Q-UX-6; here also while a password change is pending, when
 *     the settings cannot be read (M1-B0 (14))
 */
public record MeResponse(Long id, Long version, String username, String displayName, @Nullable String email,
        @Nullable String language, List<Ref> roles, List<Permission> permissions, Boolean mustChangePassword,
        @Schema(description = "The colour scheme in effect: the user's own choice, else the installation default. Also "
                + "answered while a password change is pending, when the settings cannot be read.")
        ColorScheme colorScheme) {
}
