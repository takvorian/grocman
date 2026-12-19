package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.security.domain.Permission;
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
 */
public record MeResponse(Long id, Long version, String username, String displayName, @Nullable String email,
        @Nullable String language, List<Ref> roles, List<Permission> permissions, Boolean mustChangePassword) {
}
