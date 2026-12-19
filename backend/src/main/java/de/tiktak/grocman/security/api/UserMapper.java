package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.security.domain.ManagedUser;
import de.tiktak.grocman.security.domain.NewManagedUser;
import de.tiktak.grocman.security.domain.ProfileChanges;
import de.tiktak.grocman.security.domain.UserChanges;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Maps users of the user administration between API and domain. */
@Component
public class UserMapper {

    public UserResponse toResponse(ManagedUser user) {
        return new UserResponse(user.id(), user.version(), user.username(), user.displayName(), user.email(),
                user.language(), user.roles().stream().map(role -> new Ref(role.id(), role.name())).toList(),
                user.active(), user.passwordSet(), user.mustChangePassword(), user.lastLoginAt());
    }

    public NewManagedUser toNewUser(UserCreateRequest request) {
        return new NewManagedUser(request.username(), request.displayName(), request.email(), request.language(),
                new LinkedHashSet<>(request.roleIds()), request.password());
    }

    public UserChanges toChanges(UserUpdateRequest request) {
        Patch<Set<Long>> roleIds = request.roleIds().map(LinkedHashSet::new);
        return new UserChanges(new ProfileChanges(request.displayName(), request.email(), request.language()),
                roleIds, request.active());
    }
}
