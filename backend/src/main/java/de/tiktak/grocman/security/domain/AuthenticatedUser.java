package de.tiktak.grocman.security.domain;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The signed-in user of the current request, loaded from the database on every request (so that deactivation and role
 * changes take effect at once). Obtain it from {@link CurrentUser}.
 *
 * @param id user id (as in {@code created_by})
 * @param username user name as entered
 * @param permissions effective permissions of the user's roles
 * @param passwordChangeRequired the user must change the password first (W01.3) and has no permission until then
 */
public record AuthenticatedUser(long id, String username, Set<Permission> permissions,
        boolean passwordChangeRequired) implements AuthenticatedPrincipal {

    /**
     * The only authority of a user who must change the password; never a {@link Permission} name. Used by
     * {@link AuthenticatedEndpoint}.
     */
    public static final String PASSWORD_CHANGE_PENDING = "PASSWORD_CHANGE_PENDING";

    public AuthenticatedUser {
        permissions = Set.copyOf(permissions);
    }

    /** Spring Security authorities: the permission names, or only {@link #PASSWORD_CHANGE_PENDING}. */
    public Collection<GrantedAuthority> authorities() {
        if (passwordChangeRequired) {
            return List.of(new SimpleGrantedAuthority(PASSWORD_CHANGE_PENDING));
        }
        return permissions.stream().sorted().<GrantedAuthority>map(p -> new SimpleGrantedAuthority(p.name())).toList();
    }

    @Override
    public String getName() {
        return username;
    }
}
